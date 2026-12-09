package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The checks whose answer depends on where the layout put the copy and the logo; the others are about the words, the
 * files or the brand.
 */
private val layoutChecks = setOf(
    "safe_area",
    "text_squeezed",
    "text_overflow",
    "copy_spacing",
    "text_contrast",
    "logo_min_size",
    "logo_readable"
)

private fun CheckOutcome.isLayoutWarning() = check in layoutChecks && (status == Status.WARNING || status == Status.BLOCKING)

@Tag("slow")
class ExampleCampaignsReviewTest {
    private val formats = builtInFormats().filter { it.inDefaultSet }

    /**
     * What is wrong with every creative of the example campaign of [brand] made on [template]: one sentence each, empty
     * when sound.
     */
    private fun problemsOf(
        template: Template,
        brand: ExampleBrand,
        creatives: MutableList<String> = mutableListOf()
    ): List<String> {
        val problems = mutableListOf<String>()
        val brief = briefOf(brand)

        for (variant in CopyVariant.entries)
            for (locale in localesOf(brand))
                for (product in brief.products)
                    for (format in formats) {
                        val where = "${template.id} ${brand.id} $variant ${format.id} $locale ${product.id}"
                        val content = campaignContent(brand, variant, product, locale)
                        val review = reviewedCreative(template, format, brand, content)

                        if (review == null) { problems += "$where: the format could not be built"; continue }

                        creatives += where
                        review.outcomes.filter { it.isLayoutWarning() }.forEach { problems += "$where: ${it.status} ${it.check} ${it.layerId ?: ""}: ${it.message}" }
                        overlapProblems(review.document, review.context, format).forEach { problems += "$where: $it" }
                    }

        return problems
    }

    @Test
    fun `the example campaigns review without a layout warning`() {
        val problems = mutableListOf<String>()

        for (brand in exampleBrands) {
            val template = checkNotNull(builtInTemplate(brand.kit.brand.template)) { "${brand.id} names a template that is not built in" }
            val creatives = mutableListOf<String>()
            problems += problemsOf(template, brand, creatives)
            // 15 default formats x 2 products x 2 locales, for each of the two sets of words.
            assertEquals(60 * CopyVariant.entries.size, creatives.size, "creatives reviewed for ${brand.id}")
        }

        assertTrue(problems.isEmpty(), "layout warnings in the example campaigns (${problems.size}):\n" + problems.joinToString("\n"))
    }

