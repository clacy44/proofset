package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A stack or a button that is over its column by the rounding of a pixel fits, in a directed template, and one that is over it by more does not: the proof refused a button label of 101.44 px in a column of 101.33 px
 * ("needs 101 px; this column allows 101 px") and a stack of 19.6 px in a column of 19.17 px ("needs 20 px; allows 19 px"), where the drawing itself lets a text stand this much past its box.
 */
class StackRoundingTest {
    private val brand = exampleBrands.first()

    private fun fixed(height: Double) = FitItem("headline", 0.0, 10.0, 10.0) { ItemFit.Fits(50.0, height) }

    @Test
    fun `a stack taller than its column by under half a pixel fits in a directed template and not in a standard one, and one taller by more fits in neither`() {
        val column = 19.17

        assertIs<StackFit.Fitted>(fitStack(100.0, column, listOf(fixed(19.6)), emptyList(), VAlign.TOP, growHeadline = true), "19.6 in 19.17, directed")
        assertIs<StackFit.Failed>(fitStack(100.0, column, listOf(fixed(19.6)), emptyList(), VAlign.TOP, growHeadline = false), "positive control: the standard designs keep the exact fit")
        assertIs<StackFit.Failed>(fitStack(100.0, column, listOf(fixed(column + STACK_ROUNDING_PX + 0.01)), emptyList(), VAlign.TOP, growHeadline = true), "over by more than the rounding")
        assertEquals(0.5, STACK_ROUNDING_PX, "the rounding is half a pixel")
    }

    private val direction = ArtDirection(
        photo = PhotoDirection(tone = PictureTone.MONO),
        type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
        style = Style.EDITORIAL,
        density = Density.RICH
    )

    private val template: Template = run {
        val campaign = DirectionCampaign("Rounding", "A strip with a long label.", PlanType.DIAGONAL, PictureKind.SCENE, roleColorsOf(brand.tokens), true)

        assertIs<PlanResult.Ok<Template>>(compilePlan(expandDirection(direction, campaign).plan, "stack-rounding")).value
    }

    @Test
    fun `no strip width refuses the button label of a directed design by less than half a pixel, and a label that is over by more is still refused`() {
        val words = limitCopy(brand.content(brand.products.first(), "en"))
        var refused = 0
        val others = sortedSetOf<String>()
        var near = 0

        for (width in 120..330)
            for (height in listOf(24, 30, 36, 40, 50)) {
                val format = Format("scan-$width-$height", "Scan", FormatGroup.DISPLAY, width, height)

                if (aspectClassOf(format) != AspectClass.STRIP)
                    continue

                val built = buildDocumentWith(template, format, words, brand.tokens, exampleFonts)
                val failure = (built as? BuildResult.Failed)?.failure ?: continue

                if (failure.slot != "cta") {
                    others += failure.slot + ": " + failure.reason
                    continue
                }

                val over = checkNotNull(failure.neededPx) - checkNotNull(failure.availablePx)
                refused++

                if (over < STACK_ROUNDING_PX)
                    near++

                assertTrue(over >= STACK_ROUNDING_PX, "the label is refused at $width px wide with $over px over at height $height: ${failure.reason}")
            }

        assertTrue(refused > 0, "positive control: some width refuses the label by more than the rounding ($refused); the other refusals are $others")
        assertEquals(0, near)
    }
}
