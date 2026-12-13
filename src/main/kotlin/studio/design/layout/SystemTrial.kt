package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.dropsTone
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.serverLog
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private fun ShapeLayout.untoned(): ShapeLayout = copy(picture = picture?.copy(tone = PictureTone.NONE))

/** [this] with no tone on the picture of any shape: what a pack shot's candidate is asked to write. */
private fun LayoutPlan.untoned(): LayoutPlan = copy(
    layouts = PlanLayouts(
        skyscraper = layouts.skyscraper.untoned(),
        tall = layouts.tall.untoned(),
        portrait = layouts.portrait.untoned(),
        square = layouts.square.untoned(),
        landscape = layouts.landscape.untoned()
    )
)

/**
 * The picture rules' sentences for the plan of [spec] with the tone dropped, on the campaign's measured pack shot:
 * the plan is fitted as the designer fits a plan (zoom and focus of a pack shot's window are arithmetic) and then judged
 * by [pictureProblems] in every size, exactly as the designer judges an answer ([judgePictures]). A plan that
 * does not compile has the problem that it cannot be drawn.
 */
private fun trialProblems(
    spec: SystemSpec,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<String> {
    val plan = spec.plan.untoned()

    val template = when (val compiled = compilePlan(plan, "system-${spec.id}")) {
        is PlanResult.Ok -> compiled.value
        is PlanResult.Refused -> return compiled.problems
    }

    val fitted = fitPlan(AcceptedPlan(plan, template), formats, content, tokens, fonts, pictures).accepted.template

    return pictureProblems(fitted, formats, content, tokens, fonts, pictures)
}

/**
 * The ids of the systems of [specs] that clear the campaign's pack shot: a system is
 * offered for a pack shot when its own plan, with the tone dropped, fitted to the measured pack shot of [pictures] and
 * judged by the picture rules in each of [formats], has no picture problem. This replaces the count of covered cells that
 * [SystemSpec.needsFreeProduct] stands for with the measurement the picture stage makes of every answer. A system whose
 * tone is its idea ([dropsTone]) is not tried: a pack shot is never offered it. Runs on the default dispatcher, one
 * system at a time, and stops between two when the caller is cancelled.
 */
internal suspend fun clearedSystems(
    specs: List<SystemSpec>,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Set<String> = withContext(Dispatchers.Default) {
    specs
        .filter { it.dropsTone() }
        .filter { spec ->
            currentCoroutineContext().ensureActive()

            trialProblems(spec, formats, content, tokens, fonts, pictures).isEmpty()
        }
        .map { it.id }
        .toSet()
}

/** The systems that do not need the product free: what is offered for one uncut photograph when no trial was made. */
private fun untriedSystems(specs: List<SystemSpec>): Set<String> = specs.filter { !it.needsFreeProduct }.map { it.id }.toSet()

/**
 * The systems offered for the pack shot of this job, tried once by the first candidate that asks (a production asks
 * before its clock starts) and shared by the others ([clearedSystems]); for any other kind of photograph the systems that
 * do not need the product free, which is what those kinds are offered. A trial that stops with an unexpected failure is no
 * reason to offer nothing: the systems that do not need the product free are offered then.
 */
internal suspend fun LayoutDesign.clearedFor(plan: DesignPlan, look: DesignLook): Set<String> = plan.cleared.get {
    if (look.kind != PictureKind.PACK_SHOT)
        return@get untriedSystems(plan.systems)

    try {
        clearedSystems(
            specs = plan.systems,
            formats = formatsOf(plan),
            content = plan.context.marketContent,
            tokens = plan.context.proof.tokens,
            fonts = plan.context.proof.fonts,
            pictures = look.labeled
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        serverLog.error("The trial of the systems stopped with an unexpected ${e.javaClass.name}.")
        untriedSystems(plan.systems)
    }
}
