package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.trackOverrides
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.REFERENCE_DISPLAY_WEIGHT
import io.github.clacy44.creative.pipeline.render.color.REFERENCE_TEXT_WEIGHT
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.template.DerivedFont
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Pairing
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.typographyPairings
import io.github.clacy44.creative.pipeline.template.under
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The brand's weight for each face becomes the weight the layout writes, so the document says what is drawn. */
@Tag("slow")
class BrandWeightLayoutTest {
    private val templates = builtInTemplates()
    private val formats = builtInFormats()

    private fun build(
        template: Template,
        format: Format,
        brand: ExampleBrand,
        pairing: Pairing?,
        locale: String = "en",
        product: Int = 0
    ): CreativeDocument {
        val tokens = if (pairing == null) brand.tokens else brand.under(pairing)
        val result = buildDocument(template, format, brand.content(brand.products[product], locale), tokens, exampleFonts)
        return (result as? BuildResult.Built)?.document ?: error("${template.id} ${format.id} did not build: ${(result as BuildResult.Failed).failure}")
    }

    /**
     * The font the template names for a layer of [slot] in [format]: what the layout writes when the brand's weights
     * are the reference ones.
     */
    private fun templateFont(template: Template, format: Format, slot: String): FontRef? {
        val layout = template.layouts.getValue(aspectClassOf(format.width, format.height))
        layout.stacks.flatMap { it.items }.firstOrNull { it.slot == slot }?.let { return FontRef(it.style.font, it.style.weight) }
        return layout.badge?.takeIf { slot == "badge" }?.let { FontRef(it.font, it.weight) }
    }

    /** What the rule says for [font] under [pairing], worked out on its own from the registry's weights. */
    private fun expectedFont(font: FontRef, pairing: Pairing): FontRef {
        val (named, reference) = when (font.family) {
            "brand:display" -> pairing.display to REFERENCE_DISPLAY_WEIGHT
            "brand:text" -> pairing.text to REFERENCE_TEXT_WEIGHT
            else -> return font
        }

        val asked = (font.weight + named.weight - reference).coerceIn(100, 900)
        val has = exampleFonts.families().first { it.family == named.family }.weights
        val nearest = has.sortedByDescending { it }.minByOrNull { abs(it - asked) }!!
        return FontRef(font.family, nearest)
    }

    private fun fontOf(layer: Layer): FontRef? = when (layer) {
        is Layer.Text -> layer.font
        is Layer.Cta -> layer.font
        is Layer.Badge -> layer.font
        else -> null
    }

    /** The face the renderer draws for [font] in [fonts]. */
    private fun drawn(font: FontRef, tokens: BrandTokens, fonts: FontRegistry) = fonts
        .resolve(font, tokens)
        .font.fontName

    @Test
    fun `the example brands are written with the weight that is drawn, and nothing but that weight differs from the template`() {
        var checked = 0

        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales)
                        for (index in brand.products.indices) {
                            val doc = build(template, format, brand, null, locale, index)

                            for (layer in doc.layers) {
                                val font = fontOf(layer) ?: continue
                                val asked = templateFont(template, format, layer.slot!!)!!
                                val where = "${template.id} ${format.id} ${brand.id} $locale ${layer.id}"
                                assertEquals(asked.family, font.family, where)
                                assertEquals(asked.italic, font.italic, where)
                                // The same face is drawn as before this was written down, and the weight named is one the family has.
                                assertEquals(drawn(asked, brand.tokens, exampleFonts), drawn(font, brand.tokens, exampleFonts), where)
                                assertTrue(font.weight in exampleFonts.families().first { it.family == brand.tokens.let { t -> if (font.family == "brand:display") t.display.family else t.text.family } }.weights, where)
                                checked++
                            }
                        }

