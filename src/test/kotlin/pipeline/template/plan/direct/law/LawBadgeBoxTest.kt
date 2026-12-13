package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.draw.planBadge
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.BadgeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The least share of the artboard's shorter side the portrait's label is drawn at: 48.6 px of 1080 is 4.5 percent, as measured. */
private const val MIN_LABEL_SHARE = 0.04

/** The share of the widescreen's label, relative to its box's height, that the portrait's keeps: 0.43 against 0.60 is 0.72, as measured. */
private const val LABEL_AGAINST_WIDE = 0.7

/**
 * The badge's box in the portrait: three cells by one, a ribbon of 270 by 112 pixels, not the upright 180 by 225 that two by two
 * made, in which the label came out a few pixels high. The label is no smaller, relative to its box, than the widescreen's label of the
 * same design, and a directed build leaves a badge out whose words would be set under the least size the layout reads them at.
 */
class LawBadgeBoxTest {
    private val brand = exampleBrands.first()
    private val content = brand.content(brand.products.first(), "en")
    private val formats = builtInFormats()
    private val context = RenderContext(brand.tokens, exampleFonts, brand.images, Locale.forLanguageTag("en"))

    private val plan = expandDirection(
        ArtDirection(badge = BadgeDirection(BadgeStyle.RIBBON, FillRole.ACCENT)),
        DirectionCampaign("Ribbon", "A ribbon.", PlanType.DIAGONAL, PictureKind.SCENE)
    ).plan

    private fun badgeOf(format: Format): Layer.Badge? {
        val template = (compilePlan(plan, "badge-box") as PlanResult.Ok).value
        val document = (buildDocument(template, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document

        return document.layers.filterIsInstance<Layer.Badge>().firstOrNull()
    }

    private fun drawn(badge: Layer.Badge): Double = assertNotNull(planBadge(badge, context).metrics.text).fontSize

    @Test
    fun `the portrait's badge is a box of three cells by one and the label is set as large, relative to its box, as the widescreen's`() {
        assertEquals(Area(9, 0, 3, 1), plan.layouts.portrait.badge?.area)

        val portrait = assertNotNull(badgeOf(formats.first { it.id == "social-portrait" }), "the portrait draws its badge")
        val wide = assertNotNull(badgeOf(formats.first { it.id == "widescreen" }), "the widescreen draws its badge")
        val ratio = portrait.width / portrait.height
        val portraitLabel = drawn(portrait) / portrait.height
        val wideLabel = drawn(wide) / wide.height
        val shorter = formats.first { it.id == "social-portrait" }.let { minOf(it.width, it.height) }

        assertTrue(ratio > 2.0, "a ribbon, wider than twice its height: $ratio")
        assertTrue(drawn(portrait) >= MIN_LABEL_SHARE * shorter, "the label is set at ${drawn(portrait)} px, under ${MIN_LABEL_SHARE * shorter}")
        assertTrue(portraitLabel >= wideLabel * LABEL_AGAINST_WIDE, "relative to its box the label is $portraitLabel, the widescreen's $wideLabel")
    }
}
