package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.format.formatProblems
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.LayoutFailure
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The sides the product accepts for a custom size: 16 to 4096 px each way (formatProblems), nothing else. */
private val customSides = 16..4096

/** The four designs that shipped first; they are the baseline the other eight are held to. */
private val shippingFour = listOf("diagonal", "orbit", "arch", "fullbleed")

/**
 * The width over height at which each aspect class begins (aspectClassOf): a size a pixel narrower is in the class
 * below.
 */
private val classEdgeRatios = listOf(0.35, 0.65, 0.90, 1.30, 2.20, 5.00)

/**
 * The sides the grid is made of: the smallest and the largest, the sizes of the standard ad slots and a few between.
 */
private val gridSides = listOf(16, 50, 100, 240, 300, 320, 400, 640, 728, 970, 1000, 1080, 1920, 4096)

/**
 * Sizes named in the brief or known to be tight: a 300x50 strip, a 240x400 and a 640x1000 tall, a 320x50 and a 320x100
 * banner and the corners of the bounds.
 */
private val namedSizes = listOf(
    300 to 50,
    240 to 400,
    640 to 1000,
    320 to 50,
    320 to 100,
    16 to 16,
    4096 to 4096,
    16 to 4096,
    4096 to 16
)

/**
 * Both sides of every class edge, at heights from tiny to the largest, so that the edge of each class is built from
 * either side.
 */
private val edgeSizes: List<Pair<Int, Int>> = classEdgeRatios.flatMap { ratio ->
    listOf(16, 50, 100, 250, 500, 1000, 2000, 4096).flatMap { height ->
        val width = ceil(height * ratio).toInt()
        listOf(width - 1 to height, width to height, height to width - 1, height to width)
    }
}

/**
 * Every custom size the sweep builds: the grid of sides, the named sizes and both sides of each class edge, each inside
 * the accepted bounds.
 */
internal val sweepSizes: List<Format> =
    (gridSides.flatMap { w -> gridSides.map { h -> w to h } } + namedSizes + edgeSizes)
        .asSequence()
        .filter { (w, h) -> w in customSides && h in customSides }
        .distinct()
        .map { (w, h) -> customFormat(w, h) }
        .toList()

/**
 * True when a refusal says that something the template lays out has no room: a decoration, the picture or a slot with
 * no area, or a box that cannot be placed.
 */
private fun LayoutFailure.hasNoArea(): Boolean =
    slot == "template" || "has no area" in reason || "lies outside the safe area" in reason

/**
 * The custom sizes the product accepts are 16 to 4096 px each way. Every design is laid out for both example brands at
 * a grid of them that holds the smallest and the largest sides, the edge of every aspect class from both sides, 300x50,
 * 240x400 and 640x1000, with the example words and with the words at the limits. A size may be refused because its
 * words cannot be set in it, but never because a decoration, the picture or a slot of the design has no area. The four
 * that shipped first are the baseline: a size one of them cannot build is recorded, not fixed, and a design of the
 * other eight is held to building every size that all four build.
 */
@Tag("slow")
class CustomSizeSweepTest {
    /** What a sweep found: the refusals by key and how many builds went through. */
    private class Sweep(
        val refused: Map<String, LayoutFailure>,
        val built: Int
    )

    /**
     * Every build of [templates] over the sweep, keyed by "id size brand copy": the refusals and how many were built.
     */
    private fun sweep(templates: List<Template>): Sweep {
        val refused = linkedMapOf<String, LayoutFailure>()
        var built = 0
        for (template in templates) for (format in sweepSizes) for (brand in exampleBrands) {
            val content = brand.content(brand.products.first(), "en")
            for ((copy, words) in listOf("example" to content, "limit" to limitCopy(content))) {
                when (val result = buildDocument(template, format, words, brand.tokens, exampleFonts)) {
                    is Built -> built++
                    is Failed -> refused["${template.id} ${format.width}x${format.height} ${brand.id} $copy"] = result.failure
                }
            }
        }
        return Sweep(refused, built)
    }

