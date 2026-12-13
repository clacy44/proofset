package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.check.document.turnedBounds
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.decodeDocument
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

@Tag("slow")
class TemplatesTest {
    private val templates = builtInTemplates()
    private val formats = builtInFormats()

    @Test
    fun `the twelve designs decode, pass their own checks and cover all seven aspect classes`() {
        assertEquals(builtInTemplateIds, templates.map { it.id })
        assertEquals(
            listOf(
                "diagonal",
                "orbit",
                "arch",
                "fullbleed",
                "quiet-arcs",
                "swiss-grid",
                "poster-type",
                "gallery-mat",
                "mid-band",
                "quarter-disc",
                "ticket-stub",
                "bottom-shelf"
            ),
            builtInTemplateIds
        )
        templates.forEach { template ->
            assertEquals(emptyList(), templateProblems(template), template.id)
            assertEquals(AspectClass.entries.toSet(), template.layouts.keys, template.id)
            assertTrue(template.categories.isNotEmpty(), template.id)
        }
        assertEquals(17, formats.size)
    }

    @Test
    fun `every template builds at every preset, for both brands, both locales and both products, inside the safe area`() {
        val failures = mutableListOf<LayoutFailure>()
        val problems = mutableListOf<String>()
        val dropped = mutableListOf<String>()
        val squeezed = mutableListOf<String>()
        var built = 0

        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales)
                        for (product in brand.products) {
                            val where = "${template.id} ${format.id} ${brand.id} $locale ${product.id}"

                            when (val result = buildDocument(template, format, brand.content(product, locale), brand.tokens, exampleFonts)) {
                                is BuildResult.Failed -> failures += result.failure
                                is BuildResult.Built -> {
                                    built++
                                    problems += checkDocument(where, result.document, brand.context(locale))
                                    result.document.origin!!.let { origin ->
                                        origin.dropped.forEach { dropped.add("$where: ${it.slot} (${it.reason})") }
                                        origin.squeezed.forEach { squeezed.add("$where: ${it.slot} (squeezed to ${"%.1f".format(it.size)} px, below the ${"%.1f".format(it.minimum)} px minimum of this layout)") }
                                    }
                                }
                            }
                        }