        assertTrue(checked > 2_000, "checked $checked layers")
    }

    @Test
    fun `a brand without typography is written in its one weight everywhere, and the same face is drawn`() {
        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands) {
                    val derived = DerivedFont(brand)
                    val doc = (buildDocument(template, format, brand.content(brand.products[0], "en"), derived.tokens, derived.fonts) as BuildResult.Built).document

                    for (layer in doc.layers) {
                        val font = fontOf(layer) ?: continue
                        val asked = templateFont(template, format, layer.slot!!)!!
                        val where = "${template.id} ${format.id} ${brand.id} ${layer.id}"
                        assertEquals(asked.family, font.family, where)
                        assertEquals(600, font.weight, where)
                        assertEquals(drawn(asked, derived.tokens, derived.fonts), drawn(font, derived.tokens, derived.fonts), where)
                    }
                }
    }

    @Test
    fun `no document names a weight its brand family lacks, for every bundled family as the brand family`() {
        var checked = 0

        for (family in exampleFonts.families().filter { it.source == "bundled" }) {
            // The reference pairing, every weight of the family for both faces, and a weight the family does not have.
            val pairings = listOf(Pairing("${family.family} reference", FontRef(family.family, REFERENCE_DISPLAY_WEIGHT), FontRef(family.family, REFERENCE_TEXT_WEIGHT))) +
                (family.weights + listOf(100, 300, 900)).distinct().map { w -> Pairing("${family.family} $w", FontRef(family.family, w), FontRef(family.family, w)) }

            for (pairing in pairings)
                for (template in templates)
                    for (format in formats) {
                        val doc = build(template, format, migasol, pairing)

                        for (layer in doc.layers) {
                            val font = fontOf(layer) ?: continue
                            assertTrue(font.weight in family.weights, "[${pairing.name}] ${template.id} ${format.id} ${layer.id} names ${font.weight}; ${family.family} has ${family.weights}")
                            checked++
                        }
                    }
        }

        assertTrue(checked > 5_000, "checked $checked layers")
    }

    @Test
    fun `under every typography pairing each layer is written with the template's weight moved by the brand's, snapped to its family`() {
        for (pairing in typographyPairings)
            for (template in templates)
                for (format in formats)
                    for (brand in exampleBrands) {
                        val doc = build(template, format, brand, pairing)

                        for (layer in doc.layers) {
                            val font = fontOf(layer) ?: continue
                            val expected = expectedFont(templateFont(template, format, layer.slot!!)!!, pairing)
                            assertEquals(expected, font, "[${pairing.name}] ${template.id} ${format.id} ${brand.id} ${layer.id}")
                        }
                    }
    }

    @Test
    fun `a display weight of 900 gives a 900 headline, and a text weight of 400 gives lighter copy with the hierarchy kept`() {
        val arch = templates.first { it.id == "arch" }
        val format = formats.first { it.id == "social-square" }
        val doc = build(
            arch,
            format,
            migasol,
            Pairing("Inter 900 / Inter 400", FontRef("Inter", 900), FontRef("Inter", 400))
        )
        val font = { id: String -> fontOf(doc.layers.first { it.id == id })!! }
        assertEquals(FontRef("brand:display", 900), font("headline"))
        // what the template names, before the brand moves it
        val was = { id: String -> templateFont(arch, format, id)!!.weight }

        for (id in listOf("eyebrow", "subheadline", "cta", "legal")) {
            // each one step lighter than the template drew it, down to the lightest weight Inter has
            assertEquals(maxOf(was(id) - 100, 400), font(id).weight, id)
        }

        assertTrue(was("eyebrow") > 400 && font("eyebrow").weight == was("eyebrow") - 100)
        assertEquals("brand:text", font("cta").family)
    }

    @Test
    fun `changing only the brand's display weight changes the headline's weight in the document and the width it is measured at`() {
        val brand = migasol
        val arch = templates.first { it.id == "arch" }
        val format = formats.first { it.id == "billboard" }
        val outfit = { weight: Int -> Pairing("Outfit $weight", FontRef("Outfit", weight), brand.tokens.text) }
        val heavy = build(arch, format, brand, outfit(800))
        val lighter = build(arch, format, brand, outfit(700))
        val h800 = heavy.layers.first { it.id == "headline" } as Layer.Text
        val h700 = lighter.layers.first { it.id == "headline" } as Layer.Text
        assertEquals(800, h800.font.weight)
        assertEquals(700, h700.font.weight)

        // The other layers did not move: the text face was left alone.
        for (layer in heavy.layers.filter { it.id != "headline" })
            assertEquals(fontOf(layer), fontOf(lighter.layers.first { it.id == layer.id }), layer.id)

        // The same words at the same size in the two weights measure differently, and the engine fitted the one it
        // wrote.
        val widest = { document: CreativeDocument, layer: Layer.Text ->
            val ctx = RenderContext(
                if (document === heavy) brand.under(outfit(800)) else brand.under(outfit(700)),
                exampleFonts,
                brand.images,
                Locale.ENGLISH
            )
            measureLayer(layer, ctx).text!!.lineWidths.max()
        }
        assertNotEquals(widest(heavy, h800), widest(lighter, h700))
        val at = { font: FontRef -> measureText(h800.text, font, 40.0, 100_000.0,
            RenderContext(brand.under(outfit(800)), exampleFonts, brand.images, Locale.ENGLISH))!!.width }
        assertTrue(at(FontRef("Outfit", 800)) > at(FontRef("Outfit", 700)))
    }

    @Test
    fun `copy is fitted with the weight that is written, so the heavier weights of every family never overflow their boxes`() {
        var checked = 0

        for (pairing in typographyPairings.filter { it.display.weight >= 700 || it.text.weight >= 700 })
            for (template in templates)
                for (format in formats) {
                    val brand = migasol
                    val doc = build(template, format, brand, pairing, "es-MX")
                    val ctx = RenderContext(brand.under(pairing), exampleFonts, brand.images, Locale.forLanguageTag("es-MX"))

                    for (layer in doc.layers) if (layer is Layer.Text || layer is Layer.Cta) {
                        val m = measureLayer(layer, ctx).text!!
                        assertTrue(!m.overflow, "[${pairing.name}] ${template.id} ${format.id} ${layer.id} overflows")
                        assertEquals(false, m.fontFallback, "[${pairing.name}] ${layer.id}")
                        checked++
                    }
                }

        assertTrue(checked > 1000)
    }

    @Test
    fun `a layer whose family is a concrete family is not shifted`() {
        val arch = templates.first { it.id == "arch" }
        val concrete = arch.copy(layouts = arch.layouts.mapValues { (_, layout) ->
            layout.copy(stacks = layout.stacks.map { stack ->
                stack.copy(items = stack.items.map { item -> if (item.slot == "headline") item.copy(style = item.style.copy(font = "Oswald", weight = 700)) else item })
            })
        })
        val format = formats.first { it.id == "social-square" }
        val doc = build(
            concrete,
            format,
            migasol,
            Pairing("Inter 900 / Inter 400", FontRef("Inter", 900), FontRef("Inter", 400))
        )
        assertEquals(FontRef("Oswald", 700), fontOf(doc.layers.first { it.id == "headline" }))
        assertEquals("brand:text", fontOf(doc.layers.first { it.id == "subheadline" })!!.family)
    }

    @Test
    fun `a font the user set by hand survives a rebuild after the brand's weight changes, and an untouched layer follows the brand`() {
        val arch = templates.first { it.id == "arch" }
        val format = formats.first { it.id == "social-square" }
        val before = build(arch, format, migasol, null)
        val byHand = FontRef("Oswald", 700)
        val edited = before.copy(layers = before.layers.map { if (it.id == "headline") (it as Layer.Text).copy(font = byHand) else it })
        val saved = trackOverrides(before, edited)
        assertTrue("font" in saved.layers.first { it.id == "headline" }.overrides)

        val newBrand = Pairing("Outfit 700 / Inter 700", FontRef("Outfit", 700), FontRef("Inter", 700))
        val fresh = build(arch, format, migasol, newBrand)
        val merged = mergeRebuild(fresh, saved)
        val font = { document: CreativeDocument, id: String -> fontOf(document.layers.first { it.id == id }) }
        assertEquals(byHand, font(merged, "headline"))
        assertNotEquals(font(before, "headline"), font(fresh, "headline"))

        for (id in listOf("eyebrow", "subheadline", "cta", "legal")) {
            assertEquals(font(fresh, id), font(merged, id), id)
            assertNotEquals(font(before, id), font(merged, id), id)
        }
    }
}
