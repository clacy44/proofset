package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val everyCheck = listOf(
    "legal_prohibited_word",
    "required_content",
    "missing_image",
    "placeholder_image",
    "missing_glyphs",
    "text_overflow",
    "copy_spacing",
    "safe_area",
    "logo_present",
    "text_contrast",
    "logo_min_size",
    "logo_readable",
    "brand_color_used",
    "font_fallback",
    "image_resolution",
    "layout_dropped",
    "text_squeezed"
)

private fun withHeadline(document: CreativeDocument, text: String) =
    document.copy(layers = document.layers.map { if (it.id == "headline") (it as TextLayer).copy(text = text) else it })

class ReviewTest {
    @Test
    fun `a built creative without a badge reports every check and none worse than info`() {
        listOf(migasol, larkwell).forEach { brand ->
            listOf("en", "es-MX").forEach { locale ->
                val built = builtCreative(brand, "social-square", locale, withBadge = false)
                val outcomes = review(built.document, built.renderContext, brand.kit)
                assertEquals(everyCheck.toSet(), outcomes.map { it.check }.toSet(), outcomes.toString())
                assertTrue(
                    worst(outcomes) <= Status.INFO,
                    "${brand.id} $locale: " + outcomes.filter { it.status > Status.INFO }
                )
            }
        }
    }

    @Test
    fun `a passing check says so once, with no layer`() {
        val built = builtCreative()
        val outcomes = review(built.document, built.renderContext, migasol.kit)
        listOf("legal_prohibited_word", "text_contrast", "safe_area", "brand_color_used", "logo_present").forEach { check ->
            val found = outcomes.of(check).single()
            assertEquals(Status.PASS, found.status, found.toString())
        }
    }

    @Test
    fun `a prohibited word in any copy layer blocks, naming the layer and the word, in the locale's own list`() {
        val en = builtCreative(locale = "en")
        val blockedEn = review(withHeadline(en.document, "Get it free today"), en.renderContext, migasol.kit)
            .of("legal_prohibited_word")
            .single()
        assertEquals(Status.BLOCKING, blockedEn.status)
        assertEquals("headline", blockedEn.layerId)
        assertEquals("free", blockedEn.measured)
        val es = builtCreative(locale = "es-MX")
        assertEquals(
            Status.BLOCKING,
            review(withHeadline(es.document, "Llévalo gratis"), es.renderContext, migasol.kit)
                .of("legal_prohibited_word")
                .single()
                .status
        )
        // "gratis" is only prohibited in es-MX, so the English document does not trip on it.
        assertEquals(
            Status.PASS,
            review(withHeadline(en.document, "Gratis is Spanish"), en.renderContext, migasol.kit)
                .of("legal_prohibited_word")
                .single()
                .status
        )
    }

    @Test
    fun `a placeholder picture blocks and a generated one is not checked`() {
        val built = builtCreative()
        val ref = "hero/hot-cake-mix"
        val placeholder = review(built.document, built.renderContext, migasol.kit, CreativeFacts(placeholderAssets = setOf(ref)))
            .of("placeholder_image")
            .single()
        assertEquals(Status.BLOCKING, placeholder.status)
        assertEquals("hero", placeholder.layerId)
        val generated = review(
            built.document,
            built.renderContext,
            migasol.kit,
            CreativeFacts(generatedAssets = setOf(ref), generatedFromReference = setOf(ref))
        )
        assertEquals(Status.NOT_CHECKED, generated.of("product_fidelity").single().status)
        assertEquals(Status.NOT_CHECKED, generated.of("generated_lettering").single().status)
        val notFromReference = review(built.document, built.renderContext, migasol.kit, CreativeFacts(generatedAssets = setOf(ref)))
        assertTrue(notFromReference.of("product_fidelity").isEmpty())
        assertEquals(1, notFromReference.of("generated_lettering").size)
    }

    @Test
    fun `a placeholder picture is called a stand-in in a marketer's words, and a creative with none says there are no stand-in pictures`() {
        val built = builtCreative()
        val standIn = review(
            built.document,
            built.renderContext,
            migasol.kit,
            CreativeFacts(placeholderAssets = setOf("hero/hot-cake-mix"))
        ).of("placeholder_image").single()
        assertEquals("The hero is a stand-in: replace it before approving.", standIn.message)
        val another = built.document.copy(layers = built.document.layers.map { if (it.id == "hero") (it as ImageLayer).copy(slot = null, name = "Side photo") else it })
        val named = review(another, built.renderContext, migasol.kit, CreativeFacts(placeholderAssets = setOf("hero/hot-cake-mix"))).of("placeholder_image").single()
        assertEquals("\"Side photo\" is a stand-in: replace it before approving.", named.message)
        val real = review(built.document, built.renderContext, migasol.kit).of("placeholder_image").single()
        assertEquals(Status.PASS, real.status)
        assertEquals("No stand-in pictures.", real.message)
    }

