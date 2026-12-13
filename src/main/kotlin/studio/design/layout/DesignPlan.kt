package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.provedTypeSets
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.RequestCast
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.LoadedOnce
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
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
    val systems: List<SystemSpec> = emptyList(),
    /** The style the request asked for (null: any); a revision and a production have none. */
    val style: Style? = null,
    /**
     * The density the request asked for (null: none, so each directed candidate is asked in the richest density its own style allows,
     * [directedAskOf]); a revision and a production have none.
     */
    val density: Density? = null,
    /** Whether a candidate that is asked no density is given the richest its style allows ([LAYOUT_DEFAULT_DENSITY_SETTING]). */
    val defaultDensity: Boolean = true,
    /** Whether one candidate of a cut-out campaign is cast with a toned backdrop ([LAYOUT_TONED_BACKDROP_SETTING]). */
    val tonedBackdrop: Boolean = true,
    /** What the candidates are asked for ([LAYOUT_PATH_SETTING]), told once for the job. */
    val path: LayoutPath = LayoutPath.PLAIN,
    /** Who chooses the systems of the candidates of a directed job ([LAYOUT_CAST_SETTING]), told once for the job. */
    val castMode: LayoutCast = LayoutCast.STUDIO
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

    /** Completed when a production's budget is over: no call of any kind is started after it. */
    val noNewCalls = CompletableDeferred<Unit>()

    /**
     * Completed when a production's budget is over and a design is saved, or when the landing after the budget is over:
     * calls on their way are abandoned.
     */
    val stopAsking = CompletableDeferred<Unit>()

    /**
     * Completed when a production's budget is over and a design is saved, or when the landing after the budget is over:
     * looks and look repairs stop too.
     */
    val outOfTime = CompletableDeferred<Unit>()

    /**
     * Set once an answer of any candidate has passed every check, before its look and its save: what a stopped
     * candidate is told.
     */
    @Volatile var anyPassed = false

    /**
     * The ids of the systems that the trial on the campaign's pack shot cleared (SystemTrial.kt), made once for the job;
     * the concepts of a pack shot are offered those.
     */
    val cleared = LoadedOnce<Set<String>>()

    /** What the plan types of this job's candidates are measured against, scored once for each type. */
    val standards = StandardRichness()

    /**
     * What a candidate whose answer has passed every check looks like, by candidate number, registered before its look
     * and read by the candidates that pass later.
     */
    val passedSignatures = ConcurrentHashMap<Int, PassedSignature>()

    /** How the designs of this job that have passed their proof are arranged at each size, kept in memory for the job and compared with each design that passes later. */
    val arrangements = Arrangements()

    /**
     * The up to twelve most recent designs by the model of this campaign, read once for the job from the store
     * ([SavedDesigns]) and shared by the likeness check and the cast: the layout a revision starts from is left out.
     */
    val saved = LoadedOnce<List<LayoutLookup.Found>>()

    /**
     * What the designs of [saved] look like, signed once for the job before the clock starts, each with the
     * art direction its plan carries.
     */
    val shownPlans = LoadedOnce<List<ShownDesign>>()

    /** The cast of the request: what each candidate is asked to be, made once for the job by the first candidate that asks. */
    val cast = LoadedOnce<RequestCast>()

    /**
     * Set by the first loading of [cast]: a loading that is cancelled leaves nothing loaded, and a candidate that asks after
     * it must not send the call again.
     */
    val castAsked = AtomicBoolean()
}