        TemplateReport.put(
            "1 example copy",
            "built $built of ${templates.size * formats.size * exampleBrands.size * exampleLocales.size * 2}\n\nFAILURES\n" +
                failures.joinToString("\n") { "${it.templateId} ${it.formatId} ${it.productId} ${it.locale}: ${it.slot}: ${it.reason}" } +
                "\n\nPROBLEMS\n" + problems.joinToString("\n") + "\n\nSQUEEZED\n" + squeezed.joinToString("\n") +
                "\n\nDROPPED\n" + dropped.joinToString("\n") + "\n"
        )
        assertTrue(failures.isEmpty(), "layout failures (see build/template-report.txt):\n" + failures.joinToString("\n") {
            "${it.templateId} ${it.formatId} ${it.productId} ${it.locale}: ${it.slot}: ${it.reason}"
        })
        assertTrue(problems.isEmpty(), "problems:\n" + problems.joinToString("\n"))
        assertEquals(templates.size * formats.size * exampleBrands.size * exampleLocales.size * 2, built)
    }

    /** What is wrong with one built document; empty when it is sound. */
    private fun checkDocument(where: String, document: CreativeDocument, renderContext: RenderContext): List<String> = buildList {
        validateDocument(document).forEach { add("$where: invalid: $it") }

        if (decodeDocument(encodeDocument(document)) != document)
            add("$where: does not survive a round trip through JSON")

        val s = document.artboard.safeArea
        val safe = Box(s.left, s.top, document.artboard.width - s.left - s.right, document.artboard.height - s.top - s.bottom)

        for (layer in document.layers) {
            if (layer.slot != null && layer.id != layer.slot)
                add("$where: layer ${layer.id} has slot ${layer.slot}")

            val box = Box(layer.x, layer.y, layer.width, layer.height)

            when (layer) {
                is Layer.Text -> {
                    val m = measureLayer(layer, renderContext)
                    // Descenders of the last line may sit about 0.07 em below the box at line height 0.98.
                    val slack = 0.1 * layer.fontSize + 0.5

                    if (!inside(m.bounds, safe, slack))
                        add("$where: text ${layer.id} ink ${m.bounds} leaves the safe area $safe")

                    if (!inside(box, safe, 0.5))
                        add("$where: text ${layer.id} box $box leaves the safe area $safe")

                    val t = m.text!!

                    if (t.overflow)
                        add("$where: text ${layer.id} overflows its box")

                    if (t.missingGlyphs)
                        add("$where: text ${layer.id} has glyphs the font cannot draw")

                    if (t.fontFallback)
                        add("$where: text ${layer.id} fell back to another font")

                    if (t.fontSize < layer.fit!!.minSize - 0.01)
                        add("$where: text ${layer.id} is below its own minimum")
                }
                is Layer.Cta -> {
                    if (!inside(box, safe, 0.5))
                        add("$where: CTA box $box leaves the safe area $safe")

                    val t = measureLayer(layer, renderContext).text!!

                    if (t.overflow || t.fontFallback || t.missingGlyphs)
                        add("$where: CTA label does not fit or cannot be drawn: $t")
                }
                is Layer.Logo -> {
                    if (!inside(box, safe, 0.5))
                        add("$where: logo box $box leaves the safe area $safe")

                    // The brand check's minimum: the larger of 5 percent of the short side and 20 px
                    // (check/DocumentChecks.kt logoMinSize).
                    val limit = maxOf(0.05 * minOf(document.artboard.width, document.artboard.height), 20.0)
                    val drawn = measureLayer(layer, renderContext).bounds.height

                    if (drawn < limit)
                        add("$where: logo is ${"%.1f".format(drawn)} px tall, below the minimum ${"%.1f".format(limit)} px")
                }
                // A badge carries words, so it belongs inside the safe area like any text: its drawn bounds, turned as
                // it is, and its box.
                is Layer.Badge -> {
                    val drawn = turnedBounds(measureLayer(layer, renderContext).bounds, layer)

                    if (!inside(drawn, safe, 1.0))
                        add("$where: badge ink $drawn leaves the safe area $safe")

                    if (!inside(turnedBounds(box, layer), safe, 1.0))
                        add("$where: badge box $box leaves the safe area $safe")
                }
                else -> {}
            }
        }

        if (document.layers.none { it.id == "headline" })
            add("$where: no headline")

        if (document.layers.none { it.id == "cta" })
            add("$where: no CTA")

        if (document.layers.none { it.id == "logo" })
            add("$where: no logo")
    }

    private fun inside(box: Box, area: Box, slack: Double) =
        box.x >= area.x - slack && box.y >= area.y - slack &&
            box.x + box.width <= area.x + area.width + slack && box.y + box.height <= area.y + area.height + slack

    @Test
    fun `no text, button or logo overlaps another, and no badge sits on any of them, in any of their documents`() {
        val offenders = overlapOffenders("", { it.products }) { it.tokens }
        val report = Path.of("build/overlap-report.txt")
        Files.createDirectories(report.parent)
        Files.writeString(report, "offenders: ${offenders.size}\n" + offenders.joinToString("\n") + "\n")
        assertTrue(offenders.isEmpty(), "overlaps (${offenders.size}, see build/overlap-report.txt):\n" + offenders.joinToString("\n"))
    }

    /**
     * Every piece of copy, the logo and the badge of every document of the examples under the tokens [tokensOf] gives,
     * kept apart; what is not is listed.
     */
    private fun overlapOffenders(
        label: String,
        productsOf: (ExampleBrand) -> List<ExampleProduct>,
        tokensOf: (ExampleBrand) -> BrandTokens
    ): List<String> {
        val offenders = mutableListOf<String>()

        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales)
                        for (product in productsOf(brand)) {
                            val tokens = tokensOf(brand)
                            val doc = (buildDocument(template, format, brand.content(product, locale), tokens, exampleFonts) as BuildResult.Built).document
                            val ctx = RenderContext(tokens, exampleFonts, brand.images, Locale.forLanguageTag(locale))
                            offenders += overlapProblems(doc, ctx, format).map {
                                "$label${template.id} ${format.id} ${brand.id} $locale ${product.id}: $it"
                            }
                        }

        return offenders
    }

    @Test
    fun `the safe area, the checks of a document and the spacing of its copy hold under every typography pairing`() {
        val problems = mutableListOf<String>()
        val overlaps = mutableListOf<String>()
        var built = 0

        for (pairing in typographyPairings) {
            val tokensOf = { brand: ExampleBrand -> brand.under(pairing) }

            for (template in templates)
                for (format in formats)
                    for (brand in exampleBrands)
                        for (locale in exampleLocales) {
                            val product = brand.products.first()
                            val tokens = tokensOf(brand)
                            val where = "[${pairing.name}] ${template.id} ${format.id} ${brand.id} $locale ${product.id}"
                            val doc = (buildDocument(template, format, brand.content(product, locale), tokens, exampleFonts) as? BuildResult.Built)?.document
                                ?: run { problems += "$where: does not build"; null } ?: continue
                            built++
                            problems += checkDocument(
                                where,
                                doc,
                                RenderContext(tokens, exampleFonts, brand.images, Locale.forLanguageTag(locale))
                            )
                        }

            overlaps += overlapOffenders("[${pairing.name}] ", { listOf(it.products.first()) }, tokensOf)
        }

        TemplateReport.put(
            "3 typography pairings",
            "pairings: ${typographyPairings.size}, built $built\n\nPROBLEMS (${problems.size})\n" + problems.joinToString("\n") +
                "\n\nOVERLAPS (${overlaps.size})\n" + overlaps.joinToString("\n") + "\n"
        )
        assertTrue(problems.isEmpty(), "problems under a typography pairing (see build/template-report.txt): ${problems.size}\n" + problems.take(40).joinToString("\n"))
        assertTrue(overlaps.isEmpty(), "overlaps under a typography pairing (see build/template-report.txt): ${overlaps.size}\n" + overlaps.take(40).joinToString("\n"))
    }

    @Test
    fun `a hero window aspect is reported for every class that has a hero, and matches the built layer`() {
        for (template in templates)
            for (format in formats) {
                val aspect = heroWindowAspect(template, format)
                val brand = migasol
                val doc = (buildDocument(template, format, brand.content(brand.products[0], "en"), brand.tokens, exampleFonts) as BuildResult.Built).document
                val hero = doc.layers.filterIsInstance<Layer.Image>().singleOrNull()
                assertNotNull(aspect, "${template.id} ${format.id}")
                assertNotNull(hero, "${template.id} ${format.id}")
                assertEquals(aspect, hero.width / hero.height, 1e-9, "${template.id} ${format.id}")
            }
    }

    @Test
    fun `a creative with no hero yet is built without the hero and says so`() {
        val brand = migasol
        val content = brand.content(brand.products[0], "en", withHero = false)

        for (template in templates) {
            val doc = (buildDocument(template, formats.first(), content, brand.tokens, exampleFonts) as BuildResult.Built).document
            assertTrue(doc.layers.none { it is Layer.Image }, template.id)
            assertEquals("no hero image yet", doc.origin!!.dropped.single { it.slot == "hero" }.reason, template.id)
        }
    }

    @Test
    fun `a slot with no content is neither built nor reported as dropped`() {
        val brand = larkwell
        val content = brand.content(brand.products[0], "en").copy(
            eyebrow = null,
            subheadline = " ",
            cta = null,
            legal = null,
            badge = emptyList()
        )
        val doc = (buildDocument(templates.first(), formats.first(), content, brand.tokens, exampleFonts) as BuildResult.Built).document
        assertEquals(listOf("headline"), doc.layers.filter { it.slot in setOf("eyebrow", "headline", "subheadline", "cta", "legal", "badge") }.map { it.id })
        assertTrue(doc.origin!!.dropped.isEmpty())
    }

    @Test
    fun `a headline that cannot be set in its column fails the format and names the reason`() {
        val brand = migasol
        val content = brand
            .content(brand.products[0], "en")
            .copy(headline = "Supercalifragilisticexpialidocious ".repeat(6))
        val format = formats.first { it.id == "mobile-banner" }
        val result = buildDocument(templates.first(), format, content, brand.tokens, exampleFonts)
        val failure = (result as BuildResult.Failed).failure
        assertEquals("headline", failure.slot)
        assertEquals("mobile-banner", failure.formatId)
        assertTrue(failure.reason.isNotBlank())
    }

    @Test
    fun `classes are chosen from the format's shape`() {
        assertEquals(AspectClass.STRIP, aspectClassOf(728, 90))
        assertEquals(AspectClass.SKYSCRAPER, aspectClassOf(120, 600))
    }

    private fun archWith(change: (ClassLayout) -> ClassLayout): Template {
        val base = builtInTemplate("arch")!!

        return base.copy(
            layouts = base.layouts + (AspectClass.SQUARE to change(base.layouts.getValue(AspectClass.SQUARE)))
        )
    }

    @Test
    fun `the template check takes a polygon shape or a hero mask of 256 points and refuses one of 257`() {
        fun polygon(count: Int) = List(count) { Point(0.5, 0.5) }

        fun shapeProblems(count: Int) = templateProblems(archWith {
            val box = BoxSpec("0w", "0h", "0.5w", "0.5h")
            it.copy(shapes = it.shapes + ShapeSpec("poly", "Poly", ShapeKind.POLYGON, box, polygon(count)))
        })

        fun maskProblems(count: Int) = templateProblems(archWith {
            it.copy(hero = checkNotNull(it.hero).copy(mask = Mask(ShapeKind.POLYGON, points = polygon(count))))
        })

        assertEquals(256, MAX_POLYGON_POINTS)

        for (problems in listOf(::shapeProblems, ::maskProblems)) {
            assertTrue(problems(MAX_POLYGON_POINTS).isEmpty(), "256 points: ${problems(MAX_POLYGON_POINTS)}")
            assertTrue(problems(MAX_POLYGON_POINTS + 1).single().contains("a polygon needs 3 to 256 points"))
            assertTrue(problems(2).single().contains("a polygon needs 3 to 256 points"))
        }
    }

    @Test
    fun `the template check refuses a number that is not finite and one far outside what the built-ins use, and still accepts every built-in`() {
        fun problems(change: (ClassLayout) -> ClassLayout) = templateProblems(archWith(change))
        val hugeNumber = "9".repeat(400)
        // The built-ins' largest terms are 1.6 of w, 1.16 of h, 1.25 of u and 84 px; the bound is 5 of w, h or u and
        // 2048 px.
        assertTrue(problems { it }.isEmpty())
        assertTrue(problems { it.copy(logo = it.logo.copy(w = "5w")) }.isEmpty())
        assertTrue(problems { it.copy(logo = it.logo.copy(w = "2048px - 5h")) }.isEmpty())
        assertTrue(problems { it.copy(logo = it.logo.copy(w = "${hugeNumber}w")) }.single().let { "arch/square logo w" in it && "not finite" in it && hugeNumber !in it })
        assertTrue(problems { it.copy(logo = it.logo.copy(h = "5.01u")) }.single().let { "arch/square logo h" in it && "5.01u" in it && "further from zero" in it })
        assertTrue(problems { it.copy(logo = it.logo.copy(y = "-2049px")) }.single().let { "arch/square logo y" in it && "further from zero" in it })
        val hero = checkNotNull(builtInTemplate("arch")!!.layouts.getValue(AspectClass.SQUARE).hero)

        for ((what, change) in listOf<Pair<String, (HeroSpec) -> HeroSpec>>(
            "focusX" to { it.copy(focusX = Double.NaN) }, "focusY" to { it.copy(focusY = 1.5) },
            "zoom" to { it.copy(zoom = Double.POSITIVE_INFINITY) }, "zoom" to { it.copy(zoom = 9.0) }
        ))
            assertTrue(
                problems { it.copy(hero = change(hero)) }.single().let { "arch/square hero" in it && what in it },
                what
            )

        val item = archWith { it }.layouts.getValue(AspectClass.SQUARE).stacks.first().items.first()
        fun withStyle(change: (TextStyleSpec) -> TextStyleSpec) = problems { layout ->
            layout.copy(stacks = layout.stacks.mapIndexed { i, stack -> if (i == 0) stack.copy(items = stack.items.map { if (it === item) it.copy(style = change(it.style)) else it }) else stack })
        }
        assertTrue(withStyle { it.copy(lineHeight = Double.NaN) }.single().contains("lineHeight"))
        assertTrue(withStyle { it.copy(letterSpacing = Double.POSITIVE_INFINITY) }.single().contains("letterSpacing"))
        assertTrue(withStyle { it.copy(weight = 0) }.single().contains("weight"))
        assertTrue(withStyle { it.copy(maxLines = 21) }.single().contains("maxLines"))
        assertTrue(problems { it.copy(badge = it.badge?.copy(rotation = Double.NaN)) }.single().contains("rotation"))
        assertTrue(problems { it.copy(shapes = it.shapes.map { shape -> shape.copy(box = shape.box.copy(aspect = Double.NaN)) }) }.isNotEmpty())
    }
}