    /** The size, brand and words of a key (the design left out), which is what the first four are compared on. */
    private fun sizeOf(key: String) = key.split(" ").let { "${it[1]} ${it[2]} ${it[3]}" }

    @Test
    fun `every custom size inside the bounds is in the sweep, and the bounds are the ones the product accepts`() {
        assertEquals(
            emptyList<String>(),
            formatProblems(customFormat(16, 4096)) + formatProblems(customFormat(4096, 16))
        )
        assertTrue(
            formatProblems(customFormat(15, 100)).isNotEmpty() && formatProblems(customFormat(100, 4097)).isNotEmpty()
        )
        assertTrue(sweepSizes.size > 300, "sizes in the sweep: ${sweepSizes.size}")
        for (needed in namedSizes) assertTrue(
            sweepSizes.any { it.width == needed.first && it.height == needed.second },
            "$needed is in the sweep"
        )
        for (ratio in classEdgeRatios) {
            assertTrue(sweepSizes.any { it.width.toDouble() / it.height < ratio && it.width.toDouble() / it.height > ratio - 0.05 }, "a size just under $ratio")
            assertTrue(sweepSizes.any { it.width.toDouble() / it.height >= ratio && it.width.toDouble() / it.height < ratio + 0.05 }, "a size at or just over $ratio")
        }
    }

    @Test
    fun `none of the other eight is refused at a custom size that all four that shipped first build, and none for no area where one of the four is refused`() {
        val builtIn = builtInTemplates()
        val baseline = sweep(builtIn.filter { it.id in shippingFour })
        val newcomers = sweep(builtIn.filter { it.id !in shippingFour })
        val baselineSizes = baseline.refused.keys.map { sizeOf(it) }.toSet()
        val noAreaBaseline = baseline.refused.filter { it.value.hasNoArea() }.keys.map { sizeOf(it) }.toSet()
        val lines = buildList {
            add("custom sizes in the sweep: ${sweepSizes.size}; built by the four: ${baseline.built}, refused: ${baseline.refused.size}; built by the other eight: ${newcomers.built}, refused: ${newcomers.refused.size}")
            add("BASELINE, sizes the four that shipped first are refused at for a reason of no area: ${noAreaBaseline.size}")
            baseline.refused.filter { it.value.hasNoArea() }.forEach { add("  ${it.key}: ${it.value.slot}: ${it.value.reason}") }
            add("BASELINE, every other refusal of the four: ${baseline.refused.size - baseline.refused.count { it.value.hasNoArea() }}")
            baseline.refused.filter { !it.value.hasNoArea() }.forEach { add("  ${it.key}: ${it.value.slot}: ${it.value.reason}") }
            val strict = newcomers.refused.filter { it.value.hasNoArea() && sizeOf(it.key) !in noAreaBaseline }
            add("THE OTHER EIGHT, refused for no area at a size where the four are refused for another reason (they cannot build it either): ${strict.size}")
            strict.forEach { add("  ${it.key}: ${it.value.slot}: ${it.value.reason}") }
            add("THE OTHER EIGHT: ${newcomers.refused.size} refusals")
            newcomers.refused.forEach { add("  ${it.key}: ${it.value.slot}: ${it.value.reason}") }
        }
        Files.createDirectories(Path.of("build"))
        Files.write(Path.of("build/custom-size-sweep.txt"), lines)
        println("custom size sweep: " + lines.first() + " (the whole list is in build/custom-size-sweep.txt)")
        val noArea = newcomers.refused.filter { it.value.hasNoArea() && sizeOf(it.key) !in baselineSizes }
        assertEquals(
            emptyList<String>(),
            noArea.map { "${it.key}: ${it.value.slot}: ${it.value.reason}" }.take(40),
            "refused for no area: ${noArea.size}"
        )
        val worse = newcomers.refused.filter { sizeOf(it.key) !in baselineSizes }
        assertEquals(
            emptyList<String>(),
            worse.map { "${it.key}: ${it.value.slot}: ${it.value.reason}" }.take(40),
            "refused where all four build: ${worse.size}"
        )
    }
}
