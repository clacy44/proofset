package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_BUTTON_CONTRAST
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.buttonMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.buttonFinding
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A button never takes the color of the ground it stands on, in the one case the plan rules cannot see: a brand whose accent is the very color of its surface, so that the button written in
 * the accent on the surface ground has no shape. The laws read the brand's colors, and a class whose button has under the contrast the picture rules ask of one takes the other color a button may be filled
 * with, if that reaches it, and says so; the picture rules find nothing in the banners of the design that is expanded so, and refuse the banners of the same design expanded with no colors known.
 */
class ButtonContrastTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()

    private val direction = ArtDirection(
        photo = PhotoDirection(tone = PictureTone.MONO),
        type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
        style = Style.EDITORIAL,
        density = Density.RICH
    )

    /** The example brand with its accent set to the color of its surface: the accent button on the surface ground is one flat color. */
    private val sameTokens: BrandTokens = brand.tokens.let { tokens ->
        BrandTokens(
            colors = tokens.colors + ("accent" to tokens.colors.getValue("surface")),
            display = tokens.display,
            text = tokens.text,
            logos = tokens.logos,
            logoAspects = tokens.logoAspects,
            revision = tokens.revision,
            logoInks = tokens.logoInks
        )
    }

    private fun expanded(tokens: BrandTokens, known: Boolean) =
        expandDirection(direction, DirectionCampaign("Button", "A button on its ground.", PlanType.DIAGONAL, PictureKind.SCENE, if (known) roleColorsOf(tokens) else emptyMap(), true))

    private fun templateOf(plan: LayoutPlan): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "button-contrast")).value

    private fun findings(plan: LayoutPlan, format: String): Int {
        val size = formats.first { it.id == format }
        val document = assertIs<BuildResult.Built>(buildDocument(templateOf(plan), size, brand.content(brand.products.first(), "en"), sameTokens, exampleFonts)).document

        return buttonMeasures(document, AspectClass.STRIP, format, sameTokens).count { buttonFinding(it) != null }
    }

    @Test
    fun `a button in the color of the ground it stands on is given the other color in every class, with a sentence each, and the plan reads clean`() {
        val colors = roleColorsOf(sameTokens)
        val expansion = expanded(sameTokens, known = true)
        val plan = expansion.plan

        assertEquals(colors.getValue(Role.ACCENT), colors.getValue(Role.SURFACE), "positive control: the brand's accent is its surface")

        for (shape in AspectClass.entries) {
            val layout = assertNotNull(plan.layouts[shape], shape.name)

            assertEquals(FillRole.PRIMARY, layout.button.color, "${shape.name}: the button leaves the accent")
        }

        val sentences = expansion.notes.map { it.sentence }.filter { "gives the button the primary" in it }

        assertEquals(AspectClass.entries.size, sentences.size, sentences.toString())
        assertTrue(sentences.all { "in the accent it is 1.00 to 1 against the surface ground, under the ${"%.2f".format(Locale.ROOT, PICTURE_MIN_BUTTON_CONTRAST)} to 1 a button needs." in it }, sentences.first())
    }

    @Test
    fun `the picture rules refuse the banners of the same design expanded with no colors known, and find nothing in those of the one that reads them`() {
        val kept = expanded(sameTokens, known = false).plan
        val read = expanded(sameTokens, known = true).plan

        assertEquals(FillRole.ACCENT, assertNotNull(kept.layouts.strip).button.color, "control: with no colors the button stays as it was written")

        for (format in listOf("leaderboard", "billboard")) {
            assertTrue(findings(kept, format) > 0, "positive control: the picture rules refuse the $format with the accent button")
            assertEquals(0, findings(read, format), "the $format with the button taken off the ground")
        }
    }

    @Test
    fun `a button that has its contrast, or whose other color has none either, or a brand with no colors known, is left as it was written, with no sentence`() {
        val plain = expanded(brand.tokens, known = true)

        assertTrue(plain.notes.none { "gives the button" in it.sentence }, "an accent that differs from the surface needs no change")
        assertEquals(FillRole.ACCENT, plain.plan.layouts.square.button.color)

        val surface = roleColorsOf(sameTokens).getValue(Role.SURFACE)
        val flat = roleColorsOf(sameTokens).mapValues { surface }
        val none = expandDirection(direction, DirectionCampaign("Button", "A button on its ground.", PlanType.DIAGONAL, PictureKind.SCENE, flat, true))

        assertTrue(none.notes.none { "gives the button" in it.sentence }, "no color of the brand reaches the floor: the button is left, the proof says so")
    }

    @Test
    fun `the role the button takes is carried in the direction the plan keeps, so a class laid again from it, and the plan the words' fit saves, keep that role`() {
        val plan = expanded(sameTokens, known = true).plan
        val carried = checkNotNull(plan.direction)

        assertEquals(FillRole.ACCENT, direction.button.color, "positive control: the direction was written with the accent button")
        assertEquals(FillRole.PRIMARY, carried.button.color, "the direction the plan carries has the button taken off the ground")
        assertEquals(FillRole.ACCENT, checkNotNull(expanded(sameTokens, known = false).plan.direction).button.color, "control: with no colors known the written role stays")

        val resolved = resolveSystem(carried, mutableListOf())
        val written = resolveSystem(direction, mutableListOf())
        var laidAgain = 0

        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)) {
            val band = lawCells(shape, resolved)?.band ?: continue

            for (cells in band) {
                assertEquals(FillRole.PRIMARY, lawLayoutAt(shape, resolved, cells).button.color, "${shape.name} laid again at $cells cells keeps the role")
                assertEquals(FillRole.ACCENT, lawLayoutAt(shape, written, cells).button.color, "control: laid again from the direction as it was written the accent comes back")
                laidAgain++
            }
        }

        assertTrue(laidAgain > 0, "positive control: some class was laid again")
        assertEquals(FillRole.PRIMARY, fullWindowLayout(AspectClass.SQUARE, resolved, mutableListOf(), null).button.color, "a full photograph set in a window keeps the role")

        val content = brand.content(brand.products.first(), "en")
        val scene = listOf(LabeledFacts("product 1", "hero/test", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.42, 0.38, 0.16, 0.24), null)))
        val meter = lawWordsMeter(formats, mapOf("en" to content), sameTokens, exampleFonts, scene)
        val saved = fitLawWords(AcceptedPlan(plan, templateOf(plan)), meter).accepted.plan

        for (shape in AspectClass.entries)
            assertEquals(FillRole.PRIMARY, assertNotNull(saved.layouts[shape], shape.name).button.color, "${shape.name}: the plan the words' fit saves has the role the sentence names")
    }

    @Test
    fun `a button written in the ground's own role is drawn in the other by name, and the direction keeps what was written`() {
        val plan = expandDirection(direction.copy(ground = Role.ACCENT), DirectionCampaign("Button", "A button on its ground.", PlanType.DIAGONAL, PictureKind.SCENE, roleColorsOf(brand.tokens), true)).plan

        assertEquals(FillRole.ACCENT, checkNotNull(plan.direction).button.color, "the direction keeps the role that was written: the layouts draw the other by name")
        assertEquals(FillRole.PRIMARY, checkNotNull(plan.layouts.square).button.color)
    }
}
