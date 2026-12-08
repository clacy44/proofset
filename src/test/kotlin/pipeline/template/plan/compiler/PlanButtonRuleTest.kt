package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.LinearFill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.ctaLayer
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.render.textLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.ButtonMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_BUTTON_CONTRAST
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.buttonMeasures
import io.github.clacy44.creative.pipeline.template.plan.rules.PictureRule
import io.github.clacy44.creative.pipeline.template.plan.rules.designsRefusedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.inShape
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val BUTTON_PHRASE = "which for this brand is the same color as"

/**
 * The rule that a button is not the color of what lies under it: the plan rules compare the names of colors, and a
 * brand whose primary and ink are one color (both example brands) makes a primary button on an ink ground a button
 * with no shape.
 */
@Tag("slow")
class PlanButtonRuleTest {
    /**
     * The example plan's square shape on an ink ground with nothing but the words, the logo and a button of [color] at
     * the end of the text column.
     */
    private fun squareOnInk(color: FillRole): Template = compiled(basePlan.withShape(AspectClass.SQUARE) {
        it.copy(
            background = Role.INK,
            panels = emptyList(),
            picture = null,
            badge = null,
            button = it.button.copy(color = color)
        )
    })

    private fun squareButtons(template: Template, tokens: BrandTokens = migasol.tokens): List<String> =
        ruleSentences(template, tokens = tokens).inShape("square").filter { BUTTON_PHRASE in it }

    @Test
    fun `a primary button on an ink ground, for a brand whose primary and ink are one color, is refused with the color it is and what it lies on`() {
        assertEquals(
            listOf(
                "square button (Square social 1080x1080): the button is primary, which for this brand is the same color as the ground under it; " +
                    "give the button another color or move it"
            ),
            squareButtons(squareOnInk(FillRole.PRIMARY))
        )
    }

    @Test
    fun `the same plan with an accent button is not refused, and nor is the primary button of a brand whose ink is another color`() {
        assertEquals(emptyList(), squareButtons(squareOnInk(FillRole.ACCENT)))
        val whiteInk = BrandTokens(
            migasol.tokens.colors + ("ink" to Color.WHITE),
            migasol.tokens.display,
            migasol.tokens.text,
            migasol.tokens.logos,
            migasol.tokens.logoAspects,
            migasol.tokens.revision
        )
        assertEquals(emptyList(), squareButtons(squareOnInk(FillRole.PRIMARY), whiteInk))
    }

