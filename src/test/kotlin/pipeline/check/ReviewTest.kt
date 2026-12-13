package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.trackOverrides
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.PLATE_ROOM_NOTE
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
    document.copy(layers = document.layers.map { if (it.id == "headline") (it as Layer.Text).copy(text = text) else it })

private const val POLISH_LEGAL_SENTENCE = "The legal line is set lower, so that it stands further under the button."

private fun withNotes(document: CreativeDocument, plateNote: String?, polishNote: String?): CreativeDocument {
    val origin = assertNotNull(document.origin)

    return document.copy(origin = origin.copy(plateNote = plateNote, polishNote = polishNote))
}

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
        val another = built.document.copy(layers = built.document.layers.map { if (it.id == "hero") (it as Layer.Image).copy(slot = null, name = "Side photo") else it })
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
                if (it.id == "headline") (it as Layer.Text).copy(x = logo.x, y = logo.y, width = logo.width, height = logo.height, fit = null, fontSize = 80.0) else it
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
    fun `a finished layout is told in one information outcome that joins the plate's sentence and the polish's, and a creative with neither has none`() {
        val built = builtCreative()
        val cases = listOf(
            Triple(PLATE_ROOM_NOTE, null, PLATE_ROOM_NOTE),
            Triple(null, POLISH_LEGAL_SENTENCE, POLISH_LEGAL_SENTENCE),
            Triple(PLATE_ROOM_NOTE, POLISH_LEGAL_SENTENCE, "$PLATE_ROOM_NOTE $POLISH_LEGAL_SENTENCE")
        )

        for ((plate, polish, message) in cases) {
            val found = review(withNotes(built.document, plate, polish), built.renderContext, migasol.kit).of("layout_finished").single()
            assertEquals(Status.INFO, found.status, found.toString())
            assertEquals(message, found.message)
            assertEquals(null, found.layerId)
        }

        assertTrue(review(withNotes(built.document, null, null), built.renderContext, migasol.kit).of("layout_finished").isEmpty())
    }

    @Test
    fun `layout_finished never passes, reports nothing for a creative that kept its first build, and is information when it speaks`() {
        val built = builtCreative()
        val plain = review(withNotes(built.document, null, null), built.renderContext, migasol.kit)
        val told = review(withNotes(built.document, PLATE_ROOM_NOTE, null), built.renderContext, migasol.kit)

        assertTrue(plain.none { it.check == "layout_finished" }, "without a sentence the outcome is absent: $plain")
        assertEquals(plain.size + 1, told.size)
        assertTrue(told.none { it.check == "layout_finished" && it.status == Status.PASS })
    }

    private fun moved(document: CreativeDocument, id: String): CreativeDocument =
        trackOverrides(document, document.copy(layers = document.layers.map { if (it.id == id) it.movedBy(12.0) else it }))

    private fun Layer.movedBy(dx: Double): Layer = when (this) {
        is Layer.Logo -> copy(x = x + dx)
        is Layer.Cta -> copy(x = x + dx)
        is Layer.Shape -> copy(x = x + dx)
        else -> this
    }

    private fun told(document: CreativeDocument, built: BuiltCreative): List<CheckOutcome> =
        review(document, built.renderContext, migasol.kit).of("layout_finished")

    @Test
    fun `the plate's sentence is withheld once a person moved the logo or the plate, or deleted either, and the polish's once the button was moved`() {
        val built = builtCreative()
        val noted = withNotes(built.document, PLATE_ROOM_NOTE, POLISH_LEGAL_SENTENCE)
        val plate = noted.layers.filterIsInstance<Layer.Shape>().first().copy(id = "logo-plate", slot = "logo-plate")
        val plated = noted.copy(layers = noted.layers + plate)

        assertEquals(1, told(plated, built).size, "precondition: an untouched document tells its sentences")
        assertEquals("$PLATE_ROOM_NOTE $POLISH_LEGAL_SENTENCE", told(plated, built).single().message)

        val logoMoved = moved(plated, "logo")
        assertTrue("x" in logoMoved.layers.first { it.id == "logo" }.overrides, "precondition: the save recorded the move")
        assertEquals(POLISH_LEGAL_SENTENCE, told(logoMoved, built).single().message, "a moved logo keeps the polish's sentence and loses the plate's")

        val plateMoved = moved(plated, "logo-plate")
        assertEquals(POLISH_LEGAL_SENTENCE, told(plateMoved, built).single().message)

        val plateDeleted = trackOverrides(plated, plated.copy(layers = plated.layers.filter { it.id != "logo-plate" }))
        assertTrue("logo-plate" in plateDeleted.removedSlots, "precondition: the save recorded the deletion")
        assertEquals(POLISH_LEGAL_SENTENCE, told(plateDeleted, built).single().message)

        val logoDeleted = trackOverrides(plated, plated.copy(layers = plated.layers.filter { it.id != "logo" }))
        assertEquals(POLISH_LEGAL_SENTENCE, told(logoDeleted, built).single().message)

        val buttonMoved = moved(plated, plated.layers.first { it is Layer.Cta }.id)
        assertEquals(PLATE_ROOM_NOTE, told(buttonMoved, built).single().message, "a moved button keeps the plate's sentence and loses the polish's")

        val both = moved(logoMoved, plated.layers.first { it is Layer.Cta }.id)
        assertTrue(told(both, built).isEmpty(), "where both are withheld nothing is told in their place")

        val headlineMoved = trackOverrides(plated, plated.copy(layers = plated.layers.map { if (it.id == "headline") (it as Layer.Text).copy(x = it.x + 5) else it }))
        assertEquals(1, told(headlineMoved, built).size, "control: a layer the sentences do not speak of changes nothing")
    }

    @Test
    fun `a rebuild that carries a person's logo over tells no plate sentence of the fresh build`() {
        val built = builtCreative()
        val fresh = withNotes(built.document, PLATE_ROOM_NOTE, null)
        val saved = moved(built.document, "logo")
        val merged = mergeRebuild(fresh, saved)

        assertEquals(PLATE_ROOM_NOTE, merged.origin?.plateNote, "precondition: the origin of a rebuild is the fresh build's")
        assertEquals(saved.layers.first { it.id == "logo" }.x, merged.layers.first { it.id == "logo" }.x, "precondition: the person's position is carried over")
        assertEquals(1, told(fresh, built).size, "control: the fresh build tells it")
        assertTrue(told(merged, built).isEmpty())
    }

    @Test
    fun `logo_present blocks when copy sits on the logo and is not checked when the logo is turned or see-through`() {
        val built = builtCreative()
        val logo = built.document.layers.single { it.id == "logo" }
        val onLogo = built.document.copy(
            layers = built.document.layers.map {
                if (it.id == "headline") (it as Layer.Text).copy(x = logo.x, y = logo.y, width = logo.width, height = logo.height, fit = null, fontSize = 80.0) else it
            }
        )
        assertEquals(Status.BLOCKING, review(onLogo, built.renderContext, migasol.kit).of("logo_present").single().status)
        val turned = built.document.copy(
            layers = built.document.layers.map { if (it.id == "logo") (it as Layer.Logo).copy(rotation = 10.0) else it }
        )
        assertEquals(Status.NOT_CHECKED, review(turned, built.renderContext, migasol.kit).of("logo_present").single().status)
        val faded = built.document.copy(
            layers = built.document.layers.map { if (it.id == "logo") (it as Layer.Logo).copy(opacity = 0.5) else it }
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
