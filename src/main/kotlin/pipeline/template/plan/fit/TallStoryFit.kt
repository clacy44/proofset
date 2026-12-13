package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.derivedStoryRows
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.fill.HEADLINE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan

// The story of a pack shot. The story is drawn from the tall layout with the photograph's rows the plan names (storyRows) or
// else the rows it derives, at most four; where the pack is taller than that window at zoom 100 the pack is cut whatever the pair. The
// words' own stage (LawStoryRows.kt, at the end of fitLawWords) runs first and takes the rows that cost no smaller headline; this stage
// runs on the fitted plan, only ever raises the count above the one the plan has and never runs the words' stage again, so the two do
// not undo each other: the pack comes before the headline's size, the headline before the window's size.

/** The layout of the story the step tries, and the sentence that tells it when it is the one taken. */
private class StoryAttempt(
    val plan: LayoutPlan,
    val sentence: String
)

/**
 * The tall class of [accepted] laid again so that the story shows the whole pack: the photograph's rows from the plan's own count
 * up to [MAX_STORY_ROWS], nearest first, and then the same with the button in the words' column (as at the portrait); a count is taken
 * when [bestFit] finds a pair that shows the pack whole at every size of the class, the pair the plan has first so that the half-page
 * is not drawn otherwise, and the story leaves out or squeezes no slot that the story the plan has does not (the headline may be
 * smaller). It holds for every picture whose product box the studio knows, in any mix: a count is taken when every one of them is
 * whole. Null for a story the law of the story's rows placed (a photograph at the foot, or a crop of its own), which this fit measures without the band and without
 * that crop, and when the plan has no direction, no story, no picture has a known box, or no count shows every product whole.
 */
internal fun relaidStory(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): RelaidWindow? {
    val direction = accepted.plan.direction ?: return null
    val tall = accepted.plan.layouts.tall
    val picture = tall.picture ?: return null
    val products = KnownProducts(pictures)

    if (products.isEmpty || accepted.plan.storyRows == 0 || accepted.plan.storyAtFoot || accepted.plan.storyAtTop || accepted.plan.storyCrop != null)
        return null

    val current = accepted.plan.storyRows ?: derivedStoryRows(tall) ?: return null
    val stories = formats.filter { it.safeArea != null && it.height > it.width }

    if (stories.isEmpty())
        return null

    val baseline = leftOutAt(accepted.template, stories, content, tokens, fonts)
    val own = FocusZoom(picture.focus, picture.zoom)
    val counts = (current + 1)..MAX_STORY_ROWS
    val inColumn = {
        val resolved = resolveSystem(direction, mutableListOf()).forPicture(pictures.firstOrNull()?.facts?.kind, pictures.firstOrNull()?.facts?.located == true).withButtonInColumn()
        val laid = accepted.plan.copy(layouts = accepted.plan.layouts.copy(tall = laidAt(AspectClass.TALL, resolved, picture.area.h)))

        mendPlan(laid).plan
    }
    val ownButton = counts.asSequence().map {
        val sentence = "The story gives the photograph $it rows so that the whole ${products.noun} shows."

        StoryAttempt(accepted.plan.copy(storyRows = it), sentence)
    }
    val columnButton = counts.asSequence().map {
        val sentence = "The story gives the photograph $it rows so that the whole ${products.noun} shows, and the button joins the words' column: a row of its own left the words too few."

        StoryAttempt(inColumn().copy(storyRows = it), sentence)
    }
    val meter = campaignMeter(stories, mapOf(MARKET to content), tokens, fonts)
    val layAt = { attempt: StoryAttempt ->
        relaidAt(attempt, accepted, stories, baseline, own, formats, content, tokens, fonts, products, meter)
    }
    val withOwnButton = ownButton.mapNotNull(layAt).toList()
    val laid = withOwnButton.ifEmpty { columnButton.mapNotNull(layAt).toList() }

    val story = fullestStory(laid, largest = products.located.isNotEmpty())

    return story?.window ?: unbornStory(accepted, formats, content, tokens, fonts, pictures)
}

/** A story laid at some rows that shows every product whole, and the headline each story size sets there. */
private class StoryLaid(
    val window: RelaidWindow,
    val headlines: Map<String, Double>
)

/**
 * The story the words are fitted to again, through the story's own law of rows (LawStoryRows.kt): of the counts that show every
 * product whole, the largest at which no story size sets a smaller headline than at the fewest rows that do, so that the window fills what
 * the words leave and the headline keeps what its rows allow. Where [largest] is false (the pack shots whose proof PackWindowTest holds)
 * it is the fewest rows, as before. The window is never made one that cuts a product: only counts that show every product are compared.
 */
private fun fullestStory(laid: List<StoryLaid>, largest: Boolean): StoryLaid? {
    val base = laid.firstOrNull() ?: return null

    if (!largest)
        return base

    val keeping = laid.lastOrNull { each ->
        base.headlines.all { (key, headline) -> (each.headlines[key] ?: 0.0) >= headline - HEADLINE_TOLERANCE }
    }

    return keeping ?: base
}

/** The step's answer for [attempt]: the tall class at its rows, the pair that shows every product whole and the story's headlines, or null. */
private fun relaidAt(
    attempt: StoryAttempt,
    accepted: AcceptedPlan,
    stories: List<Format>,
    baseline: Set<String>,
    own: FocusZoom,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    products: KnownProducts,
    meter: WordsMeter
): StoryLaid? {
    val template = (compilePlan(attempt.plan, accepted.template.id) as? PlanResult.Ok)?.value ?: return null
    val laid = attempt.plan.layouts.tall
    val shown = laid.picture ?: return null

    if (template.story == null || checkPlan(attempt.plan).isNotEmpty() || !leftOutAt(template, stories, content, tokens, fonts).all { it in baseline })
        return null

    val windows = heroWindowsOf(template, AspectClass.TALL, formats, content, tokens, fonts, products.pictures)
    val floor = sizeFloor(AspectClass.TALL)
    val choice = products.fit(windows, own, floor) ?: return null
    val fitted = laid.copy(picture = shown.copy(focus = choice.focus, zoom = choice.zoom))

    val window = RelaidWindow(fitted, choice, Mend(AspectClass.TALL, MendKind.WINDOW_CUT, attempt.sentence), attempt.plan.storyRows)
    val readings = meter.read(template, AspectClass.TALL).filter { it.story && !it.isLimit && it.headline > 0.0 }
    val headlines = readings.associate { it.key to it.headline }

    return StoryLaid(window, headlines)
}
