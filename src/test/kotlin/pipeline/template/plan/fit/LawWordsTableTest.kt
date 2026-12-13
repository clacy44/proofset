package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawLayoutAt
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * A line the limit copy leaves out in the story of a plan that stands its photograph at the top, which the campaign's own copy keeps: the line [slot] of the story of [case], only at the longest copy the
 * interface allows, at the top window. A line that is not named here, or one named for a story that does not stand at the top, fails the table.
 */
private class TopEntry(val case: String, val slot: String)

/** The lines named: each is the longest copy's alone at the top window, where the product stands on the ground of its backdrop and the words have less room than at the foot. */
private val topEntries = listOf(
    TopEntry("ref-5-red larkwell cutout", "subheadline"),
    TopEntry("ref-3-flash migasol cutout", "subheadline"),
    TopEntry("ref-3-flash migasol cutout", "eyebrow"),
    TopEntry("ref-3-flash larkwell cutout", "subheadline"),
    TopEntry("ref-3-flash larkwell cutout", "eyebrow")
)

/** Where the table is written (the tests run from the repository root). */
private val tableFolder: Path = Path.of("build/law-fill")

private const val NANOS_PER_MILLI = 1_000_000.0

/**
 * The far trip-wire of the stage: the fit of the words of one plan must not take longer than this, in milliseconds. It catches a hang or a
 * blow-up by an order of magnitude and nothing finer. The loss of the text memo, which the clock used to catch, is caught by the memo's
 * own counts ([MEMO_HIT_FLOOR]), which do not depend on the machine. The loudest reference takes 4.3 to 5.2 seconds on a quiet machine
 * and a busy one doubles or triples that, so this is more than ten times the quiet time.
 */
private const val STAGE_TRIP_WIRE_MS = 60000.0

/**
 * The least number of times the memo answers from memory for each time it works a text out afresh, over one run of the stage (the extents
 * and the line breaks together). A stage that has lost its memo, or that no longer asks it for the texts it asks for today, makes
 * its answers afresh and the ratio falls under this floor; the smallest ratio measured over the 16 plans of the table is 3.18 (the largest 4.99), and the floor is about half of it.
 */
private const val MEMO_HIT_FLOOR = 1.5

private class MemoCounts(
    val hits: Long,
    val misses: Long
) {

    val ratio: Double get() = if (misses == 0L) Double.POSITIVE_INFINITY else hits.toDouble() / misses
}

private fun TextMemo.counts(): MemoCounts = MemoCounts(extentHitCount + breaksHitCount, extentMissCount + breaksMissCount)

/**
 * The positive control of the counts: the stage of [case] run twice on one memo. The first run works its texts out and stores them, the
 * second, with a new meter (a meter keeps its own readings) on the same memo, asks for the same texts and must work out none afresh and answer some from memory. This shows that the counts follow what the
 * memo holds, which is what a stage that has lost its memo would break; with no memo there is nothing to count. Returns what went wrong, or null.
 */
private fun memoControl(case: WordsCase): String? {
    val memo = TextMemo()
    fitLawWords(case.given, case.meter(exampleFonts.withTextMemo(memo)))
    val first = memo.counts()
    fitLawWords(case.given, case.meter(exampleFonts.withTextMemo(memo)))
    val second = memo.counts()

    if (first.misses > 0 && second.misses == first.misses && second.hits > first.hits)
        return null

    return "the second run on one memo made misses ${first.misses} -> ${second.misses} and hits ${first.hits} -> ${second.hits}"
}

private fun Double.share(): String = "%.3f".format(Locale.ROOT, this)

private fun Pair<String, Double>?.text(): String = this?.let { "${it.second.share()} at ${it.first}" } ?: "-"

/**
 * Writes build/law-fill/law-fill-table.txt to be read when the stage's choices change: for each reference on both brands, with the photograph and with the
 * cut-out product, and each of the five classes, the band, the cells the laws give, the cells kept, the headline's reach before
 * (at the given cells) and after (at the kept cells), the size of the product at the kept cells as a share of its size at the given cells
 * (the smallest over the sizes of the class), the counts refused for the product, the sizes that do not move with the cells, and whether the limit copy loses a
 * line it kept; then the wall time of the stage for each plan, and of the laws' layouts alone (which hold the clear check of the
 * marks) at each cell count of every band. The assertions are that the stage runs, loses no line of the limit copy, that for every plan the memo answers from memory at least
 * [MEMO_HIT_FLOOR] times for each text it works out afresh (with a control that a second run on one memo works out none), and that no plan takes
 * longer than the far trip-wire [STAGE_TRIP_WIRE_MS]. It measures the stage as a job runs it: the meter reads its fonts from a registry that carries a text memo, as the studio's job
 * context hands one to every stage. The one exception, decided on 2026-12-12: in a story laid at the foot the product comes before the optional
 * lines at the limit copy, which may leave out the subheadline, then the eyebrow, in that order, and never the headline, the button or the legal line
 * (the stage refuses a foot that would: LawStoryRows.kt, [footLimitLoss]); the campaign's own copy loses nothing. The other exception is the [topEntries]: a story that stands its
 * photograph at the top where the campaign's own copy loses no line, and the longest copy leaves out the line named, which is told in the proof as copy at the limits.
 */