    @Test
    fun `a passed logo and accent color check say what is true in plain words and keep the measured number and the limit`() {
        val built = builtCreative()
        val outcomes = review(built.document, built.renderContext, migasol.kit)
        val logo = outcomes.of("logo_present").single()
        assertEquals(Status.PASS, logo.status)
        assertEquals("The logo matches the brand kit.", logo.message)
        assertEquals("12.0", logo.limit)
        assertNotNull(logo.measured)
        val accent = outcomes.of("brand_color_used").single()
        assertEquals(Status.PASS, accent.status)
        assertEquals("The brand's accent color is used.", accent.message)
        assertEquals("0.02", accent.limit)
        assertNotNull(accent.measured)
    }

    @Test
    fun `a failed logo check still gives the measured sentence, its advice, the measured number and the limit`() {
        val built = builtCreative()
        val logo = built.document.layers.single { it.id == "logo" }
        val onLogo = built.document.copy(
            layers = built.document.layers.map {
                if (it.id == "headline") (it as TextLayer).copy(x = logo.x, y = logo.y, width = logo.width, height = logo.height, fit = null, fontSize = 80.0) else it
            }
        )
        val failed = review(onLogo, built.renderContext, migasol.kit).of("logo_present").single()
        assertEquals(Status.BLOCKING, failed.status)
        assertTrue(Regex("""Logo differs by \d+\.\d per color channel \(allows 12\.0\): something covers or alters the logo: move the copy away from it or restore it\.""").matches(failed.message), failed.message)
        assertEquals("12.0", failed.limit)
        assertNotNull(failed.measured)
    }

    @Test
    fun `machine_translated reports nothing unless a layer is marked, so it never passes for a check that cannot fire`() {
        val built = builtCreative(locale = "es-MX")
        assertTrue(review(built.document, built.renderContext, migasol.kit).of("machine_translated").isEmpty())
    }

    @Test
    fun `machine-translated text is information`() {
        val built = builtCreative(locale = "es-MX")
        val outcome = review(built.document, built.renderContext, migasol.kit, CreativeFacts(machineTranslated = setOf("headline")))
            .of("machine_translated")
            .single()
        assertEquals(Status.INFO, outcome.status)
        assertEquals("headline", outcome.layerId)
    }

    @Test
    fun `logo_present blocks when copy sits on the logo and is not checked when the logo is turned or see-through`() {
        val built = builtCreative()
        val logo = built.document.layers.single { it.id == "logo" }
        val onLogo = built.document.copy(
            layers = built.document.layers.map {
                if (it.id == "headline") (it as TextLayer).copy(x = logo.x, y = logo.y, width = logo.width, height = logo.height, fit = null, fontSize = 80.0) else it
            }
        )
        assertEquals(Status.BLOCKING, review(onLogo, built.renderContext, migasol.kit).of("logo_present").single().status)
        val turned = built.document.copy(
            layers = built.document.layers.map { if (it.id == "logo") (it as LogoLayer).copy(rotation = 10.0) else it }
        )
        assertEquals(Status.NOT_CHECKED, review(turned, built.renderContext, migasol.kit).of("logo_present").single().status)
        val faded = built.document.copy(
            layers = built.document.layers.map { if (it.id == "logo") (it as LogoLayer).copy(opacity = 0.5) else it }
        )
        assertEquals(Status.NOT_CHECKED, review(faded, built.renderContext, migasol.kit).of("logo_present").single().status)
    }

    @Test
    fun `worst is the greatest status and pass for none`() {
        assertEquals(Status.PASS, worst(emptyList()))
        assertEquals(
            Status.BLOCKING,
            worst(
                listOf(
                    CheckOutcome("a", Status.INFO, "x"),
                    CheckOutcome("b", Status.BLOCKING, "y"),
                    CheckOutcome("c", Status.WARNING, "z")
                )
            )
        )
    }
}
