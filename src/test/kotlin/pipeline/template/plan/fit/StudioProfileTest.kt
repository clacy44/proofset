package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/** Where the profile is written. */
private val output: Path = Path.of("build/perf/profile.txt")

private const val INTERVAL_MS = 5L

private const val PROJECT = "io.github.clacy44.creative"

/** A named test on one frame of a stack: the cost of a part of the studio is the samples that have such a frame anywhere in their stack. */
private class Part(val name: String, val test: (StackTraceElement) -> Boolean)

private fun inClass(vararg names: String): (StackTraceElement) -> Boolean = { e -> names.any { e.className.contains(it) } }

private fun inMethod(cls: String, method: String): (StackTraceElement) -> Boolean = { e -> e.className.contains(cls) && e.methodName.startsWith(method) }

private val parts = listOf(
    Part("layout builds (LayoutBuilder.run)", inMethod("layout.LayoutBuilder", "run")),
    Part("level floor and room decision (floorRoomDecided)", inMethod("LayoutEngineKt", "floorRoomDecided")),
    Part("the room's second build (roomDecided)", inMethod("SeamRoomKt", "roomDecided")),
    Part("the tilt's second build (tiltedFrom)", inMethod("LayoutEngineKt", "tiltedFrom")),
    Part("the tilt's comparison (tiltFault)", inMethod("LayoutTiltKt", "tiltFault")),
    Part("strips' rungs (stripFirstFit, StripHeadlineLines)", { e -> e.methodName.startsWith("stripFirstFit") || e.className.contains("StripHeadlineLines") }),
    Part("corner fit (CornerFit, CornerLayers, CornerSwath, CornerDots)", inClass("seam.CornerFit", "seam.CornerLayers", "seam.CornerSwath", "seam.CornerDots")),
    Part("corner slide (CornerSlide)", inClass("seam.CornerSlide")),
    Part("story's law (LawStoryRows, TallStoryFit, StoryCrop*, UnbornStory)", inClass("LawStoryRows", "TallStoryFit", "StoryCropAt", "StoryCropGeometry", "UnbornStory")),
    Part("story builds in the virtual frame (buildInVirtualFrame)", inMethod("StoryFrameKt", "buildInVirtualFrame")),
    Part("picture window search (BestFit, HeroCrop, SceneFit, PackWindowFit, HeroWindow)", inClass("fit.BestFit", "fit.HeroCrop", "fit.SceneFit", "fit.PackWindowFit", "picture.HeroWindow")),
    Part("text layout (measureText, layoutText)", inClass("render.text.TextLayout")),
    Part("the proof (PlanProof)", inClass("proof.PlanProofKt"))
)

/** Samples every thread of the JVM that stands in the studio's code, by the stage the test is in. */
private class Sampler : Thread("profile-sampler") {
    @Volatile
    var stage: String = "-"

    @Volatile
    var running = true

    val busy = ConcurrentHashMap<String, Int>()
    val shares = ConcurrentHashMap<String, Int>()

    init {
        isDaemon = true
    }

    override fun run() {
        while (running) {
            for ((thread, frames) in getAllStackTraces()) {
                if (thread === this || frames.none { it.className.startsWith(PROJECT) })
                    continue

                busy.merge(stage, 1, Int::plus)

                for (part in parts)
                    if (frames.any(part.test))
                        shares.merge(stage + "|" + part.name, 1, Int::plus)
            }

            sleep(INTERVAL_MS)
        }
    }
}

/** A words meter that counts what it is asked: for each call the class, the key of the template and the documents it builds. */
private class CountingMeter(
    private val inner: WordsMeter,
    private val formats: List<Format>,
    private val locales: Int
) : WordsMeter by inner {

    class Call(val key: String, val ms: Double, val documents: Int)

    val calls = mutableListOf<Call>()

    override fun read(template: Template, shape: AspectClass): List<WordsReading> {
        val start = System.nanoTime()
        val readings = inner.read(template, shape)
        val ms = (System.nanoTime() - start) / 1e6
        val documents = formats.count { layoutClassOf(template, it) == shape } * locales * 2

        calls += Call(shape.name + "|" + encodeTemplate(template).hashCode(), ms, documents)

        return readings
    }
}

