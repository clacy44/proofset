package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The size word's headline ceiling is one step higher (PlanCompiler.kt, headlineItem): small 1.00, regular 1.15, large
 * 1.30 of the family's headline, where it was 0.85, 1.00, 1.15, with the minimum as it was. The fit walks the old sizes
 * still, below the new ones (FitItem.headroom), so no build may come out worse: this compares every build of every plan
 * on file with the same template at the old ceiling ([oldCeiling], which is the template with the headroom taken off),
 * in both brands, both languages and all sizes, as the plan is written and as the fill leaves it.
 */
internal fun Template.oldCeiling(): Template = copy(
    layouts = layouts.mapValues { (_, layout) ->
        layout.copy(
            stacks = layout.stacks.map { stack ->
                stack.copy(
                    items = stack.items.map { item ->
                        if (item.style.headroom == 1.0) item else item.copy(style = item.style.copy(maxSize = scaled(item.style.maxSize, 1.0 / item.style.headroom), headroom = 1.0))
                    }
                )
            }
        )
    }
)

private fun filesOf(folder: String): List<String> = runCatching { Files.list(Path.of(folder)).use { files -> files
    .map { it.toString().replace('\\', '/') }
    .filter { it.endsWith(".json") }
    .sorted()
    .toList() } }.getOrDefault(emptyList())

/**
 * Every plan on file: the worked plans, the plans of the other folders that read as plans, the four systems of this
 * lane and the six the model wrote.
 */
private val plansOnFile: List<Pair<String, LayoutPlan>> by lazy {
    val folders = listOf("src/main/resources/layouts/worked", "src/test/resources/layout-fill-plans", "src/test/resources/layout-plans", "src/test/resources/layout-made-by-model", "src/test/resources/layout-mend")
    buildList {
        folders.flatMap { filesOf(it) }.mapNotNullTo(this) { file ->
            runCatching { readPlan(file) }.getOrNull()?.let { file.substringAfter("resources/") to it }
        }
        systemSpecs.mapTo(this) { "system " + it.id to it.plan }
    }.filter { (_, plan) -> compilePlan(plan, "headroom") is PlanResult.Ok }
}

private val modelFixtureNames = setOf(
    "live1-1-arch",
    "live1-2-red-geometric",
    "live1-3-orbit",
    "live2-1-orbit",
    "live2-2-arch",
    "live2-3-diagonal-flash-script"
)

private class Pair2(
    val shape: AspectClass,
    val model: Boolean,
    val old: Double,
    val now: Double,
    val short: Double
)

@Tag("slow")
class PlanHeadlineCeilingTest {
    @Test
    fun `no build is worse for the size word's higher ceiling, and the headlines that grew are counted`() {
        val formats = builtInFormats()
        val results = mutableListOf<Pair2>()
        var builds = 0
        val problems = mutableListOf<String>()

        for (brand in exampleBrands) {
            val example = splitExamples.first { it.brand === brand }
            val meter = campaignMeter(
                formats,
                listOf("en", "es-MX").associateWith { example.content(it) },
                brand.tokens,
                exampleFonts
            )

            for ((name, plan) in plansOnFile) {
                val model = modelFixtureNames.any { name.contains(it) }
                val plain = AcceptedPlan(plan, compiled(plan))
                val filled = fillPlan(plain, meter).accepted

                for ((label, accepted) in listOf("plain" to plain, "filled" to filled)) {
                    val now = accepted.template
                    val old = now.oldCeiling()

                    for (format in formats)
                        for (locale in listOf("en", "es-MX")) {
                            val content = example.content(locale)
                            val before = buildDocument(old, format, content, brand.tokens, exampleFonts)
                            val after = buildDocument(now, format, content, brand.tokens, exampleFonts)
                            val where = "$name $label ${brand.id} ${format.id}/$locale"
                            builds++

                            if (before !is BuildResult.Built)
                                continue

                            if (after !is BuildResult.Built) { problems += "$where: built before, not now"; continue }

                            val was = before.document.layers
                                .filterIsInstance<Layer.Text>()
                                .first { it.slot == "headline" }
                                .fontSize
                            val is_ = after.document.layers
                                .filterIsInstance<Layer.Text>()
                                .first { it.slot == "headline" }
                                .fontSize
                            val leftBefore = before.document.origin?.dropped?.map { "left out " + it.slot }.orEmpty() + before.document.origin?.squeezed?.map { "squeezed " + it.slot }.orEmpty()
                            val leftNow = after.document.origin?.dropped?.map { "left out " + it.slot }.orEmpty() + after.document.origin?.squeezed?.map { "squeezed " + it.slot }.orEmpty()

                            if (is_ < was - 0.01)
                                problems += "$where: headline $was became $is_"

                            if (!leftBefore.containsAll(leftNow))
                                problems += "$where: ${leftNow - leftBefore.toSet()} is new"

                            results += Pair2(
                                layoutClassOf(format),
                                model && label == "filled",
                                was,
                                is_,
                                minOf(format.width, format.height).toDouble()
                            )
                        }
                }
            }
        }

        fun median(values: List<Double>) = values.sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        val out = StringBuilder("plans=${plansOnFile.size} (${plansOnFile.joinToString { it.first.substringAfterLast('/') }})\nbuilds compared=$builds, built before=${results.size}, problems=${problems.size}\n")
        val grown = results.filter { it.now > it.old + 0.01 }
        out.appendLine("grew=${grown.size} same=${results.count { abs(it.now - it.old) <= 0.01 }} smaller=${results.count { it.now < it.old - 0.01 }}")

        for (shape in planShapes) {
            val all = results.filter { it.shape == shape }
            val g = all.filter { it.now > it.old + 0.01 }
            val m = all.filter { it.model }
            out.appendLine("${shape.word}: builds=${all.size} grew=${g.size} median growth of those that grew=%.1f%% median over all=%.1f%%  | model fixtures filled: median headline/short before=%.4f after=%.4f (n=${m.size}, grew ${m.count { it.now > it.old + 0.01 }})".format(
                100 * median(g.map { it.now / it.old - 1 }),
                100 * median(all.map { it.now / it.old - 1 }),
                median(m.map { it.old / it.short }),
                median(m.map { it.now / it.short })
            ))
        }

        File("build/headline-ceiling.txt").writeText(out.toString() + problems.take(60).joinToString("\n"))
        assertEquals(emptyList(), problems.take(20), "builds that came out worse")
        assertTrue(grown.isNotEmpty(), "some headlines grew")
    }

    @Test
    fun `a size word's ceiling is the next word's old one, and the minimum is as it was`() {
        val plan = readPlan("src/test/resources/layout-fill-plans/live1-1-arch.json")

        fun style(size: HeadlineSize): Pair<Double, Double> {
            val layouts = plan.layouts.with(
                AspectClass.SQUARE,
                plan.layouts.square.let { it.copy(text = it.text.copy(size = size)) }
            )
            val template = compiled(plan.copy(layouts = layouts))
            val item = template.layouts.getValue(AspectClass.SQUARE).stacks.flatMap { it.items }.first { it.slot == "headline" }
            return item.style.headroom to scaledRatio(item.style.maxSize, item.style.minSize)
        }

        assertEquals(1.0 / 0.85, style(HeadlineSize.SMALL).first, 1e-9)
        assertEquals(1.15, style(HeadlineSize.REGULAR).first, 1e-9)
        assertEquals(1.30 / 1.15, style(HeadlineSize.LARGE).first, 1e-9)
    }

    private fun scaledRatio(max: String, min: String) = max.length.toDouble() / min.length
}
