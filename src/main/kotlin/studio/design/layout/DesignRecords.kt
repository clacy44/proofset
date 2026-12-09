package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.provedTypeSets
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.LoadedOnce
import kotlinx.coroutines.CompletableDeferred

/** What a job makes, checked before it is queued. [source] is the plan of the layout a revision changes. */
internal class DesignPlan(
    val context: LayoutContext,
    val writer: LayoutWriter,
    val count: Int,
    val direction: String?,
    val request: GenerateLayoutsRequest,
    val source: LayoutPlan? = null,
    /**
     * What finds where a product is in a scene photograph, or null where there is none: a job has one only where it has
     * a writer (ProviderService.subjectLocatorFor).
     */
    val locator: SubjectLocator? = null,
    /**
     * What looks at a design that passed every check before it is saved, or null where there is none: a job has one
     * only where it has a writer (ProviderService.designLookerFor).
     */
    val looker: DesignLooker? = null,
    /**
     * Whether a design the look finds a fault in is asked for again ([LookMode.ON]) or the fault is only recorded
     * ([LookMode.RECORD]).
     */
    val lookMode: LookMode = LookMode.OFF,
    /**
     * How many earlier jobs of the campaign started candidates with a concept ([LayoutDesign.designRound]), which picks
     * the concepts of this job's candidates (conceptsFor).
     */
    val round: Int = 0,
    /**
     * The standard design the type sets are tried on before the first request, or null where they are not tried (a
     * job's own, which is not timed): then every type set is offered.
     */
    val base: Template? = null,
    /**
     * The design systems the candidates' concepts may carry ([StudioApp.designSystems]); which of them a campaign is
     * offered is decided by its pictures and type sets (conceptsFor).
     */
    val systems: List<SystemSpec> = emptyList()
) {

    /**
     * The type sets the candidates' concepts are given: the ones whose type fits the campaign's words
     * ([provedTypeSets]), told once before the clock starts.
     */
    @Volatile var typeSets: List<TypeSet> = TypeSet.entries

    /** The plan as the studio stored it, which is what the model is shown. */
    val sourceText: String? = source?.let { encodePlan(it) }
    val sourceDigest: String? = source?.let { planDigest(it) }

    /**
     * The photographs of the campaign's products, read by the first candidate that needs them and shared by the others.
     */
    val look = LoadedOnce<DesignLook>()

    /**
     * The provider's own sentence once it has answered 429 to a call of this job (a layout's or a locating one): no
     * later call is sent, and the candidates that have not finished end with it.
     */
    @Volatile var rateLimited: String? = null

    /** Completed by the save in [LayoutDesign] when the first design is saved. */
    val firstSaved = CompletableDeferred<Unit>()

    /** Completed when a production's grace or budget is over: candidates that have not passed the checks stop. */
    val stopAsking = CompletableDeferred<Unit>()

    /** Completed when a production's budget is over: looks and look repairs stop too. */
    val outOfTime = CompletableDeferred<Unit>()

    /**
     * Set once an answer of any candidate has passed every check, before its look and its save: what a stopped
     * candidate is told.
     */
    @Volatile var anyPassed = false
}

internal sealed interface Outcome {
    class Saved(
        val layoutId: String,
        val index: Int,
        val name: String,
        val dropped: Int,
        val squeezed: Int
    ) : Outcome
    data object Refused : Outcome
    class CallFailed(val sentence: String) : Outcome
    data object Unsaved : Outcome
    data object Stopped : Outcome
}

/**
 * What came of one answer. [accepted] and [proof] are set only when it passed everything; [fitted] names the shapes
 * whose zoom or focus the studio set before it judged the picture. Every stage is judged on every answer that is a
 * plan, so [faults] holds all of them, each under its shape, and [problems] is the same list as the sentences an event
 * and the answer file carry (no more than [MAX_REASONS]). [corrected] is the plan as the studio corrected it and kept
 * its passed shapes (null for an answer that is no plan), [mends] says what was corrected, and [kept] are the shapes
 * that every stage judged and found nothing in.
 */
internal data class Judged(
    val stage: String,
    val outcome: String,
    val problems: List<String>,
    val canRepair: Boolean,
    val accepted: AcceptedPlan? = null,
    val proof: PlanProof? = null,
    val fitted: List<String> = emptyList(),
    val pictureProblems: List<String> = emptyList(),
    val mends: List<Mend> = emptyList(),
    val corrected: LayoutPlan? = null,
    val faults: List<Fault> = emptyList(),
    val kept: Set<AspectClass> = emptySet()
)

/**
 * The plan of the last answer of a candidate that was judged as a plan, with the shapes that passed every check in it:
 * what the next answer's passed shapes are taken from.
 */
internal class Kept(
    val plan: LayoutPlan,
    val shapes: Set<AspectClass>
)

/** The studio's corrections and the fill, which the judging calls: a test may put its own in their place. */
internal class Corrections(
    val plan: (LayoutPlan) -> CorrectedPlan = ::mendPlan,
    val pictures: (
        AcceptedPlan,
        List<Format>,
        CreativeContent,
        BrandTokens,
        FontRegistry,
        List<LabeledFacts>
    ) -> MendedPlan? = ::mendPictures,
    val fill: (AcceptedPlan, WordsMeter?) -> FilledPlan = ::fillPlan,
    val airy: (LayoutPlan) -> List<String> = ::airyProblems,
    val smallHeadline: (AcceptedPlan, WordsMeter?) -> List<String> = ::smallHeadlineProblems
)

/**
 * What the picture stage came to for one plan: the plan as the studio fitted it, the shapes it fitted, and the picture
 * rules' sentences for it.
 */
internal class PictureJudgment(
    val accepted: AcceptedPlan,
    val fitted: List<String>,
    val problems: List<String>
)

/**
 * What a candidate that passed is saved as: the plan and its proof, the number of the call whose answer it is, and what
 * the look at it came to (null when none was due).
 */
internal class ToSave(
    val accepted: AcceptedPlan,
    val proof: PlanProof,
    val attempts: Int,
    val look: LayoutLookRecord?,
    val mends: List<Mend> = emptyList()
) {

    fun withLook(record: LayoutLookRecord) = ToSave(accepted, proof, attempts, record, mends)
}