/** One design to profile: the plan the laws expand from the model's direction, and the campaign it is judged in. */
private class Subject(
    val name: String,
    val tokens: BrandTokens,
    val copy: Map<String, CreativeContent>,
    val pictures: List<LabeledFacts>,
    val expand: () -> LayoutPlan
)

private fun ms(nanos: Long): String = String.format(Locale.ROOT, "%.0f", nanos / 1e6)

/**
 * A profile of where the studio's time goes for one design, from the model's direction to the plan that is saved: the time of each stage of the judge's order
 * (expand, mend, compile, the words stage, the clearing of the full photographs, the fit of the windows, the picture rules and mend, the proof), what the words
 * stage asked of its meter and how often it asked for the same thing twice, and the share of each stage's busy time that stands inside the named parts of the studio
 * (sampled from the outside: no timer and no counter is in the main code). Each case runs twice in one JVM, so that the first pass shows the cost
 * as a cold start and the second as a warm one. It asserts nothing: run it with the variable STUDIO_PROFILE set: the value plain profiles without the text memo (the numbers from before the memo), any other value profiles with it, as a job runs. It prints the tables and writes them to build/perf/profile.txt.
 */
@Tag("slow")
@EnabledIfEnvironmentVariable(named = "STUDIO_PROFILE", matches = ".+")
class StudioProfileTest {
    private val formats = builtInFormats()

    private fun flash(): Subject {
        val case = WordsCase(referenceDirections.first { it.file == "ref-3-flash" }, exampleBrands.first(), cutout = true)

        return Subject("ref-3-flash with the cut-out of ${case.brand.id}", case.brand.tokens, case.copy, case.pictures) { case.expanded }
    }

    private fun strideonLive(): Subject {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json"))
        val live = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val brand = galleryBrands.first { it.id == "strideon" }
        val located = strideon.mapIndexed { i, picture -> LabeledFacts(picture.label, "hero/" + brand.productIds[i], picture.facts) }
        val copy = brand.locales.associateWith { brand.content(brand.productIds.first(), it).copy(heroSubject = located.first().facts.heroSubject()) }
        val direction = checkNotNull(live.direction)

        return Subject("Strideon live plan (Diagonal Surge) on the gallery's Strideon brand", brand.tokens, copy, located) {
            expandDirection(direction, DirectionCampaign(live.name, live.idea, live.type, located.first().facts.kind, roleColorsOf(brand.tokens))).plan
        }
    }

    /** The heap a memo holds after it has measured the design's documents at every size: the heap with it, less the heap before it was made, both after a collection. */
    private fun memoryOfMemo(subject: Subject): String {
        System.gc()
        val before = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        val memo = TextMemo()
        val fonts = exampleFonts.withTextMemo(memo)
        val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(mendPlan(subject.expand()).plan, "memory")).value

        for (format in formats)
            for (content in subject.copy.values)
                buildDocument(compiled, format, content, subject.tokens, fonts)

        System.gc()
        val after = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()