    @Test
    fun `a primary button on an ink panel names the panel, not the ground`() {
        val onPanel = compiled(basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                panels = listOf(Panel(PanelShape.RECT, Area(0, 0, 6, 12), Role.INK, 100, false)),
                badge = null,
                button = it.button.copy(color = FillRole.PRIMARY)
            )
        })
        assertEquals(
            listOf(
                "square button (Square social 1080x1080): the button is primary, which for this brand is the same color as panel 1 under it; " +
                    "give the button another color or move it"
            ),
            squareButtons(onPanel)
        )
    }

    // ---- the measure, on documents drawn by hand: the button's box is 400 to 600 across and 500 to 580 down, its
    // center (500, 540) ----

    private val ink = "#49271A"

    private fun button(fill: String? = "brand:primary", stroke: Stroke? = null) =
        ctaLayer(
            "cta",
            "Shop now",
            400.0,
            500.0,
            200.0,
            80.0,
            28.0,
            fill?.let { solid(it) },
            "#FFFFFF",
            40.0,
            stroke = stroke
        ).copy(slot = "cta")

    private fun ground(color: String = ink) = shapeLayer(
        "background",
        ShapeKind.RECT,
        0.0,
        0.0,
        1080.0,
        1080.0,
        fill = solid(color)
    ).copy(slot = "background")

    private fun panel(color: String = ink, x: Double = 300.0, y: Double = 400.0) = shapeLayer(
        "panel-2",
        ShapeKind.RECT,
        x,
        y,
        400.0,
        300.0,
        fill = solid(color)
    )

    private fun measures(vararg layers: Layer, background: String? = null): List<ButtonMeasure> {
        val document = CreativeDocument(
            artboard = Artboard(1080, 1080, background, Insets(0.0, 0.0, 0.0, 0.0)),
            layers = layers.toList()
        )
        return buttonMeasures(document, AspectClass.SQUARE, "test", migasol.tokens)
    }

    @Test
    fun `the button is measured against the topmost layer under its center that hides what is below it, or against the artboard's own color`() {
        val onGround = measures(ground(), button()).single()
        assertEquals(listOf("primary", "the ground", "button"), listOf(onGround.role, onGround.under, onGround.name))
        assertEquals(1.0, onGround.ratio, 1e-9)
        val onPanel = measures(ground("#FFFFFF"), panel(), button()).single()
        assertEquals(listOf("primary", "panel 2"), listOf(onPanel.role, onPanel.under))
        assertEquals(1.0, onPanel.ratio, 1e-9)
        // The topmost panel is the one that counts, a hidden one is not under anything, and a panel the button's center
        // is outside of is not either.
        assertEquals(
            contrastRatio(Color(0x49, 0x27, 0x1A), Color.WHITE),
            measures(ground(), panel("#FFFFFF"), button()).single().ratio,
            1e-9
        )
        assertEquals(1.0, measures(ground(), panel("#FFFFFF").copy(visible = false), button()).single().ratio, 1e-9)
        assertEquals(1.0, measures(ground(), panel("#FFFFFF", x = 600.0), button()).single().ratio, 1e-9)
        val artboardColor = measures(button(), background = ink).single()
        assertEquals(listOf("the ground", 1.0), listOf(artboardColor.under, artboardColor.ratio))
    }

    @Test
    fun `a button on the photograph, on a gradient, on a tint or on words, or with a stroke that shows, is not measured`() {
        val photograph = imageLayer("hero", "hero/test", 0.0, 0.0, 1080.0, 1080.0).copy(slot = "hero")
        assertEquals(emptyList(), measures(ground(), photograph, button()), "on the photograph")
        // A panel under the picture is under the photograph too: what is seen under the button is the photograph.
        assertEquals(emptyList(), measures(ground(), panel(), photograph, button()))
        // The window of an arch picture does not reach the corner of its box, where the ground shows.
        val arch = imageLayer("hero", "hero/test", 400.0, 400.0, 100.0, 300.0).copy(slot = "hero")
        assertEquals(1, measures(ground(), arch, button()).size, "a picture that does not hold the button's center")
        val fade = shapeLayer(
            "panel-2",
            ShapeKind.RECT,
            300.0,
            400.0,
            400.0,
            300.0,
            fill = LinearFill(0.0, listOf(GradientStop(0.0, ink, 1.0), GradientStop(1.0, ink, 0.0)))
        )
        assertEquals(emptyList(), measures(ground(), fade, button()), "under a fade the color is not one color")
        assertEquals(
            emptyList(),
            measures(ground(), panel().copy(opacity = 0.9), button()),
            "under a tint the color is not the panel's"
        )
        assertEquals(
            emptyList(),
            measures(ground(), panel().copy(opacity = 0.4), button()),
            "under a see-through panel the color is a blend of it and the ground"
        )
        assertEquals(
            1,
            measures(ground(), panel().copy(opacity = 0.4, visible = false), button()).size,
            "a hidden panel is not there"
        )
        assertEquals(
            emptyList(),
            measures(ground(), textLayer("headline", "Words", 300.0, 400.0, 400.0, 300.0, 40.0), button()),
            "under words"
        )
        assertEquals(
            emptyList(),
            measures(ground(), button(stroke = Stroke("#FFFFFF", 4.0))),
            "a stroke that shows draws the button's shape"
        )
        assertEquals(
            1,
            measures(ground(), button(stroke = Stroke("#FFFFFF", 0.0))).size,
            "a stroke with no width shows nothing"
        )
        assertEquals(
            emptyList(),
            measures(ground(), button(fill = null)),
            "a button with no fill has no color of its own"
        )
        assertEquals(
            emptyList(),
            measures(ground(), button().copy(opacity = 0.9)),
            "a see-through button is not one color"
        )
        assertNull(measures(button(), background = null).firstOrNull(), "no ground, no color under it")
    }

    @Test
    fun `the limit on the button's contrast lies between two grays, one just under it and one just over, by the words' contrast ratio`() {
        val ground = Color(128, 128, 128)
        val near = Color(110, 110, 110)
        val apart = Color(108, 108, 108)
        assertTrue(contrastRatio(ground, near) < PICTURE_MIN_BUTTON_CONTRAST && contrastRatio(ground, apart) >= PICTURE_MIN_BUTTON_CONTRAST, "${contrastRatio(ground, near)} and ${contrastRatio(ground, apart)}")
        assertEquals(contrastRatio(ground, near), measures(ground("#808080"), button("#6E6E6E")).single().ratio, 1e-9)
        assertEquals(contrastRatio(ground, apart), measures(ground("#808080"), button("#6C6C6C")).single().ratio, 1e-9)
    }

    @Test
    fun `no built-in design is refused for its button, and the designs on file that are, are the ones listed here for the chair's ruling`() {
        val refused = designsRefusedFor(PictureRule.BUTTON)
        println("MEASURED designs refused for a button: $refused")
        assertEquals(emptyList(), refused)
    }
}
