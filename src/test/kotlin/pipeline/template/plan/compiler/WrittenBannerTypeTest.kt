package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The size of the headline a written wide or strip is built with, beside the family's at the same size, and with the one
 * input changed at a time (the text column's width, the size word), written to build/banner-headline-sizes.txt.
 */
@Tag("slow")
class WrittenBannerTypeTest {
    private val brand = exampleBrands.first()

    private fun headline(plan: LayoutPlan, id: String): String {
        val format = builtInFormats().single { it.id == id }

        val template = when (val result = compilePlan(plan, "made-test")) {
            is PlanResult.Ok -> result.value
            is PlanResult.Refused -> throw AssertionError("the plan is refused: " + result.problems.joinToString())
        }

        val built = buildDocument(template, format, brand.content(brand.products.first(), "en"), brand.tokens, exampleFonts)

        if (built is BuildResult.Failed)
            return "does not build (${built.failure.slot}: ${built.failure.reason})"

        val size = (built as BuildResult.Built).document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }?.fontSize

        val slots = built.document.layers.filterIsInstance<Layer.Text>().mapNotNull { it.slot }.joinToString("+")

        return String.format(Locale.ROOT, "%.1f", size) + " [" + slots + "]"
    }

    @Test
    fun `the headline of a written banner is written beside the family's at each banner size`() {
        val family = basePlan
        val written = basePlan.withBanners(wideRow(4), stripRow(2))
        val widened = basePlan.withBanners(wideRow(3).let { it.copy(text = it.text.copy(area = Area(1, 0, 8, 10))) }, stripRow(2))
        val large = basePlan.withBanners(wideRow(4).let { it.copy(text = it.text.copy(size = HeadlineSize.LARGE)) }, stripRow(2))
        val full = basePlan.withBanners(wideRow(3).let { it.copy(text = it.text.copy(area = Area(1, 0, 8, 12))) }, stripRow(2))
        val lines = mutableListOf("landscape size word: ${basePlan.layouts.landscape.text.size}")
        var compared = 0

        for (format in builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP }) {
            val sizes = listOf(family, written, widened, large, full).map { headline(it, format.id) }
            lines += "${format.id} ${format.width}x${format.height}: family ${sizes[0]} written ${sizes[1]} written 8 columns ${sizes[2]} written large ${sizes[3]} written 8 columns and 12 rows ${sizes[4]}"

            if (sizes.none { it.startsWith("does not") })
                compared++
        }

        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of("build/banner-headline-sizes.txt"), lines.joinToString("\n") + "\n")
        assertTrue(compared >= 4, lines.toString())
        Locale.getDefault()
    }
}
