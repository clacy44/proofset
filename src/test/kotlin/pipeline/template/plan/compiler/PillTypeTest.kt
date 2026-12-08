package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A pill badge is a label like the button, so its type is never more than 1.25 times the button's, however large the
 * area the plan gives it (LayoutEngine.kt, badgeType); a round badge is not held to it.
 */
class PillTypeTest {
    private val brand = exampleBrands.first()

    /**
     * The flash-script landscape as it was laid out before the words column grew (words in rows 1 to 6, legal in the
     * two bottom rows), with its badge area made large (6 columns by 2 rows) beside the button's small type and of the
     * given style.
     */
    private fun template(style: BadgeStyle): Template {
        val plan = checkNotNull(systemPlan("flash-script")).let { p ->
            p.copy(
                layouts = p.layouts.copy(
                    landscape = p.layouts.landscape.copy(
                        text = p.layouts.landscape.text.copy(area = Area(0, 1, 6, 6)),
                        legal = LegalBlock(Area(0, 10, 6, 2)),
                        badge = Badge(Area(0, 8, 6, 2), style, FillRole.PRIMARY, 0)
                    )
                )
            )
        }
        return compiled(plan, "made-pill-type")
    }

    private fun types(style: BadgeStyle, width: Int, height: Int): Pair<Double, Double> {
        val format = builtInFormats().first { it.width == width && it.height == height }
        val built = assertIs<Built>(
            buildDocument(
                template(style),
                format,
                brand.content(brand.products.first(), "en"),
                brand.tokens,
                exampleFonts
            )
        )
        val context = brand.context("en")
        val badge = checkNotNull(built.document.layers.filterIsInstance<BadgeLayer>().singleOrNull()) { "no badge at $width x $height: ${built.document.origin?.dropped}" }
        val cta = checkNotNull(built.document.layers.filterIsInstance<CtaLayer>().singleOrNull()) { "no button at $width x $height" }
        return Pair(
            checkNotNull(measureLayer(badge, context).text).fontSize,
            checkNotNull(measureLayer(cta, context).text).fontSize
        )
    }

    @Test
    fun `a pill in a large area beside a small button is set no larger than 1_25 times the button's type, and a round badge in the same area is not held to it`() {
        for ((w, h) in listOf(1200 to 628, 1920 to 1080)) {
            val (round, buttonRound) = types(BadgeStyle.CIRCLE, w, h)
            val (pill, button) = types(BadgeStyle.PILL, w, h)
            assertEquals(buttonRound, button, 1e-6, "the button is the same in both builds at $w x $h")
            assertTrue(round > 1.25 * button, "positive control: the round badge in the large area is larger than 1.25 times the button ($round against $button at $w x $h)")
            assertTrue(pill <= 1.25 * button + 1e-6, "the pill's type $pill is at most 1.25 times the button's $button at $w x $h")
        }
    }
}
