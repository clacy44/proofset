package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan

/**
 * [shape] of [accepted] with its photograph window made the shape that shows every known product whole at zoom 100 along the
 * window's free axis: a plan whose pack shot, cut-out or located scene no pair of zoom and focus keeps whole in the
 * window it has (the fit needs a zoom of at least 100, so a window shorter or wider than the product's shape at that zoom cuts it
 * whatever the pair) is laid again by the laws, in this order, and the first layout at which [KnownProducts.fit] finds a pair that keeps
 * every product of [pictures] whole at every size of the class is taken, with that pair and a mend that says what was done: the other
 * cell counts the class allows with the plan's own place for the
 * button ([lawWindowCells], the counts nearest the plan's own first); the counts that the button's own row alone refused, with the
 * button in the words' column; and last the window narrowed, centered, in an upright class. Each is mended as the studio mends a
 * plan. The words keep the cells that remain. The direction is read as the laws read it for the first of [pictures]
 * (a pack shot's tone is none; a scene's and a cut-out's are as written). Null when the plan has no direction, the shape is the tall
 * class (its story is laid by [relaidStory]), no picture has a known box, or no layout shows every product whole, which leaves the class
 * as it is.
 */
internal fun relaidPackWindow(
    accepted: AcceptedPlan,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): RelaidWindow? {
    val direction = accepted.plan.direction ?: return null

    if (shape == AspectClass.TALL)
        return relaidStory(accepted, formats, content, tokens, fonts, pictures)

    val layout = accepted.plan.layouts[shape] ?: return null
    val products = KnownProducts(pictures)

    if (layout.picture == null || products.isEmpty)
        return null

    val resolved = resolveSystem(direction, mutableListOf()).forPicture(pictures.firstOrNull()?.facts?.kind, pictures.firstOrNull()?.facts?.located == true)
    val meter = campaignMeter(formats, mapOf(MARKET to content), tokens, fonts)
    val attempts = relaidAttempts(shape, resolved, layout, products.noun)
    val laid = attempts.mapNotNull { attempt ->
        val laid = accepted.plan.withLayout(shape, attempt.layout)
        val plan = if (shape == AspectClass.WIDE || shape == AspectClass.STRIP) laid else mendPlan(laid).plan
        val mended = plan.layouts[shape]
        val picture = mended?.picture
        val template = (compilePlan(plan, accepted.template.id) as? PlanResult.Ok)?.value

        if (mended == null || picture == null || template == null || checkPlan(plan).isNotEmpty())
            null
        else {
            val windows = heroWindowsOf(template, shape, formats, content, tokens, fonts, products.pictures)
            val choice = products.fit(windows, FocusZoom(picture.focus, picture.zoom), sizeFloor(shape))

            choice?.let {
                val fitted = mended.copy(picture = picture.copy(focus = it.focus, zoom = it.zoom))
                val readings = if (shape == AspectClass.WIDE || shape == AspectClass.STRIP) emptyList() else meter.read(template, shape)
                val centered = wordsInTheMiddle(fitted, layout, readings)
                val sentence = if (centered == null) attempt.sentence else attempt.sentence + MIDDLE_SENTENCE
                val window = RelaidWindow(centered ?: fitted, it, Mend(shape, MendKind.WINDOW_CUT, sentence))
                val area = checkNotNull(fitted.picture).area

                Laid(window, reachOf(readings, shape), area.w * area.h)
            }
        }
    }

    val refit = wordsRefit(laid, largest = products.located.isNotEmpty()) ?: return null

    if (!refit.mend.sentence.endsWith(MIDDLE_SENTENCE))
        return refit

    // The sentence about the middle is told only where the sizes of the class are measured to stand so (MiddleHolds.kt).
    val template = (compilePlan(accepted.plan.withLayout(shape, refit.layout), accepted.template.id) as? PlanResult.Ok)?.value
    val told = template != null && middleHolds(template, shape, formats, content, tokens, fonts, pictures)

    if (told)
        return refit

    return RelaidWindow(refit.layout, refit.choice, refit.mend.copy(sentence = refit.mend.sentence.removeSuffix(MIDDLE_SENTENCE)), refit.storyRows, refit.others)
}


/** The key of the campaign's one language in the readings of the fit of the words after a relay. */
internal const val MARKET = "market"