        return "${(after - before) / 1_000_000} MB for ${memo.extentEntries} extents and ${memo.breaksEntries} break records (the compiled design and its documents' garbage may be in it)"
    }

    private fun profile(subject: Subject, pass: String, out: StringBuilder) {
        val memo = TextMemo()
        val fonts = if (System.getenv("STUDIO_PROFILE") == "plain") exampleFonts else exampleFonts.withTextMemo(memo)
        val sampler = Sampler()
        sampler.start()
        val times = linkedMapOf<String, Long>()
        val content = subject.copy.getValue("en")

        fun <T> stage(name: String, block: () -> T): T {
            sampler.stage = name
            val start = System.nanoTime()
            val result = block()
            times[name] = (times[name] ?: 0L) + System.nanoTime() - start

            return result
        }

        val expanded = stage("1 expand") { subject.expand() }
        val corrected = stage("2 mend plan") { mendPlan(expanded) }
        val compiled = stage("3 compile") { assertIs<PlanResult.Ok<Template>>(compilePlan(corrected.plan, "profile")).value }
        val meter = CountingMeter(lawWordsMeter(formats, subject.copy, subject.tokens, fonts, subject.pictures), formats, subject.copy.size)
        val filled = stage("4 words stage (fitLawWords)") { fitLawWords(AcceptedPlan(corrected.plan, compiled), meter) }
        val cleared = stage("5 clear full photographs") { clearFullPhotographs(filled.accepted, formats, content, subject.tokens, fonts, subject.pictures).accepted }
        val fitted = stage("6 fit of the windows (fitPlan)") { fitPlan(cleared, formats, content, subject.tokens, fonts, subject.pictures) }
        val faults = stage("7a picture rules") { pictureProblems(fitted.accepted.template, formats, content, subject.tokens, fonts, subject.pictures) }
        val mended = stage("7b picture mend") {
            if (faults.isEmpty())
                null
            else
                mendPictures(fitted.accepted, formats, content, subject.tokens, fonts, subject.pictures)
        }
        val accepted = mended?.accepted ?: fitted.accepted
        val campaign = ProofCampaign(subject.tokens, fonts, subject.copy.keys.toList(), emptyList(), subject.copy)
        stage("8 proof, every size, campaign and limit copy") { runBlocking { proveTemplate(accepted.template, campaign) } }
        stage("9 proof again (one pass)") { runBlocking { proveTemplate(accepted.template, campaign) } }
        sampler.stage = "-"

        val unit = System.nanoTime().let { start ->
            for (format in formats)
                buildDocument(accepted.template, format, content, subject.tokens, fonts)

            (System.nanoTime() - start) / formats.size
        }
        sampler.running = false
        sampler.join()
        val asRead = pictureProblems(accepted.template, formats, content, subject.tokens, fonts, subject.pictures)
        val level = pictureProblems(accepted.template.planReading(), formats, content, subject.tokens, fonts, subject.pictures)
        out.appendLine("picture rules on the template as drawn: ${asRead.size} findings; on the level reading: ${level.size}; the lists are ${if (asRead == level) "the same" else "DIFFERENT: " + (asRead - level.toSet()) + " / " + (level - asRead.toSet())}")

        out.appendLine("memory of the memo alone: ${memoryOfMemo(subject)}")
        System.gc()
        out.appendLine("heap in use after the pass: ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_000_000} MB")
        out.appendLine("== ${subject.name}, $pass pass, text memo: ${if (fonts.textMemo == null) "off" else "on"}")

        if (fonts.textMemo != null)
            out.appendLine("memo: extents ${memo.extentEntries} distinct keys, ${memo.extentHitCount} hits, ${memo.extentMissCount} misses (hit rate ${memo.extentHitCount * 100 / (memo.extentHitCount + memo.extentMissCount).coerceAtLeast(1)} percent); breaks ${memo.breaksEntries} distinct keys, ${memo.breaksHitCount} hits, ${memo.breaksMissCount} misses (hit rate ${memo.breaksHitCount * 100 / (memo.breaksHitCount + memo.breaksMissCount).coerceAtLeast(1)} percent); not stored ${(memo.extentSkippedCount + memo.breaksSkippedCount)}")

        out.appendLine("one build of the final template, mean over the 17 sizes in the first language: ${ms(unit)} ms (a document equivalent)")
        out.appendLine("mends: plan ${corrected.mends.size}, words ${filled.mends.size}, fit ${fitted.mends.size}, picture ${mended?.mends?.size ?: 0}; picture faults before the mend ${faults.size}")
        out.appendLine("stage                                          ms      equiv. documents   busy thread-ms")

        for ((name, nanos) in times)
            out.appendLine(String.format(Locale.ROOT, "%-44s %7s %12.0f %14d", name, ms(nanos), nanos.toDouble() / unit, (sampler.busy[name] ?: 0) * INTERVAL_MS))

        out.appendLine("total of the stages 1 to 8: ${ms(times.filterKeys { it[0] in '1'..'8' }.values.sum())} ms")

        out.appendLine("-- the words stage's meter: ${meter.calls.size} calls, ${meter.calls.sumOf { it.documents }} documents asked for, ${meter.calls.sumOf { it.ms }.toLong()} ms in the meter")
        val byKey = meter.calls.groupBy { it.key }
        val repeated = byKey.values.filter { it.size > 1 }

        out.appendLine("   distinct (class, template) keys ${byKey.size}; keys asked for more than once ${repeated.size}; repeat calls ${repeated.sumOf { it.size - 1 }}; documents of the repeat calls ${repeated.sumOf { calls -> calls.drop(1).sumOf { it.documents } }}; ms of the repeat calls ${repeated.sumOf { calls -> calls.drop(1).sumOf { it.ms } }.toLong()}")
        out.appendLine("-- share of the busy thread-ms of each stage inside a part (a stack in two parts counts in both; parts nest)")

        for ((name, _) in times) {
            val busy = (sampler.busy[name] ?: 0).coerceAtLeast(1)
            val line = parts.mapNotNull { part ->
                val count = sampler.shares[name + "|" + part.name] ?: 0

                if (count * 100 / busy >= 1) part.name.substringBefore(" (") + " " + (count * 100 / busy) + "%" else null
            }

            out.appendLine("   " + name + ": " + (sampler.busy[name] ?: 0) * INTERVAL_MS + " thread-ms; " + line.joinToString("; "))
        }

        if (pass == "second") {
            out.appendLine("-- per size, the build of the final template in the first language, best of 3 (ms): as the engine draws it (room and angle tried), and read as the plan reads it (planReading: level, no room)")
            val level = accepted.template.planReading()
            var fullTotal = 0.0
            var levelTotal = 0.0
            val byClass = linkedMapOf<String, Pair<Double, Double>>()

            for (format in formats) {
                fun best(template: Template): Double = (1..3).minOf {
                    val start = System.nanoTime()
                    buildDocument(template, format, content, subject.tokens, fonts)

                    (System.nanoTime() - start) / 1e6
                }

                val full = best(accepted.template)
                val plain = best(level)
                fullTotal += full
                levelTotal += plain
                val shape = layoutClassOf(accepted.template, format).name.lowercase()
                byClass[shape] = (byClass[shape]?.first ?: 0.0) + full to (byClass[shape]?.second ?: 0.0) + plain
                out.appendLine(String.format(Locale.ROOT, "   %-20s %-10s %7.1f %7.1f", format.id, shape, full, plain))
            }

            out.appendLine(String.format(Locale.ROOT, "   all 17 sizes: %.0f ms as drawn, %.0f ms level; the second builds cost %.0f ms (%.0f percent)", fullTotal, levelTotal, fullTotal - levelTotal, 100 * (fullTotal - levelTotal) / fullTotal))

            for ((shape, pair) in byClass)
                out.appendLine(String.format(Locale.ROOT, "   class %-10s %7.1f ms as drawn, %7.1f ms level", shape, pair.first, pair.second))
        }

        out.appendLine()
    }

    @Test
    fun `the profile of one design of a bold cut-out reference and of the live Strideon plan, each cold and warm`() {
        val out = StringBuilder()

        for (subject in listOf(flash(), strideonLive())) {
            profile(subject, "first", out)
            profile(subject, "second", out)
        }

        println(out)
        Files.createDirectories(output.parent)
        Files.writeString(output, out.toString())
    }
}