@Tag("slow")
class LawWordsTableTest {
    @Test
    fun `the table of the fit of the words and the time it takes are written to build law-fill`() {
        Files.createDirectories(tableFolder)
        val table = StringBuilder()
        val times = StringBuilder()
        val lost = mutableListOf<String>()
        val slow = mutableListOf<String>()
        val cold = mutableListOf<String>()
        var cheapest: Pair<Double, WordsCase>? = null
        var optionalAtFoot = 0
        val named = mutableSetOf<TopEntry>()

        // One run before the timed ones, so that the fonts, the pictures and the JIT are warm for all of them.
        wordsCases().first().let { fitLawWords(it.given, it.meter(exampleFonts.withTextMemo(TextMemo()))) }

        for (case in wordsCases()) {
            // As a job runs it: the registry of a job carries the job's text memo (LayoutContext.kt), one for each plan here.
            val memo = TextMemo()
            val meter = case.meter(exampleFonts.withTextMemo(memo))
            val started = System.nanoTime()
            val fit = fitLawWords(case.given, meter)
            val stage = (System.nanoTime() - started) / NANOS_PER_MILLI
            val counts = memo.counts()

            if (stage > STAGE_TRIP_WIRE_MS)
                slow += "${case.name}: ${stage.toLong()} ms"

            if (counts.hits < counts.misses * MEMO_HIT_FLOOR)
                cold += "${case.name}: ${counts.hits} hits for ${counts.misses} misses"

            if (cheapest == null || stage < cheapest.first)
                cheapest = stage to case

            val direction = checkNotNull(case.given.plan.direction)
            val resolved = resolveSystem(direction, mutableListOf())
            val lawStarted = System.nanoTime()
            var layouts = 0

            for (shape in planShapes) {
                val cells = lawCells(shape, resolved) ?: continue

                for (at in cells.band) {
                    lawLayoutAt(shape, resolved, at)
                    layouts++
                }
            }

            val laws = (System.nanoTime() - lawStarted) / NANOS_PER_MILLI

            for (line in fit.lines) {
                val before = meter.read(case.given.template, line.shape).filter { it.key.endsWith(LIMIT_SUFFIX) }
                val after = meter.read(fit.accepted.template, line.shape).filter { it.key.endsWith(LIMIT_SUFFIX) }
                // In a story at the foot the product comes before the optional lines at the limit copy, which may leave out the
                // subheadline and then the eyebrow, in that order, and never the headline, the button or the legal line. In a story at the top
                // the limit copy loses only the lines [topEntries] names; everywhere else it loses no line it kept.
                val atFoot = line.shape == AspectClass.TALL && fit.story?.atFoot == true
                val atTop = line.shape == AspectClass.TALL && fit.story?.footNote?.startsWith(STORY_SPLIT_TOP_STEM) == true
                val added = after.flatMap { reading ->
                    val newlyOut = reading.leftOut - before.first { it.key == reading.key }.leftOut

                    val allowed = if (atFoot && reading.key.startsWith("story/")) {
                        newlyOut.filter { out ->
                            val slot = out.substringAfterLast(' ')

                            slot == "subheadline" || (slot == "eyebrow" && reading.leftOut.any { it.endsWith("subheadline") })
                        }
                    } else if (atTop && reading.key.startsWith("story/")) {
                        newlyOut.filter { out ->
                            val entry = topEntries.firstOrNull { it.case == case.name && out == "left out ${it.slot}" }
                            entry?.let { named.add(it) }

                            entry != null
                        }
                    } else {
                        emptyList()
                    }

                    if (atFoot)
                        optionalAtFoot += allowed.size

                    (newlyOut - allowed.toSet()).map { reading.key + " " + it }
                }

                if (added.isNotEmpty())
                    lost += "${case.name} ${line.shape}: $added"

                table.appendLine(
                    "${case.name} | ${line.shape} | band ${line.band} | given ${line.given} | kept ${line.chosen} | reach before ${line.worst[line.given].text()} | after ${line.worst[line.chosen].text()} | product at kept ${"%.2f".format(Locale.ROOT, line.productSize)} of given | refused for the product ${line.refused} | limit copy lost ${added.ifEmpty { "nothing" }} | floorStopped ${line.floorStopped} | fixed ${line.fixed}"
                )
            }

            val unchanged = planShapes.filterNot { shape -> fit.lines.any { it.shape == shape } }.joinToString { it.name }
            table.appendLine("${case.name} | not decided: $unchanged")
            val timed = "stage %.0f ms | laws' layouts alone %.0f ms for %d layouts".format(Locale.ROOT, stage, laws, layouts)
            val memoed = "memo hits %d | misses %d | ratio %.2f".format(Locale.ROOT, counts.hits, counts.misses, counts.ratio)
            times.appendLine("${case.name} | $timed | $memoed")
        }

        Files.writeString(tableFolder.resolve("law-fill-table.txt"), table.toString() + "\n" + times.toString())
        println(table)
        println(times)
        assertTrue(lost.isEmpty(), lost.toString())
        assertTrue(topEntries.toSet() == named, "every line named is left out at the longest copy at the top window, and no other: ${topEntries.toSet() - named} not met")
        assertTrue(optionalAtFoot > 0, "positive control: the limit copy of some story at the foot leaves out an optional line, as the rule for a story at the foot allows")
        assertTrue(cold.isEmpty(), "the memo answers from memory fewer than $MEMO_HIT_FLOOR times for each text it works out for: $cold")
        val control = memoControl(checkNotNull(cheapest).second)
        assertTrue(control == null, "positive control of the memo's counts: $control")
        assertTrue(slow.isEmpty(), "the stage takes longer than ${STAGE_TRIP_WIRE_MS.toLong()} ms for: $slow")
    }
}
