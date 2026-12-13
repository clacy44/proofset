package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.layout.underPart
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Paint is one color wherever it lies: a part of a swath or of a fan of dots set in a tint (a color at an opacity under 100 percent) that lies wholly or partly on the photograph is drawn
 * opaque, in the color its tint shows on the ground (the tint composited over the background); a part wholly on the ground is drawn as it is without the rule, byte for byte, and
 * the place of every part is the same with it and without it.
 */
class PaintOneColorTest {
    private val part = Regex("rider-\\d+-(swath|dots)-\\d+")
    private val tokens = migasol.tokens
    private val formats: List<Format> = builtInFormats()
    private val ruleOff = BuildOptions().withoutOneColorPaint()

    private fun seam(kind: SeamKind) = seamOf(
        kind,
        lean = 24.0,
        depth = 0.12,
        bulge = SeamBulgeKind.OUT,
        riders = listOf(
            riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = 1.0).copy(at = 0.0, opacity = 0.25),
            riderOf(2, RiderShape.SWATH, RiderPlace.ACROSS).copy(opacity = 0.25),
            riderOf(3, RiderShape.DOTS, RiderPlace.CORNER, length = 0.6).copy(at = 0.5, opacity = 0.25)
        )
    )

    private fun built(template: Template, content: CreativeContent, format: Format, options: BuildOptions): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocumentWith(template, format, content, tokens, exampleFonts, options), format.id).document

    private fun parts(document: CreativeDocument): List<Pair<Int, Layer.Shape>> =
        document.layers.withIndex().filter { (_, layer) -> layer is Layer.Shape && part.matches(layer.slot.orEmpty()) }.map { (i, layer) -> i to layer as Layer.Shape }

    private fun backgroundOf(document: CreativeDocument) = resolveColor(((document.layers.first { it.slot == "background" } as Layer.Shape).fill as Fill.Solid).color, tokens)

    /** Whether a photograph whose pixels are not known shows through under the part, read as the proof reads it. */
    private fun onPhotograph(document: CreativeDocument, index: Int, layer: Layer.Shape): Boolean = groundColorsOf(document).underPart(index, layer).photograph

    private fun groundColorsOf(document: CreativeDocument): GroundColors {
        val insets = Insets(top = 0.0, right = 0.0, bottom = 0.0, left = 0.0)
        val artboard = Artboard(width = document.artboard.width, height = document.artboard.height, background = null, safeArea = insets)

        return GroundColors(CreativeDocument(artboard = artboard, layers = document.layers, origin = null), tokens)
    }

    private class Tally(var onPhoto: Int = 0, var seeThrough: Int = 0, var onGround: Int = 0, var drawn: Int = 0)

    /**
     * Reads [document], built with the rule, against [plain], the same build without it: the parts are the same layers in the same places; a part that lies on the photograph is
     * opaque in the color its tint shows on the ground, and any other part is the layer the build without the rule drew.
     */
    private fun read(where: String, document: CreativeDocument, plain: CreativeDocument, tally: Tally) {
        val ruled = parts(document)
        val unruled = parts(plain)
        assertEquals(unruled.map { it.second.slot }, ruled.map { it.second.slot }, "$where: the rule leaves the same parts")
        val ground = backgroundOf(document)

        for ((i, pair) in ruled.withIndex()) {
            val (index, now) = pair
            val before = unruled[i].second
            val paint = resolveColor((before.fill as Fill.Solid).color, tokens)
            val shown = before.opacity * paint.alpha / 255.0
            val tinted = shown < 0.999
            tally.drawn++

            if (onPhotograph(document, index, now))
                assertEquals(1.0, now.opacity, "$where: ${now.slot} that lies on a photograph of unknown colors is not see-through")

            if (tinted && onPhotograph(plain, unruled[i].first, before)) {
                tally.seeThrough++
                tally.onPhoto++
                assertEquals(1.0, now.opacity, "$where: ${now.slot} on the photograph is drawn opaque")
                assertEquals(mix(paint, shown, ground), resolveColor((now.fill as Fill.Solid).color, tokens), "$where: ${now.slot} is the tint composited over the ground")
                assertEquals(before.copy(fill = now.fill, opacity = 1.0), now, "$where: ${now.slot} changes in its color and its opacity alone")
            } else if (tinted && now != before) {
                // A part on a tinted photograph or under a shape that hides it: the rule may have found it on the picture's window; it is then opaque in the same color.
                tally.onPhoto++
                assertEquals(1.0, now.opacity, "$where: ${now.slot} is opaque or as it was")
                assertEquals(mix(paint, shown, ground), resolveColor((now.fill as Fill.Solid).color, tokens), "$where: ${now.slot} is the tint composited over the ground")
            } else {
                tally.onGround++
                assertEquals(before, now, "$where: ${now.slot} wholly on the ground is as it was")
            }
        }
    }

    @Test
    fun `a part of paint set in a tint that lies on the photograph is opaque in the color its tint shows on the ground, and every other part is as it was`() {
        val tally = Tally()
        val cutout = cellContent(PictureSet.CUTOUT)

        for (kind in listOf(SeamKind.DIAGONAL, SeamKind.ARC))
            for (set in listOf(PictureSet.PHOTO, PictureSet.CUTOUT))
                for (format in formats) {
                    val content = if (set == PictureSet.CUTOUT) cutout else cellContent(set)
                    val template = seamTemplate(seam(kind), circleButton = false).copy(directed = true)
                    val where = "$kind $set ${format.id}"

                    read(where, built(template, content, format, BuildOptions()), built(template, content, format, ruleOff), tally)
                }

        println("paint one color: drawn=${tally.drawn} onPhotograph=${tally.onPhoto} seeThroughWithoutTheRule=${tally.seeThrough} onGround=${tally.onGround}")
        assertTrue(tally.seeThrough >= 1, "positive control: without the rule ${tally.seeThrough} parts lie see-through on the photograph")
        assertTrue(tally.onGround >= 1, "positive control: ${tally.onGround} parts lie wholly on the ground")
    }

    @Test
    fun `the reference directions at every size carry no see-through paint on the photograph and keep every other part as it was`() {
        val brand = exampleBrands.first()
        val content = brand.content(brand.products.first(), "en")
        val colors = roleColorsOf(brand.tokens)
        val tally = Tally()

        for (reference in referenceDirections) {
            val type = when (reference.file) {
                "ref-4-curve" -> PlanType.ORBIT
                "ref-2-navy" -> PlanType.FULLBLEED
                else -> PlanType.DIAGONAL
            }

            val expanded = expandDirection(reference.answer.direction, DirectionCampaign(reference.answer.name, reference.answer.idea, type, null, colors)).plan
            val plan = mendPlan(expanded).plan
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "paint-${reference.file}"), reference.file).value

            for (format in formats) {
                val where = "${reference.file} ${format.id}"
                val ruled = built(template, content, format, BuildOptions())
                val plain = built(template, content, format, ruleOff)

                read(where, ruled, plain, tally)
            }
        }

        println("paint one color, references: drawn=${tally.drawn} onPhotograph=${tally.onPhoto} seeThroughWithoutTheRule=${tally.seeThrough} onGround=${tally.onGround}")
    }
}
