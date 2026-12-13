package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.GROUPED_GAP_TIMES
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeterWith
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The words of a skyscraper are grouped, not spread: on the law's four references (both picture kinds) at both skyscraper sizes, in both languages and at the longest copy, no gap of the
 * words' stack is wider than twice the largest gap the stack has of its own, where the same stack in the half-page and the story is still spread over its column as before. That the grouped
 * stack stands in the middle of its column is read of a stack of its own, in WordsSpreadTest.
 */
@Tag("slow")
class SkyscraperGroupTest {
    private val formats = builtInFormats()
    private val skyscrapers = formats.filter { it.id == "skyscraper" || it.id == "wide-skyscraper" }
    private val cases = wordsCases().filter { it.brand.id == "migasol" }

    private fun CreativeDocument.words(slots: Set<String>) = layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot in slots }.sortedBy { it.y }

    private fun gaps(words: List<Layer>) = words.zipWithNext { upper, lower -> lower.y - (upper.y + upper.height) }

    @Test
    fun `at a skyscraper no gap of the words is wider than twice the stack's own largest, and the half-page and the story still spread`() {
        var grouped = 0
        var spreadElsewhere = 0

        for (case in cases) {
            val template = case.given.template
            val first = case.pictures.first()

            for (format in skyscrapers + formats.filter { it.id == "half-page" || it.id == "story" })
                for ((language, content) in case.copy)
                    for ((name, words) in listOf("campaign" to content, "limit" to limitCopy(content))) {
                        val drawn = words.heroedBy(first)
                        val on = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions(spreadWords = true)) as? BuildResult.Built ?: continue
                        val off = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions(spreadWords = false)) as? BuildResult.Built ?: continue
                        val skyscraper = format in skyscrapers
                        val shape = if (skyscraper) AspectClass.SKYSCRAPER else AspectClass.TALL
                        val main = (if (format.id == "story") template.story else template.layouts[shape])?.stacks?.firstOrNull { it.id == "main" } ?: continue
                        val slots = main.items.map { it.slot }.toSet()
                        val natural = off.document.words(slots)
                        val laid = on.document.words(slots)
                        val where = "${case.name} ${format.id} $language $name"

                        if (natural.size < 2 || natural.map { it.slot } != laid.map { it.slot })
                            continue

                        if (skyscraper) {
                            val largest = gaps(natural).max()

                            assertTrue(gaps(laid).all { it <= maxOf(GROUPED_GAP_TIMES * largest, largest) + 0.5 }, "$where: gaps ${gaps(laid)} against the largest of its own $largest")

                            grouped++
                        } else if ((on.document.origin?.wordsSpread ?: 0.0) > 0.0)
                            spreadElsewhere++
                    }
        }

        assertTrue(grouped > 0, "positive control: skyscrapers were measured")
        assertTrue(spreadElsewhere > 0, "control: the half-page and the story still spread their words")
    }

    private fun productArea(document: CreativeDocument): Double = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }?.let { it.width * it.height } ?: 0.0

    @Test
    fun `grouping the words of a skyscraper never draws a product smaller than the words as they stood`() {
        var compared = 0

        for (case in wordsCases()) {
            val meter = lawWordsMeter(formats, case.copy, case.brand.tokens, exampleFonts, case.pictures)
            val template = fitLawWords(case.given, meter).accepted.template
            val first = case.pictures.first()

            for (format in skyscrapers)
                for ((language, content) in case.copy)
                    for ((name, words) in listOf("campaign" to content, "limit" to limitCopy(content))) {
                        val drawn = words.heroedBy(first)
                        val grouped = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                        val stood = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions().ungrouped()) as? BuildResult.Built ?: continue

                        assertTrue(productArea(grouped.document) >= productArea(stood.document) - 0.5, "${case.name} ${format.id} $language $name: the product is drawn smaller")

                        compared++
                    }
        }

        assertTrue(compared > 0, "positive control: products were compared")
    }

    @Test
    fun `the rows of a skyscraper's photograph are read with its words as they stood, whatever grouping them would read`() {
        var differing = 0
        var compared = 0

        for (case in wordsCases()) {
            val limited = case.copy.entries.associate { (language, content) -> (language + LIMIT_SUFFIX) to limitCopy(content) }

            // The two readings are made by hand, with the options each one means, and not through the stage's own choice of options: the stage is what is compared with them.
            fun meterWith(options: BuildOptions): WordsMeter = object : WordsMeter by campaignMeterWith(formats, case.copy + limited, case.brand.tokens, exampleFonts, case.pictures, seeProduct = true, options = options) {
                override val pictureKind: PictureKind? = case.pictures.firstOrNull()?.facts?.kind
                override val pictureLocated: Boolean = case.pictures.firstOrNull()?.facts?.located == true
                override val pictures: List<LabeledFacts> = case.pictures
            }

            val grouped = meterWith(BuildOptions())
            val stood = meterWith(BuildOptions().ungrouped().unframed())
            val read = lawWordsMeter(formats, case.copy, case.brand.tokens, exampleFonts, case.pictures)

            fun rows(meter: WordsMeter) = fitLawWords(case.given, meter).lines.firstOrNull { it.shape == AspectClass.SKYSCRAPER }?.chosen

            assertEquals(rows(stood), rows(read), "${case.name}: the law reads the words as they stood")
            if (rows(grouped) != rows(stood)) differing++
            compared++
        }

        println("SKYSCRAPER-GROUP cases where grouped words would have changed the rows: $differing")
        assertEquals(wordsCases().size, compared, "every case was compared")
        // No reference reaches a row that grouping would change (the count above is 0 on every case): the control that the equality guards something is made on the live plan, in LiveGroupedWordsTest.
    }

    @Test
    fun `a skyscraper's headline is never set smaller for grouping its words, and no line is left out or squeezed for it`() {
        var larger = 0
        var compared = 0

        for (case in wordsCases()) {
            val meter = lawWordsMeter(formats, case.copy, case.brand.tokens, exampleFonts, case.pictures)
            val template = fitLawWords(case.given, meter).accepted.template
            val first = case.pictures.first()

            for (format in skyscrapers)
                for ((language, content) in case.copy)
                    for ((name, words) in listOf("campaign" to content, "limit" to limitCopy(content))) {
                        val drawn = words.heroedBy(first)
                        val grouped = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                        val stood = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions().ungrouped()) as? BuildResult.Built ?: continue
                        val where = "${case.name} ${format.id} $language $name"
                        val sizes = { document: CreativeDocument -> document.layers.filterIsInstance<Layer.Text>().filter { it.slot != null }.associate { it.slot to it.fontSize } }
                        val was = sizes(stood.document)
                        val now = sizes(grouped.document)

                        for ((slot, size) in was)
                            assertTrue((now[slot] ?: 0.0) >= size - 0.01, "$where: $slot is set at ${now[slot]} px and was set at $size px")

                        assertTrue(
                            grouped.document.origin?.dropped.orEmpty().map { it.slot }.toSet().all { it in stood.document.origin?.dropped.orEmpty().map { dropped -> dropped.slot } },
                            "$where: a line is left out that was kept"
                        )
                        assertTrue((grouped.document.origin?.squeezed?.size ?: 0) <= (stood.document.origin?.squeezed?.size ?: 0), "$where: a line is squeezed that was not")

                        if ((now["headline"] ?: 0.0) > (was["headline"] ?: 0.0) + 0.5)
                            larger++

                        compared++
                    }
        }

        assertTrue(compared > 0, "positive control: skyscrapers were compared")
        println("SKYSCRAPER-GROUP headlines set larger than they stood: $larger of $compared")
    }
}