    /**
     * "Try another layout" puts any template on any creative of either example campaign, so every template must review
     * clean with both example brands, not only the pair each example uses. The report file lists what is not clean; the
     * test then fails on it.
     */
    @Test
    fun `every template reviews without a layout warning under both example brands`() {
        val lines = mutableListOf<String>()
        val all = mutableListOf<String>()

        for (template in builtInTemplates())
            for (brand in exampleBrands) {
                val own = template.id == brand.kit.brand.template
                val problems = problemsOf(template, brand)
                all += problems
                lines += "${template.id} with ${brand.id}${if (own) " (the brand's own template)" else ""}: ${problems.size} problem(s)"
                problems.forEach { lines += "    $it" }
            }

        lines += ""
        lines += "Optional slots left out, by format (every built-in format, every template, both brands, both locales, both products, the sheet, brief and studio words):"
        val left = slotsLeftOut(builtInFormats())

        if (left.isEmpty())
            lines += "    none"

        left.entries.groupBy { it.key.first }.forEach { (formatId, entries) ->
            val format = builtInFormats().first { it.id == formatId }
            lines += "    $formatId (${format.width} x ${format.height}):"
            entries.forEach { (key, hits) -> lines += "        ${key.second}: ${hits.size} creative(s) under ${hits.map { it.substringBefore(' ') }.distinct().joinToString(", ")} (${whyCounts(hits)}), e.g. ${hits.first()}" }
        }
        lines += ""
        lines += "The legal line is left out on:"
        val legal = left.filterKeys { it.second == "legal" }

        if (legal.isEmpty())
            lines += "    no format"

        legal.forEach { (key, hits) -> lines += "    ${key.first}: ${hits.size} creative(s) under ${hits.map { it.substringBefore(' ') }.distinct().joinToString(", ")} (${whyCounts(hits)})" }
        val report = Path.of("build/campaign-review-survey.txt")
        Files.createDirectories(report.parent)
        Files.writeString(report, lines.joinToString("\n") + "\n")
        assertTrue(all.isEmpty(), "layout warnings under the example brands (${all.size}, see build/campaign-review-survey.txt):\n" + all.joinToString("\n"))
    }

    /**
     * Every set of words a creative of this brand is made with in the tests: the contact sheets', the command line's
     * and the studio's.
     */
    private fun wordsOf(
        brand: ExampleBrand,
        product: ExampleProduct,
        locale: String
    ): List<Pair<String, CreativeContent>> {
        val brief = briefOf(brand).products.first { it.id == product.id }

        return buildList {
            add("sheet" to brand.content(product, locale))
            CopyVariant.entries.mapTo(this) { it.name.lowercase() to campaignContent(brand, it, brief, locale) }
        }
    }

    /**
     * Every optional slot the words of both example campaigns have and a template does not draw, on [formats]: format
     * id and slot to where it happened, each with why: "no place in the layout" (the class has no item for it), "not
     * enough room" (the fit left it out) or "NOT RECORDED" (it is missing and the document does not say so, which is a
     * lie by omission). Only the layout is built, so this is cheap.
     */
    private fun slotsLeftOut(formats: List<Format>): Map<Pair<String, String>, List<String>> {
        val left = linkedMapOf<Pair<String, String>, MutableList<String>>()

        for (template in builtInTemplates())
            for (brand in exampleBrands)
                for (locale in localesOf(brand))
                    for (product in brand.products)
                        for (format in formats) {
                            for (words in wordsOf(brand, product, locale)) {
                                val content = words.second
                                val doc = (buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue).document
                                val drawn = doc.layers.map { it.slot }.toSet()
                                val recorded = doc.origin?.dropped.orEmpty().associate { it.slot to it.reason }
                                val has = buildList {
                                    if (!content.eyebrow.isNullOrBlank())
                                        add("eyebrow")

                                    if (!content.subheadline.isNullOrBlank())
                                        add("subheadline")

                                    if (!content.legal.isNullOrBlank())
                                        add("legal")

                                    if (content.badge.any { it.isNotBlank() })
                                        add("badge")
                                }

                                for (slot in has.filter { it !in drawn }) {
                                    val why = when {
                                        slot !in recorded -> "NOT RECORDED"
                                        recorded.getValue(slot).startsWith("this layout has no place") -> "no place in the layout"
                                        else -> "not enough room"
                                    }

                                    left.getOrPut(format.id to slot) { mutableListOf() } += "${template.id} ${brand.id} ${words.first} $locale ${product.id} [$why]"
                                }
                            }
                        }

        return left
    }

    private fun whyCounts(hits: List<String>) = hits
        .groupingBy { it.substringAfterLast('[').removeSuffix("]") }
        .eachCount()
        .entries
        .joinToString(", ") { "${it.key} ${it.value}" }

    /**
     * The social and video canvases (a short side of 600 px or more) are large enough for everything the example copy
     * says: no optional slot (eyebrow, subheadline, legal line, badge) is left out of any template there, whether the
     * fit gave it up for room or the layout class has no place for it. A slot the class has no place for counts as left
     * out, so a class without a legal line fails this.
     */
    @Test
    fun `no optional slot is left out on a format with a short side of 600 px or more`() {
        val big = builtInFormats().filter { minOf(it.width, it.height) >= 600 }
        assertTrue(big.size >= 5, "the social and video canvases: ${big.map { it.id }}")
        val left = slotsLeftOut(big)
        assertTrue(left.isEmpty(), "slots left out on the large canvases (${left.size}):\n" + left.entries.joinToString("\n") { "${it.key.first}: ${it.key.second}, e.g. ${it.value.first()} (${it.value.size} creatives)" })
    }

    /**
     * The engine tells the truth: a slot the content has is either drawn or listed in origin.dropped, on every built-in
     * format.
     */
    @Test
    fun `every slot the example words have is drawn or recorded as left out on every format`() {
        val unrecorded = slotsLeftOut(builtInFormats()).filterValues { hits -> hits.any { it.endsWith("[NOT RECORDED]") } }
        assertTrue(unrecorded.isEmpty(), "slots missing without a record:\n" + unrecorded.entries.joinToString("\n") { "${it.key.first}: ${it.key.second}, e.g. ${it.value.first { h -> h.endsWith("[NOT RECORDED]") }}" })
    }

    /** The hero is the picture the model happened to make: the two extremes a picture can be. */
    @Test
    fun `copy keeps its contrast on a white picture and on a black picture in every template`() {
        val problems = mutableListOf<String>()
        var reviewed = 0

        for (template in builtInTemplates())
            for (brand in exampleBrands)
                for (picture in listOf("white" to Color.WHITE, "black" to Color.BLACK)) {
                    val images = flatHeroes(brand, picture.second)

                    for (locale in exampleLocales)
                        for (product in brand.products)
                            for (format in formats)
                                for (words in wordsOf(brand, product, locale)) {
                                    val review = reviewedCreative(template, format, brand, words.second, images) ?: continue
                                    reviewed++
                                    review.outcomes.filter { it.check == "text_contrast" && (it.status == Status.WARNING || it.status == Status.BLOCKING) }.forEach {
                                        problems += "${template.id} ${brand.id} ${picture.first} ${words.first} ${format.id} $locale ${product.id}: ${it.layerId}: ${it.message}"
                                    }
                                }
                }

        assertTrue(reviewed > 0)
        assertTrue(
            problems.isEmpty(),
            "text_contrast on a flat picture (${problems.size} of $reviewed creatives):\n" + problems.joinToString("\n")
        )
    }
}
