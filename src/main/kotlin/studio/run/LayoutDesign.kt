package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.SubjectRateLimited
import io.github.clacy44.creative.pipeline.generate.SubjectUnusable
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_PROMPT_VERSION
import io.github.clacy44.creative.pipeline.generate.gemini.RateLimitedFailure
import io.github.clacy44.creative.pipeline.generate.gemini.lookPrompt
import io.github.clacy44.creative.pipeline.generate.gemini.lowerLayoutThinking
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.Mend
import io.github.clacy44.creative.pipeline.template.plan.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.provedTypeSets
import io.github.clacy44.creative.pipeline.template.plan.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.smallestWindowSentences
import io.github.clacy44.creative.pipeline.template.plan.startedSentence
import io.github.clacy44.creative.pipeline.template.plan.windowRangeSentences
import io.github.clacy44.creative.pipeline.template.plan.word
import io.github.clacy44.creative.pipeline.template.plan.workedPlanFor
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.design.DesignDue
import io.github.clacy44.creative.studio.design.dueByClock
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.LookMode
import io.github.clacy44.creative.studio.design.layout.answerRepeatsKey
import io.github.clacy44.creative.studio.design.layout.decodedPlanText
import io.github.clacy44.creative.studio.design.layout.escapesRead
import io.github.clacy44.creative.studio.design.layout.gateLayout
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.design.layout.layoutLookMode
import io.github.clacy44.creative.studio.design.layout.layoutPicturesOn
import io.github.clacy44.creative.studio.design.layout.removedSentence
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.RepairBrief
import io.github.clacy44.creative.studio.design.look.answerRepairText
import io.github.clacy44.creative.studio.design.look.faultsOf
import io.github.clacy44.creative.studio.design.look.keepShapes
import io.github.clacy44.creative.studio.design.look.keptShapes
import io.github.clacy44.creative.studio.design.look.lookRepairText
import io.github.clacy44.creative.studio.design.look.rulesFaults
import io.github.clacy44.creative.studio.design.look.shownFaults
import io.github.clacy44.creative.studio.design.look.spreadFaults
import io.github.clacy44.creative.studio.design.look.wordsOf
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LookFaultRecord
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.LoadedOnce
import io.github.clacy44.creative.studio.design.picture.LocateCall
import io.github.clacy44.creative.studio.design.picture.PictureLocating
import io.github.clacy44.creative.studio.design.picture.designLook
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.parseProvider
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.picture.providerFailureMessage
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The most candidates one job makes. */
const val MAX_LAYOUT_COUNT = 3

/** How many candidates a request asks for when it does not say: three, and one for a revision. */
private const val DEFAULT_LAYOUT_COUNT = 3
private const val REVISION_COUNT = 1

/** The most characters of a person's direction. */
const val MAX_DIRECTION_LENGTH = 200

/**
 * Candidates asked at once: all of a job's. A candidate keeps its place for all of its calls and its look, so with
 * fewer places one waits out another's repairs (live run 2026-12-07: candidate 3 began at +227 s).
 */
private const val CALLS_AT_ONCE = MAX_LAYOUT_COUNT

/** A candidate gets this many calls: the first, and up to three repairs. */
private const val MAX_ATTEMPTS = 4

/**
 * How long a production's design stage asks, counted from when the photographs are read and located and the first
 * candidate is asked. Live 2026-12-07: a first answer took 54.7 to 103.4 s, a repair after a rule or proof refusal 13.0
 * to 28.1 s, the look 4.4 s.
 */
internal val PRODUCTION_DESIGN_BUDGET: Duration = 150.seconds

/**
 * How much longer a production asks once a design is saved, so that a candidate that is about to pass is kept as
 * another design for the person to choose from. Answers already on their way may still come back, and a repair after a
 * rule or proof refusal took 13.0 to 28.1 s live (2026-12-07), so 25 s lets most repairs finish. The budget still ends
 * the stage.
 */
internal val FIRST_DESIGN_GRACE: Duration = 25.seconds

/** The most sentences an event or an answer file carries. */
private const val MAX_REASONS = 16

/** The most sentences the answer that is no plan (or repeats a key) tells. */
private const val STAGE_REASONS = 10

/**
 * 422 for a campaign whose legal line is marked required: no layout passes the proof for it (the narrow banner sizes
 * have no place for that line), so no job is made.
 */
private fun legalRequiredRefusal() = ApiException(
    HttpStatusCode.UnprocessableEntity, "legal_required",
    "Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio."
)

/**
 * The job ends with the provider's own sentence when every call failed, or with "No layout passed the checks." when
 * answers came but none passed.
 */
class LayoutsFailed(message: String) : JobFailure(message)

/** What is wrong with a person's direction, in the order the checks are made. */
internal enum class DirectionFault { TOO_LONG, NOT_ONE_LINE, HOLDS_KEY }

/**
 * The first thing wrong with [text] (already trimmed, not blank) as a direction, or null: more than
 * [MAX_DIRECTION_LENGTH] characters, a control character, or something that looks like one of [secrets] or a provider
 * key. The one rule for a generate request and for a campaign's design direction.
 */
internal fun directionFault(text: String, secrets: Collection<String>): DirectionFault? = when {
    text.length > MAX_DIRECTION_LENGTH -> DirectionFault.TOO_LONG
    text.any { it.isISOControl() } -> DirectionFault.NOT_ONE_LINE
    holdsKey(text, secrets) -> DirectionFault.HOLDS_KEY
    else -> null
}

/** What a plan is refused with when the plan the studio built, corrected or merged holds a configured secret. */
private const val KEY_SENTENCE = "The text holds something that looks like a secret key, so it was not read."

/** The sentence of a reply that holds the plan it was asked to change. */
private const val SAME_LAYOUT_SENTENCE = "The model returned the same layout."

/** The sentence of a reply that holds the studio's own design that it was shown as the worked example. */
private const val SAME_AS_EXAMPLE_SENTENCE = "The model returned the studio's own design."

/**
 * The studio's own digest of a plan's composition: the SHA-256 of the plan as the studio writes it, with its name and
 * idea left out, so that a plan that only says its name or idea differently is the same layout.
 */
internal fun planDigest(plan: LayoutPlan): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(encodePlan(plan.copy(name = "", idea = "")).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

/**
 * The type of the event that tells a candidate with a concept is asked for: what makes a job one that has used a round.
 */
private const val CANDIDATE_STARTED = "candidateStarted"

/**
 * The round of a job of [campaignId]: how many earlier jobs of the campaign started a candidate with a concept,
 * whatever their end state (a revision starts none), so that a later request of a campaign is asked for the next
 * concepts in the cycle and not the same ones again (conceptsFor). Told once for a job. [self] is the job's own id
 * where it already exists (a production), and is not counted. A job that is still running is read as it is now, not as
 * its file was last written; a file that cannot be read is no job.
 */
internal fun StudioApp.designRound(campaignId: String, self: String? = null): Int =
    jobs.readableForCampaign(campaignId).count { job ->
        val current = (if (job.status.isActive) jobRunner.find(job.id) else null) ?: job
        job.id != self && current.events.any { it.type == CANDIDATE_STARTED }
    }

/**
 * The design systems of the studio that [StudioApp.designSystems] names, in its order; an id with no system plan is
 * left out.
 */
internal fun StudioApp.designSystemSpecs(): List<SystemSpec> = designSystems.mapNotNull { id -> systemSpecs.firstOrNull { it.id == id } }

/** What a job makes, checked before it is queued. [source] is the plan of the layout a revision changes. */
private class DesignPlan(
    val context: LayoutContext,
    val writer: LayoutWriter,
    val count: Int,
    val direction: String?,
    val request: GenerateLayoutsRequest,
    val source: LayoutPlan? = null,
    /**
     * What finds where a product is in a scene photograph, or null where there is none: a job has one only where it has
     * a writer (StudioApp.subjectLocatorFor).
     */
    val locator: SubjectLocator? = null,
    /**
     * What looks at a design that passed every check before it is saved, or null where there is none: a job has one
     * only where it has a writer (StudioApp.designLookerFor).
     */
    val looker: DesignLooker? = null,
    /**
     * Whether a design the look finds a fault in is asked for again ([LookMode.ON]) or the fault is only recorded
     * ([LookMode.RECORD]).
     */
    val lookMode: LookMode = LookMode.OFF,
    /**
     * How many earlier jobs of the campaign started candidates with a concept ([designRound]), which picks the concepts
     * of this job's candidates (conceptsFor).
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

    /** Completed by [LayoutDesign.save] when the first design is saved. */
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

private sealed interface Outcome {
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
private data class Judged(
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
private class Kept(
    val plan: LayoutPlan,
    val shapes: Set<AspectClass>
)

/** The studio's corrections and the fill, which the judging calls: a test may put its own in their place. */
internal class Corrections(
    val plan: (LayoutPlan) -> Pair<LayoutPlan, List<Mend>> = ::mendPlan,
    val pictures: (AcceptedPlan, List<Format>, CreativeContent, BrandTokens, FontRegistry, List<LabeledFacts>) -> MendedPlan? = ::mendPictures,
    val fill: (AcceptedPlan, WordsMeter?) -> FilledPlan = ::fillPlan,
    val airy: (LayoutPlan) -> List<String> = ::airyProblems,
    val smallHeadline: (AcceptedPlan, WordsMeter?) -> List<String> = ::smallHeadlineProblems
)

/**
 * What the picture stage came to for one plan: the plan as the studio fitted it, the shapes it fitted, and the picture
 * rules' sentences for it.
 */
private class PictureJudgment(
    val accepted: AcceptedPlan,
    val fitted: List<String>,
    val problems: List<String>
)

/**
 * What a candidate that passed is saved as: the plan and its proof, the number of the call whose answer it is, and what
 * the look at it came to (null when none was due).
 */
private class ToSave(
    val accepted: AcceptedPlan,
    val proof: PlanProof,
    val attempts: Int,
    val look: LayoutLookRecord?,
    val mends: List<Mend> = emptyList()
) {
    fun withLook(record: LayoutLookRecord) = ToSave(accepted, proof, attempts, record, mends)
}

/**
 * Layouts made by a model: a DESIGN_LAYOUT job that asks the provider for one to three layout plans, all of a job's
 * candidates at once and at most four calls for each (the second to fourth, repairs, only after a refusal that could be
 * mended; a production stops asking [FIRST_DESIGN_GRACE] after its first saved design or [PRODUCTION_DESIGN_BUDGET]
 * after it starts), and that saves a plan as a candidate only when it has passed the gate ([gateLayout]) and the proof.
 * Before the first candidate is asked, a scene photograph of a product is looked up in the workspace and, on a miss,
 * sent once to the locator (a providerCall event of the kind "locate"); a located product is judged by the picture
 * rules and fitted (see [designLook]), and any failure of the locator is quiet. After the provider has answered 429, to
 * a layout call or a locating one, the job sends no further call. A candidate that passed is looked at once (see
 * [lookAndRepair]) and then saved, with the plan that passed or the one the look mended; a job cancelled during the
 * look still saves the plan that passed, so a cancelled job keeps what had finished. Every call is reported with a
 * providerCall event, every refusal with a layoutRefused event, every look with a layoutLooked event (before the
 * layoutSaved of its candidate), every candidate with a layoutSaved event and every answer the studio corrected before
 * it judged it with a layoutMended event (before its layoutSaved or its layoutRefused, with no further call); every
 * answer is kept in layouts/answers/ with what came of it.
 */
class LayoutDesign(private val app: StudioApp) {
    private val lock = Any()

    /** How long a production's design stage asks; a test may shorten it. */
    internal var designBudget: Duration = PRODUCTION_DESIGN_BUDGET

    /** How much longer a production asks once a design is saved; a test may shorten it. */
    internal var designGrace: Duration = FIRST_DESIGN_GRACE

    /** What stops a production's candidates by the clock; a test may put its own in its place. */
    internal var productionTimer: suspend (DesignDue) -> Unit = { dueByClock(designBudget, designGrace, it) }

    /** The studio's corrections of an answer before and during its judging; a test may put its own in their place. */
    internal var corrections: Corrections = Corrections()

    /**
     * What finds the type sets that fit a campaign's words on a standard design, asked once before a production's clock
     * starts; a test may put its own in its place.
     */
    internal var typeSetsFor: suspend (Template, ProofCampaign) -> List<TypeSet> = ::provedTypeSets

    /**
     * What proves a standard design on a campaign when no design by the model passed (DesignStage.kt); a test may put
     * its own in its place.
     */
    internal var standardProver: suspend (Template, ProofCampaign) -> PlanProof = ::proveTemplate

    /**
     * Checks [request] and queues the job: 400 for a count, a direction or a provider that does not fit (and for a
     * revision with no direction), 404 for a campaign or a layout to start from that does not exist (or is another
     * brand's), 422 for a layout to start from that cannot be read and for a brief that is not complete, 409
     * provider_unavailable without a key, 409 layout_limit when the most layouts are stored and none can be removed to
     * make room, 409 conflict when layouts are already being made for the campaign, 429 busy when the queue is full.
     */
    suspend fun start(campaignId: String, request: GenerateLayoutsRequest): Job {
        val count = request.count ?: if (request.fromLayoutId != null) REVISION_COUNT else DEFAULT_LAYOUT_COUNT
        val direction = checkRequest(request, count)
        // A layout to revise is of the campaign's brand: another brand's answers as an id that does not exist.
        val source = request.fromLayoutId?.let { revisionSource(it, app.campaigns.require(campaignId).brandId) }
        // Said after the layout is known to be one of this brand's, so that a layout of another brand is not told apart
        // from one that is not there.
        if (source != null && direction == null) throw badRequest(
            "The \"direction\" must say what to change when a layout is revised."
        )
        val context = app.layoutContext(campaignId)
        if (context.legalRequired) throw legalRequiredRefusal()
        // Told once for the job, before the key check: the check builds the requests of this round, and the candidates
        // are made in it.
        val round = app.designRound(campaignId)
        if (app.briefHoldsKey(context, direction, round, count)) throw badRequest(BRIEF_HOLDS_KEY_SENTENCE)
        val provider = request.provider?.let { parseProvider(it) }
        if (provider != null && provider != GeneratorName.GEMINI) throw badRequest(
            "Layouts are written by gemini only; \"${provider.flag}\" cannot write them yet."
        )
        val writer = app.layoutWriterFor()
        app.layoutLibrary.requireRoom()
        val plan = DesignPlan(
            context,
            writer,
            count,
            direction,
            request,
            source,
            app.subjectLocatorFor(),
            app.designLookerFor(),
            layoutLookMode(app),
            round,
            systems = app.designSystemSpecs()
        )
        // The job keeps the request as it was checked: the count filled in, the direction trimmed (and left out when
        // blank), not as it was sent.
        val asJson = studioJson.encodeToJsonElement(GenerateLayoutsRequest.serializer(), request.copy(count = count, direction = direction)) as JsonObject
        synchronized(lock) {
            if (app.jobRunner.active(campaignId).any { it.kind == JobKind.DESIGN_LAYOUT }) {
                throw conflict("conflict", "Layouts are already being made for this campaign.")
            }
            if (app.pipelineRunner.isDesigning(campaignId)) throw conflict(
                "conflict",
                "The production of this campaign is making its design. Wait for it to finish, or cancel it."
            )
            return app.jobRunner.submit(JobKind.DESIGN_LAYOUT, campaignId, asJson) { ctx -> design(ctx, plan) }
        }
    }

    /** The direction as it will be sent (trimmed; null when blank), after the request's own mistakes are refused. */
    private fun checkRequest(request: GenerateLayoutsRequest, count: Int): String? {
        if (count !in 1..MAX_LAYOUT_COUNT) throw badRequest(
            "The \"count\" must be 1 to $MAX_LAYOUT_COUNT, but is $count."
        )
        val direction = request.direction?.trim()?.takeIf { it.isNotEmpty() }
        if (direction != null) {
            // The direction is kept in the job and in every layout made from it, and is sent to the provider: no key
            // goes into it. The rule is the gate's own (holdsKey), so a hyphenated phrase with no digit is a direction.
            when (directionFault(direction, app.secretValues())) {
                DirectionFault.TOO_LONG -> throw badRequest(
                    "The \"direction\" must be at most $MAX_DIRECTION_LENGTH characters, but has ${direction.length}."
                )
                DirectionFault.NOT_ONE_LINE -> throw badRequest("The \"direction\" must be one line of plain text.")
                DirectionFault.HOLDS_KEY -> throw badRequest(
                    "The \"direction\" holds something that looks like a secret key."
                )
                null -> {}
            }
        }
        request.fromLayoutId?.let { id ->
            if (!isMadeLayoutId(id)) throw badRequest("The \"fromLayoutId\" is not the id of a made layout.")
            if (app.layouts.lookup(id) == LayoutLookup.Missing) throw noLayout(id)
        }
        return direction
    }

    private fun noLayout(id: String) = notFound("There is no layout \"$id\".")

    /**
     * The plan of the layout [id] to revise, of any status, for a campaign of [brandId]: another brand's is none, and a
     * file that cannot be read is the 422 every route gives.
     */
    private fun revisionSource(id: String, brandId: String): LayoutPlan = when (val found = app.layouts.lookup(id)) {
        LayoutLookup.Missing -> throw noLayout(id)
        is LayoutLookup.Unreadable -> throw if (found.layout != null && found.layout.provenance.brandId != brandId) noLayout(id) else unreadable(found)
        is LayoutLookup.Found -> when {
            found.layout.provenance.brandId != brandId -> throw noLayout(id)
            // The plan goes to the model in the request, and a design stored before the present key was configured may
            // hold it: the brief's own refusal.
            holdsKey(found.layout.plan.toString(), app.secretValues()) -> throw badRequest(BRIEF_HOLDS_KEY_SENTENCE)
            else -> found.accepted.plan
        }
    }

    /**
     * Reports that the provider is being asked and runs every candidate at once; every outcome is returned, whether it
     * came to a layout or not. A [timed] ask (a production's) stops asking when [productionTimer] says so.
     */
    private suspend fun ask(ctx: JobContext, plan: DesignPlan, timed: Boolean = false): List<Outcome> {
        val writer = plan.writer
        ctx.emit(
            "stageStarted", "Asking Gemini for ${plan.count} layout" + (if (plan.count == 1) "" else "s") + ".", "ask",
            buildJsonObject { put("count", plan.count); put("provider", writer.id); put("model", writer.model); put("promptVersion", PROMPT_VERSION) }
        )
        val limit = Semaphore(CALLS_AT_ONCE)
        // A production's clock starts once the photographs are read and located and the type sets are tried on the
        // campaign's words: neither is the model's designing.
        if (timed) {
            plan.look.get { app.designLook(plan.context, layoutPicturesOn(app), locating(ctx, plan)) }
            plan.base?.let { plan.typeSets = fittingSets(it, plan) }
        }
        return coroutineScope {
            val due = DesignDue(plan.firstSaved, plan.stopAsking, plan.outOfTime)
            val timer = if (timed) launch { productionTimer(due) } else null
            val outcomes = (1..plan.count)
                .map { index -> async(Dispatchers.Default) { limit.withPermit { candidate(ctx, plan, index) } } }
                .awaitAll()
            timer?.cancel()
            outcomes
        }
    }

    /**
     * The design stage of a production: three candidates are asked for through the same calls, gate and proof as the
     * job's, with the production's own [ctx], so every event, answer file and provenance names the production's job.
     * Nothing is adopted here; the saved ones are returned for the stage to choose from. "ask" always finishes, also
     * when no candidate was made. The [writer], [locator] and [looker] are the ones the production built when it was
     * accepted, so that one production uses one key.
     */
    internal suspend fun askForProduction(
        ctx: JobContext,
        context: LayoutContext,
        writer: LayoutWriter,
        locator: SubjectLocator?,
        looker: DesignLooker?,
        direction: String?,
        round: Int,
        base: Template? = null
    ): DesignAsk {
        val started = TimeSource.Monotonic.markNow()
        val plan = DesignPlan(
            context,
            writer,
            MAX_LAYOUT_COUNT,
            direction,
            GenerateLayoutsRequest(MAX_LAYOUT_COUNT, direction),
            locator = locator,
            looker = looker,
            lookMode = layoutLookMode(app),
            round = round,
            base = base,
            systems = app.designSystemSpecs()
        )
        val outcomes = ask(ctx, plan, timed = true)
        val saved = outcomes.filterIsInstance<Outcome.Saved>().map { SavedDesign(it.layoutId, it.index, it.name, it.dropped, it.squeezed) }
        val stopped = outcomes.count { it is Outcome.Stopped }
        val seconds = started.elapsedNow().inWholeSeconds
        val budget = designBudget.inWholeSeconds
        val summary = when {
            stopped == 0 -> "Made ${saved.size} of ${plan.count} designs in $seconds s."
            saved.isNotEmpty() -> "Made ${saved.size} of ${plan.count} designs in $seconds s. A design had passed the checks, so the studio stopped asking for $stopped more."
            else -> "Made 0 of ${plan.count} designs in $seconds s. None had passed the checks within $budget s, so the studio stopped asking."
        }
        ctx.emit("stageFinished", summary, "ask")
        if (saved.isNotEmpty()) return DesignAsk(saved, null, null, stopped)
        val failures = outcomes.filterIsInstance<Outcome.CallFailed>()
        return when {
            failures.size == outcomes.size -> DesignAsk(saved, FallbackReason.CALLS_FAILED, failures.last().sentence, stopped)
            outcomes.any { it is Outcome.Unsaved } -> DesignAsk(saved, FallbackReason.LIMIT, null, stopped)
            stopped > 0 -> DesignAsk(saved, FallbackReason.TIME_LIMIT, "No design by the model passed the checks within $budget s, so the studio stopped asking.", stopped)
            else -> DesignAsk(saved, FallbackReason.NONE_PASSED, null, stopped)
        }
    }

    /**
     * The type sets whose type fits the campaign's words on [base] ([provedTypeSets]); every set when that stops: a
     * failure of the trial is no reason to ask for nothing.
     */
    private suspend fun fittingSets(base: Template, plan: DesignPlan): List<TypeSet> = try {
        withContext(Dispatchers.Default) { typeSetsFor(base, plan.context.proof) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        serverLog.error("The trial of the type sets stopped with an unexpected ${e.javaClass.name}.")
        TypeSet.entries
    }

    private suspend fun design(ctx: JobContext, plan: DesignPlan): JsonObject {
        val started = TimeSource.Monotonic.markNow()
        val outcomes = ask(ctx, plan)
        val saved = outcomes.filterIsInstance<Outcome.Saved>().map { it.layoutId }
        if (saved.isEmpty()) {
            val failures = outcomes.filterIsInstance<Outcome.CallFailed>()
            throw LayoutsFailed(
                when {
                    failures.size == outcomes.size -> failures.last().sentence
                    outcomes.all { it is Outcome.Unsaved } -> LAYOUT_LIMIT_SENTENCE
                    else -> "No layout passed the checks."
                }
            )
        }
        ctx.emit(
            "stageFinished",
            "Made ${saved.size} of ${plan.count} layouts in ${started.elapsedNow().inWholeSeconds} s.",
            "ask"
        )
        return buildJsonObject {
            put("layoutIds", buildJsonArray { saved.forEach { add(JsonPrimitive(it)) } })
            put("refused", outcomes.count { it is Outcome.Refused })
        }
    }

    /**
     * One candidate: a call, and while its answer is refused for a reason that can be mended, up to three calls more
     * with the reasons. An answer that the provider cut off (the model's thinking used its tokens) is asked for again
     * one thinking level lower, and each cut-off lowers it once more. A job whose provider has answered 429 sends no
     * call: the candidate ends as not made, with the provider's sentence.
     */
    private suspend fun candidate(ctx: JobContext, plan: DesignPlan, index: Int): Outcome {
        val id = app.layouts.newId()
        // The photographs are read once for the job, by the first candidate that needs them: a scene's product is
        // located then (once for each photograph), before any call.
        val look = plan.look.get { app.designLook(plan.context, layoutPicturesOn(app), locating(ctx, plan)) }
        // A revision has no concept: it keeps what the layout it changes has. A new design is asked for its own family
        // and its own ground.
        val concepts = if (plan.source == null) conceptsFor(plan.count, look.kind, plan.context.proof.tokens, plan.round, plan.typeSets, plan.systems) else emptyList()
        val concept = concepts.getOrNull(index - 1)
        concept?.let {
            ctx.emit(
                CANDIDATE_STARTED, it.startedSentence(index), "ask",
                buildJsonObject {
                    put("index", index); put("family", planTypeWord(it.family)); put("wordsOn", it.wordsOn.name.lowercase()); put("concept", it.id)
                    it.system?.let { system -> put("system", system) }
                }
            )
        }
        val brief = plan.context.brief(
            concept,
            plan.direction,
            plan.sourceText,
            concepts.filter { it !== concept },
            index,
            plan.count,
            look.notes
        )
        val first = planUserPrompt(brief)
        var prompt = first
        var thinking = plan.writer.thinkingLevel
        // The shapes that passed every check in the last answer that was a plan: the next answer's version of them is
        // ignored.
        var previous: Kept? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            ctx.ensureActive()
            plan.rateLimited?.let { sentence -> return notMade(ctx, index, sentence) }
            if (plan.stopAsking.isCompleted) return stopped(ctx, plan, index, attempt, null)
            val kind = if (attempt == 1) "compose" else "repair"
            val pictures = look.prompt
            val asked = thinking
            val reply = try {
                val calling = TimeSource.Monotonic.markNow()
                stoppable(plan.stopAsking) { call(ctx, plan, index, attempt, prompt, pictures, kind, asked) }
                    ?: return stopped(ctx, plan, index, attempt, calling.elapsedNow().inWholeMilliseconds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val sentence = failureSentence(plan.writer, e)
                if (isRateLimited(e)) plan.rateLimited = plan.rateLimited ?: sentence
                record(
                    plan,
                    ctx,
                    index,
                    attempt,
                    prompt,
                    "",
                    "failed",
                    listOf(sentence),
                    e is SchemaDroppedFailure,
                    (e as? SchemaDroppedFailure)?.schemaRefusal,
                    kind,
                    pictures,
                    asked
                )
                return notMade(ctx, index, sentence)
            }
            if (reply is LayoutCutOff) thinking = asked?.let { lowerLayoutThinking(it) }
            val result = judge(ctx, plan, index, id, reply, concept, look, previous)
            record(
                plan,
                ctx,
                index,
                attempt,
                prompt,
                answerOf(reply),
                result.outcome,
                result.problems,
                reply.schemaDropped,
                reply.facts.schemaRefusal,
                kind,
                pictures,
                asked,
                result.fitted
            )
            if (result.accepted != null && result.proof != null) {
                plan.anyPassed = true
                val passed = ToSave(result.accepted, result.proof, attempt, null, result.mends)
                val chosen = try {
                    lookAndRepair(
                        ctx,
                        plan,
                        index,
                        id,
                        passed,
                        first,
                        result.fitted,
                        concept,
                        look,
                        thinking,
                        sentWordsOf(brief)
                    )
                } catch (e: CancellationException) {
                    // A job that is stopped keeps what had passed: the plan that passed is saved as it passed, and the
                    // stop goes on.
                    withContext(NonCancellable) { save(ctx, plan, index, id, passed.withLook(LayoutLookRecord(LOOK_STOPPED)), concept) }
                    throw e
                } catch (e: Exception) {
                    // Only the kind of failure is logged: the message of an unexpected exception may hold what a
                    // provider or a transport echoed.
                    serverLog.error("The look of a layout stopped with an unexpected ${e.javaClass.name}.")
                    looked(ctx, index, LOOK_NOT_LOOKED, reason = "error")
                    passed.withLook(LayoutLookRecord(LOOK_NOT_LOOKED, reason = "error"))
                }
                return save(ctx, plan, index, id, chosen, concept)
            }
            val repair = attempt < MAX_ATTEMPTS && result.canRepair
            if (result.mends.isNotEmpty()) mendedEvent(ctx, index, attempt, null, result.mends)
            ctx.emit(
                "layoutRefused", "Layout $index was refused: ${result.problems.first()}", "ask",
                buildJsonObject {
                    put("index", index); put("attempt", attempt); put("final", !repair); put("stage", result.stage)
                    put("problems", JsonArray(result.problems.take(MAX_REASONS).map { JsonPrimitive(it) }))
                }
            )
            if (!repair) return Outcome.Refused
            ctx.emit(
                "warning",
                "Layout $index: asking again with the reasons.",
                "ask",
                buildJsonObject { put("index", index) }
            )
            previous = result.corrected?.takeIf { result.kept.isNotEmpty() }?.let { Kept(it, result.kept) }
            prompt = repairRequest(plan, first, reply, result, look)
        }
        return Outcome.Refused
    }

    /**
     * The request that follows a refusal: for an answer that is a plan, the plan as the studio corrected it, the
     * corrections, the shapes that are kept and the faults of the others ([RepairBrief]); for one that is not, the
     * answer as it was and the reasons. A refusal at the picture stage repeats the smallest window of each shape it
     * names: what the model changes is the window, the studio fits the photograph.
     */
    private fun repairRequest(
        plan: DesignPlan,
        first: String,
        reply: LayoutReply,
        result: Judged,
        look: DesignLook
    ): String {
        val corrected = result.corrected ?: return answerRepairText(first, answerOf(reply), result.problems)
        val shown = shownFaults(result.faults).map { it.sentence }.toSet()
        val named = result.pictureProblems.filter { it in shown }
        val windows = if (named.isNotEmpty()) smallestWindowSentences(look.labeled, named, formatsOf(plan)) else emptyList()
        val ranges = if (named.isNotEmpty()) windowRangeSentences(look.labeled, named, formatsOf(plan)) else emptyList()
        val text = redactSecrets(encodePlan(corrected).take(MAX_PLAN_TEXT), app.secretValues())
        return RepairBrief(
            first,
            text,
            result.mends.map { it.copy(sentence = redactSecrets(it.sentence, app.secretValues())) },
            result.kept,
            result.faults,
            result.fitted,
            windows,
            ranges
        ).text()
    }

    /**
     * What the designer locates a scene's product with: the job's locator, with its requests reported as providerCall
     * events, and a 429 or a cancelled job stopping every later request.
     */
    private fun locating(ctx: JobContext, plan: DesignPlan): PictureLocating? =
        plan.locator?.let { locator -> PictureLocating(locator, { locateCall(ctx, plan, locator, it) }, { plan.rateLimited != null || ctx.isCancelled }) }

    /**
     * One request to the locator, reported with a providerCall event of the kind "locate" (the writer's fields from the
     * call's facts, and the product's number; nothing of the photograph). Only a found or not found answer is an answer
     * that was usable ("ok"). A 429 stops the job's requests, as the writer's does. The event has index 0: the call is
     * the job's, made before any candidate, so that the page, which counts a failed providerCall against the candidate
     * it names, counts none.
     */
    private fun locateCall(ctx: JobContext, plan: DesignPlan, locator: SubjectLocator, call: LocateCall) {
        val seconds = "%.1f".format(Locale.ROOT, call.ms / 1000.0)
        val provider = locator.id.replaceFirstChar { it.uppercase() }
        val location = call.location
        val failure = when (location) {
            is SubjectFound, is SubjectNotFound -> null
            is SubjectUnusable -> location.sentence
            is SubjectFailed -> location.sentence
            is SubjectRateLimited -> "$provider returned HTTP 429"
        }
        if (location is SubjectRateLimited) plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."
        val message = when (location) {
            is SubjectFound -> "$provider located the product in picture ${call.number} in $seconds s."
            is SubjectNotFound -> "$provider did not find the product in picture ${call.number} ($seconds s)."
            else -> "$provider did not locate the product in picture ${call.number} after $seconds s: $failure"
        }
        emitProviderCall(
            ctx,
            message,
            locator.id,
            locator.model,
            0,
            1,
            call.ms,
            schemaDropped = false,
            failure,
            location.facts,
            "locate",
            1,
            locator.thinkingLevel
        ) { put("product", call.number) }
    }

    /**
     * Saves [chosen] as the candidate [id] and reports it with a layoutSaved event; a folder that holds the most
     * layouts it may removes one that nothing uses first, and says so in a warning event for each design removed; when
     * none may be removed it saves nothing and warns instead (an unsaved outcome). The event names what the look came
     * to when one was made.
     */
    private suspend fun save(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        chosen: ToSave,
        concept: PlanConcept?
    ): Outcome {
        val provenance = LayoutProvenance(
            provider = plan.writer.id,
            model = plan.writer.model,
            promptVersion = PROMPT_VERSION,
            jobId = ctx.jobId,
            campaignId = plan.context.campaign.id,
            brandId = plan.context.brandId,
            direction = plan.direction,
            fromLayoutId = plan.request.fromLayoutId,
            emphasis = concept?.id,
            attempts = chosen.attempts, createdAt = nowIso(), look = chosen.look
        )
        val saved = app.layoutLibrary.saveCandidate(id, chosen.accepted, chosen.proof, LayoutSource.MODEL, provenance)
        if (saved == null) {
            ctx.emit("warning", "Layout $index passed, but the most made layouts are stored and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read.", "ask", buildJsonObject { put("index", index) })
            return Outcome.Unsaved
        }
        saved.removed.forEach { removed ->
            ctx.emit(
                "warning", removedSentence(removed), "ask",
                buildJsonObject { put("reason", "roomMade"); put("index", index); put("removedLayoutId", removed.id); put("removedName", removed.name) }
            )
        }
        val layout = saved.layout
        if (chosen.mends.isNotEmpty()) mendedEvent(ctx, index, chosen.attempts, layout.id, chosen.mends)
        ctx.emit(
            "layoutSaved", "Layout $index is ready: ${layout.name}.", "ask",
            buildJsonObject {
                put("layoutId", layout.id); put("index", index); put("name", layout.name); put(
                    "attempts",
                    chosen.attempts
                )
                chosen.look?.let { put("look", it.outcome) }
            }
        )
        plan.firstSaved.complete(Unit)
        return Outcome.Saved(layout.id, index, layout.name, chosen.proof.dropped, chosen.proof.squeezed)
    }


    /**
     * The layoutMended event of layout [index], told before its layoutSaved or its layoutRefused: the studio corrected
     * the answer of call [attempt] before it judged it, with [mends] (one sentence for each), and every check was run
     * again on what it made. [layoutId] is the layout when it was saved. "sentences" holds the sentences alone, and
     * "mends" holds each with the shape it was made in (null for the name) and its kind.
     */
    private fun mendedEvent(ctx: JobContext, index: Int, attempt: Int, layoutId: String?, mends: List<Mend>) {
        val secrets = app.secretValues()
        val sentences = mends.map { redactSecrets(it.sentence, secrets) }
        ctx.emit(
            "layoutMended",
            "Layout $index: the studio corrected the answer before judging it. ${sentences.joinToString(" ")}",
            "ask",
            buildJsonObject {
                put("index", index); put("attempt", attempt)
                layoutId?.let { put("layoutId", it) }
                put("sentences", JsonArray(sentences.map { JsonPrimitive(it) }))
                put(
                    "mends",
                    JsonArray(
                        mends.mapIndexed { i, mend ->
                            buildJsonObject { put("shape", mend.shape?.word); put("kind", camelWord(mend.kind.name)); put("sentence", sentences[i]) }
                        }
                    )
                )
            }
        )
    }

    /**
     * [name] of an enum in SCREAMING_CASE as the camel-case word events carry: "DECOR_CROSSES_WORDS" is
     * "decorCrossesWords".
     */
    private fun camelWord(name: String): String =
        name.lowercase().split('_').mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar { it.uppercase() } }.joinToString("")

    /**
     * The look at a design that passed every check, before it is saved (see [LayoutDesign]): a design that is a
     * revision, or whose photographs were not sent, or that has no looker, is returned as it passed, with no event and
     * no record. Otherwise one request shows the model three renders of it; a fault it names is asked for once more
     * with the studio's own sentences, in [LookMode.ON], and the mended plan replaces the one that passed only when it
     * passes every check and the three guards. In every other case the plan that passed is returned as it passed, with
     * what the look came to. Each of the two calls is a providerCall event with index 0 and the layout's number in
     * "layout"; a 429 stops the job's further requests; nothing here sends a third call.
     */
    private suspend fun lookAndRepair(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        passed: ToSave,
        first: String,
        fitted: List<String>,
        concept: PlanConcept?,
        look: DesignLook,
        thinking: String?,
        sent: SentWords
    ): ToSave {
        val looker = plan.looker ?: return passed
        if (plan.lookMode == LookMode.OFF || concept == null || look.prompt.isEmpty()) return passed
        val hero = look.pictures.first()

        fun notLooked(reason: String, sentence: String? = null, model: String? = null): ToSave {
            looked(ctx, index, LOOK_NOT_LOOKED, reason = reason, sentence = sentence)
            return passed.withLook(LayoutLookRecord(LOOK_NOT_LOOKED, reason = reason, model = model))
        }
        if (plan.rateLimited != null) return notLooked("limited")
        ctx.ensureActive()
        val renders = try {
            app.lookRenders(plan.context, passed.accepted, hero, sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.error("The renders of a look failed with an unexpected ${e.javaClass.name}.")
            return notLooked("render")
        }
        // Another candidate may have been answered 429 while the renders were drawn: nothing is sent after that.
        if (plan.rateLimited != null) return notLooked("limited")
        ctx.ensureActive()
        val sizes = renders.map { it.size }
        val started = TimeSource.Monotonic.markNow()
        val result = stoppable(plan.outOfTime) { looker.look(renders.map { it.picture }, sizes) } ?: return passed.withLook(LayoutLookRecord(LOOK_STOPPED))
        lookCall(ctx, plan, looker, index, passed.attempts + 1, started.elapsedNow().inWholeMilliseconds, renders, result)
        val model = looker.model
        val found = when (result) {
            is LookRateLimited -> return notLooked("limited", model = model)
            is LookUnusable -> return notLooked("unusable", result.sentence, model)
            is LookFailed -> return notLooked("failed", result.sentence, model)
            is LookClean -> {
                looked(ctx, index, LOOK_CLEAN)
                return passed.withLook(LayoutLookRecord(LOOK_CLEAN, model = model))
            }
            is LookFound -> result.findings.map { LookSeen(it.fault, renders[it.picture - 1]) }
        }
        val faults = found.map { LookFaultRecord(it.fault.word, it.render.shape.word) }
        fun kept(why: String): ToSave {
            looked(ctx, index, LOOK_KEPT, found, why)
            return passed.withLook(LayoutLookRecord(LOOK_KEPT, faults, why, model))
        }
        if (plan.lookMode == LookMode.RECORD) {
            looked(ctx, index, LOOK_RECORDED, found)
            return passed.withLook(LayoutLookRecord(LOOK_RECORDED, faults, model = model))
        }
        // Another candidate may have been answered 429 meanwhile, or the job stopped: the layout stays as it passed.
        if (plan.rateLimited != null) return kept("limited")
        ctx.ensureActive()
        val sentences = found.map { lookRepairSentence(it.fault, it.render.shape, it.render.size) }
        val named = planShapes.filter { shape -> found.any { it.render.shape == shape } }
        val prompt = lookRepairText(
            first,
            redactSecrets(encodePlan(passed.accepted.plan).take(MAX_PLAN_TEXT), app.secretValues()),
            sentences,
            fitted,
            named.map { it.word }
        )
        val attempt = passed.attempts + 2
        val mended = try {
            stoppable(plan.outOfTime) { call(ctx, plan, 0, attempt, prompt, look.prompt, "lookRepair", thinking, layout = index) }
                ?: return passed.withLook(LayoutLookRecord(LOOK_STOPPED))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val sentence = failureSentence(plan.writer, e)
            if (isRateLimited(e)) plan.rateLimited = plan.rateLimited ?: sentence
            record(
                plan,
                ctx,
                index,
                attempt,
                prompt,
                "",
                "failed",
                listOf(sentence),
                e is SchemaDroppedFailure,
                (e as? SchemaDroppedFailure)?.schemaRefusal,
                "lookRepair",
                look.prompt,
                thinking
            )
            return kept(if (isRateLimited(e)) "limited" else "failed")
        }
        val judged = judge(ctx, plan, index, id, mended, concept, look)
        val guard = guardOf(passed, judged, named)
        record(
            plan,
            ctx,
            index,
            attempt,
            prompt,
            answerOf(mended),
            guard?.first ?: judged.outcome,
            guard?.second?.let { listOf(it) } ?: judged.problems,
            mended.schemaDropped,
            mended.facts.schemaRefusal,
            "lookRepair",
            look.prompt,
            thinking,
            judged.fitted
        )
        val accepted = judged.accepted
        val proof = judged.proof
        if (accepted == null || proof == null) return kept("refused")
        if (guard != null) return kept(guard.first)
        looked(ctx, index, LOOK_MENDED, found)
        return ToSave(accepted, proof, attempt, LayoutLookRecord(LOOK_MENDED, faults, model = model), judged.mends)
    }

    /**
     * Why a mended layout that passed every check is still not used, as the word of the reason and the sentence the
     * answer file keeps, or null when it may replace the one that passed: it is the same layout, or it changes the
     * family or a shape that was not named, or it leaves out or squeezes more than the one that passed.
     */
    private fun guardOf(passed: ToSave, judged: Judged, named: List<AspectClass>): Pair<String, String>? {
        val accepted = judged.accepted ?: return null
        val proof = judged.proof ?: return null
        if (planDigest(accepted.plan) == planDigest(passed.accepted.plan)) return "same" to "The mended layout was the same as the one that passed."
        val changed = planShapes.filter { it !in named }.filter { shape ->
            accepted.plan.layouts[shape]?.let { encodeShape(it) } != passed.accepted.plan.layouts[shape]?.let { encodeShape(it) }
        }.map { it.word } + listOfNotNull("type".takeIf { accepted.plan.type != passed.accepted.plan.type })
        if (changed.isNotEmpty()) return "changedOthers" to "The mended layout changed shapes that were not named: ${wordsOf(changed)}."
        if (proof.dropped > passed.proof.dropped || proof.squeezed > passed.proof.squeezed) return "worse" to "The mended layout leaves out or squeezes more than the one that passed."
        return null
    }

    /**
     * One look, reported with a providerCall event of the kind "look" (the writer's fields from the call's facts, and
     * the layout's number; nothing of the pictures) and kept in layouts/answers/ as the studio read it. A 429 stops the
     * job's requests, as the writer's does. The event has index 0: the call is the candidate's, made after its answer
     * was judged, so that the page, which counts a failed providerCall against the candidate it names, counts none.
     */
    private fun lookCall(
        ctx: JobContext,
        plan: DesignPlan,
        looker: DesignLooker,
        index: Int,
        attempt: Int,
        ms: Long,
        renders: List<LookRender>,
        result: LookResult
    ) {
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)
        val provider = looker.id.replaceFirstChar { it.uppercase() }
        val failure = when (result) {
            is LookClean, is LookFound -> null
            is LookUnusable -> result.sentence
            is LookFailed -> result.sentence
            is LookRateLimited -> "$provider returned HTTP 429"
        }
        if (result is LookRateLimited) plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."
        val message = if (failure == null) "$provider looked at layout $index in $seconds s." else "$provider did not look at layout $index after $seconds s: $failure"
        emitProviderCall(
            ctx,
            message,
            looker.id,
            looker.model,
            0,
            attempt,
            ms,
            schemaDropped = false,
            failure,
            result.facts,
            "look",
            renders.size,
            looker.thinkingLevel
        ) { put("layout", index) }
        val seen = (result as? LookFound)?.findings.orEmpty()
        val answer = when (result) {
            is LookClean -> buildJsonObject { put("faults", JsonArray(emptyList())) }.toString()
            is LookFound -> buildJsonObject {
                put("faults", JsonArray(result.findings.map { buildJsonObject { put("picture", it.picture); put("fault", it.fault.word) } }))
            }.toString()
            else -> ""
        }
        val outcome = when (result) {
            is LookClean -> "clean"
            is LookFound -> "faults"
            is LookUnusable -> "unusable"
            is LookFailed -> "failed"
            is LookRateLimited -> "limited"
        }
        val problems = if (result is LookFound) seen.map { lookRepairSentence(it.fault, renders[it.picture - 1].shape, renders[it.picture - 1].size) } else listOfNotNull(failure)
        val secrets = app.secretValues()
        app.layouts.writeAnswer(
            ctx.jobId, index, attempt,
            LayoutAnswerFile(
                LOOK_PROMPT_VERSION,
                looker.id,
                looker.model,
                redactSecrets(lookPrompt(renders.map { it.size }), secrets),
                redactSecrets(answer, secrets),
                outcome,
                problems.map { redactSecrets(it, secrets) }.take(MAX_REASONS),
                "jsonOnly",
                null,
                "look",
                renders.map { it.picture.label },
                looker.thinkingLevel
            )
        )
    }

    /**
     * The layoutLooked event of layout [index]: what the look came to, in a sentence and in fields (the faults with
     * their shape and the id of the format they were seen in).
     */
    private fun looked(
        ctx: JobContext,
        index: Int,
        outcome: String,
        faults: List<LookSeen> = emptyList(),
        reason: String? = null,
        sentence: String? = null
    ) {
        val message = lookedMessage(
            index,
            outcome,
            faults.map { it.fault to it.render.format.name },
            reason,
            sentence,
            lookFormats().size
        )
        ctx.emit(
            "layoutLooked", redactSecrets(message, app.secretValues()), "ask",
            buildJsonObject {
                put("index", index); put("outcome", outcome)
                put("faults", JsonArray(faults.map { buildJsonObject { put("fault", it.fault.word); put("shape", it.render.shape.word); put("size", it.render.format.id) } }))
                if (reason != null) put("reason", reason)
            }
        )
    }

    /**
     * Runs [block] until [signal] is completed, and returns its result, or null when the signal stopped it (or was
     * already completed): the call is abandoned at once, though the request itself is not aborted. A job that is
     * cancelled passes on as it is. A value the block has returned is kept even when the signal arrives as it returns.
     */
    internal suspend fun <T : Any> stoppable(signal: CompletableDeferred<Unit>, block: suspend () -> T): T? {
        if (signal.isCompleted) return null
        var value: T? = null
        try {
            coroutineScope {
                val scope = this
                val watcher = launch {
                    signal.await()
                    scope.cancel()
                }
                try {
                    value = block()
                } finally {
                    watcher.cancel()
                }
            }
        } catch (e: CancellationException) {
            // A job that is cancelled passes on as it is.
            currentCoroutineContext().ensureActive()
            // A value that came back is kept, even when the signal arrived as it returned.
            if (value == null && !signal.isCompleted) throw e
        }
        return value
    }

    /**
     * A candidate of a production that is stopped, after another design passed or when the budget is over: the event
     * that says why, and the outcome that ends it.
     */
    private fun stopped(ctx: JobContext, plan: DesignPlan, index: Int, attempt: Int, ms: Long?): Outcome {
        val ready = plan.anyPassed || plan.firstSaved.isCompleted
        val message = if (ready) "Layout $index was stopped: another design had passed the checks."
        else "Layout $index was stopped: no design had passed the checks within ${designBudget.inWholeSeconds} s."
        ctx.emit(
            "candidateStopped", message, "ask",
            buildJsonObject {
                put("index", index); put("attempt", attempt)
                put("reason", if (ready) "designReady" else "timeLimit")
                ms?.let { put("ms", it) }
            }
        )
        return Outcome.Stopped
    }

    /** A candidate that is not made: the warning with the provider's sentence, and the outcome that ends it. */
    private fun notMade(ctx: JobContext, index: Int, sentence: String): Outcome {
        ctx.emit("warning", "Layout $index was not made: $sentence", "ask", buildJsonObject { put("index", index) })
        return Outcome.CallFailed(sentence)
    }

    /** The sizes a layout is judged on: the built-in ones and the campaign's custom ones, each once. */
    private fun formatsOf(plan: DesignPlan): List<Format> = (builtInFormats() + plan.context.proof.customFormats).distinctBy { it.id }

    /** True for a call the provider answered with 429, also when its schema had been dropped before it. */
    private fun isRateLimited(failure: Exception): Boolean = ((failure as? SchemaDroppedFailure)?.original ?: failure) is RateLimitedFailure

    /** One call, reported with a providerCall event that holds its measured time, whether it came back or not. */
    private suspend fun call(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        attempt: Int,
        prompt: String,
        pictures: List<PromptPicture>,
        kind: String,
        thinking: String?,
        layout: Int? = null
    ): LayoutReply {
        val started = TimeSource.Monotonic.markNow()
        try {
            val reply = plan.writer.write(planSystemPrompt(), prompt, pictures, thinking)
            providerCall(
                ctx,
                plan,
                index,
                attempt,
                started.elapsedNow().inWholeMilliseconds,
                reply.schemaDropped,
                null,
                reply.facts,
                kind,
                pictures.size,
                thinking,
                layout
            )
            return reply
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val facts = LayoutCallFacts(schemaRefusal = (e as? SchemaDroppedFailure)?.schemaRefusal)
            providerCall(
                ctx,
                plan,
                index,
                attempt,
                started.elapsedNow().inWholeMilliseconds,
                e is SchemaDroppedFailure,
                failureSentence(plan.writer, e),
                facts,
                kind,
                pictures.size,
                thinking,
                layout
            )
            throw e
        }
    }

    private fun providerCall(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        attempt: Int,
        ms: Long,
        schemaDropped: Boolean,
        failure: String?,
        facts: LayoutCallFacts,
        kind: String,
        pictures: Int,
        thinking: String?,
        layout: Int? = null
    ) {
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)
        val message = if (failure == null) "Gemini returned a layout in $seconds s." else "Gemini did not return a layout after $seconds s: $failure"
        emitProviderCall(
            ctx,
            message,
            plan.writer.id,
            plan.writer.model,
            index,
            attempt,
            ms,
            schemaDropped,
            failure,
            facts,
            kind,
            pictures,
            thinking
        ) { layout?.let { put("layout", it) } }
    }

    /**
     * The providerCall event of any call of the job, a layout's or a locating one: [more] adds the fields that only
     * that kind of call has.
     */
    private fun emitProviderCall(
        ctx: JobContext,
        message: String,
        provider: String,
        model: String,
        index: Int,
        attempt: Int,
        ms: Long,
        schemaDropped: Boolean,
        failure: String?,
        facts: LayoutCallFacts,
        kind: String,
        pictures: Int,
        thinking: String?,
        more: JsonObjectBuilder.() -> Unit = {}
    ) {
        ctx.emit(
            "providerCall", message, null,
            buildJsonObject {
                put("provider", provider); put("model", model); put("purpose", "layout"); put("index", index); put(
                    "attempt",
                    attempt
                )
                put("ms", ms); put("ok", failure == null)
                put("kind", kind); put("pictures", pictures)
                more()
                thinking?.let { put("thinkingLevel", it) }
                if (schemaDropped) put("schemaMode", "jsonOnly")
                refusalShown(facts.schemaRefusal)?.let { put("schemaRefusal", it) }
                facts.status?.let { put("replyStatus", it) }
                facts.inputTokens?.let { put("inputTokens", it) }
                facts.outputTokens?.let { put("outputTokens", it) }
                facts.thoughtTokens?.let { put("thoughtTokens", it) }
                facts.totalTokens?.let { put("totalTokens", it) }
                failure?.let { put("error", it) }
            }
        )
    }

    /**
     * The provider's own message when it refused the schema, which the writer has made one line of at most 300
     * characters with no link; it is a third party's text, so the configured keys are removed from it here like from
     * all that a job shows, and it is cut again in case that made it longer.
     */
    private fun refusalShown(message: String?): String? =
        message?.let { redactSecrets(it, app.secretValues()).take(MAX_QUOTED_CHARACTERS).dropLastWhile { c -> c.isHighSurrogate() } }

    /**
     * What a person may be told of a failed call: the status line and the service's own reason, or what kind of failure
     * it was, and never a class name.
     */
    private fun failureSentence(writer: LayoutWriter, failure: Exception): String {
        // A call that failed after its schema was dropped is told as the failure it came to.
        val e = (failure as? SchemaDroppedFailure)?.original ?: failure
        val known = e is ImageGenerationException || e is IOException
        if (known) return providerFailureMessage(providerName(writer), e, app.secretValues(), "a layout")
        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider or a
        // transport echoed, a key among it.
        serverLog.error("A layout call failed with an unexpected ${e.javaClass.name}.")
        return "${providerName(writer)} could not make a layout."
    }

    /** The provider as a person reads it: "Gemini". */
    private fun providerName(writer: LayoutWriter) = writer.id.replaceFirstChar { it.uppercase() }

    /** [problems] with every configured secret removed, at most [limit] of them. */
    private fun cleaned(problems: List<String>, limit: Int = STAGE_REASONS): List<String> {
        val secrets = app.secretValues()
        return problems.map { redactSecrets(it, secrets) }.take(limit)
    }

    /**
     * What comes of one answer. An answer that is no plan (not JSON, cut off, declined) or that repeats a key is
     * refused at once. A plan is corrected by the studio ([Corrections]) and then judged by every stage, whatever the
     * stages before it found: the written rules shape by shape, the concept and the direction, the picture rules and
     * the proof ([judgePlan]). The shapes that every stage judged and found nothing in are kept: [previous] holds the
     * ones the last answer had pass, and this answer's version of them is ignored, as are its family, its type set and
     * its headline accent, so that what passed is judged again unchanged.
     */
    private suspend fun judge(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        reply: LayoutReply,
        concept: PlanConcept? = null,
        look: DesignLook? = null,
        previous: Kept? = null
    ): Judged {
        val secrets = app.secretValues()
        val text = when (reply) {
            is LayoutDeclined -> return Judged(
                "declined",
                "declined",
                cleaned(listOf(reply.sentence)),
                canRepair = false
            )
            is LayoutNone -> return Judged(
                "declined",
                "declined",
                listOf("Gemini returned no layout."),
                canRepair = false
            )
            is LayoutCutOff -> return Judged("answer", "cutOff", listOf("The answer was cut off."), canRepair = true)
            is LayoutText -> reply.text
        }
        val gated = gateLayout(text, id, secrets)
        val answer = (decodePlan(text) as? PlanOk)?.value
        if (answer == null || (gated is PlanRefused && answerRepeatsKey(text, secrets))) {
            // An answer that repeats a key is not sent back to the provider in a repair.
            val problems = cleaned(
                (gated as? PlanRefused)?.problems.orEmpty().ifEmpty { listOf("The answer is not a plan.") }
            )
            val read = answer != null
            return Judged(
                if (read) "rules" else "answer", if (read) "refusedByRules" else "refusedAsAnswer", problems, canRepair = !answerRepeatsKey(text, secrets), faults = faultsOf(problems)
            )
        }
        val merged = previous?.let { keepShapes(it.plan, answer, it.shapes) } ?: answer
        val (corrected, mends) = mended(merged)
        return judgePlan(ctx, plan, index, id, corrected, mends, concept, look, mendPicturesAllowed = true)
    }

    /**
     * [plan] with the studio's corrections of the written rules, and what they were; the plan as it is when a
     * correction stops, which is no reason to refuse it.
     */
    private fun mended(plan: LayoutPlan): Pair<LayoutPlan, List<Mend>> = try {
        corrections.plan(plan)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        plan to emptyList()
    }

    /**
     * The refusal of [accepted] when it is no new composition: it is the source of a revision, or the studio's worked
     * example of the family. Null when it is neither. The plan with its windows corrected ([mendedPictures]) is asked
     * the same, so that a window made larger cannot turn a plan into a copy that is saved.
     */
    private fun sameAsKnown(plan: DesignPlan, concept: PlanConcept?, accepted: AcceptedPlan): Judged? {
        // A revision that changes nothing is no answer to the direction; the reason can be mended, so it is asked again
        // once with it.
        if (plan.sourceDigest != null && planDigest(accepted.plan) == plan.sourceDigest) return sameLayout(
            SAME_LAYOUT_SENTENCE
        )
        // The worked example is the studio's design of the family, the one the request showed: an answer that is it is
        // not a new composition.
        if (concept != null && workedPlanFor(concept)?.let { planDigest(it) } == planDigest(accepted.plan)) return sameLayout(SAME_AS_EXAMPLE_SENTENCE)
        return null
    }

    private fun sameLayout(sentence: String) = Judged(
        "rules",
        "refusedAsSame",
        listOf(sentence),
        canRepair = true,
        faults = listOf(Fault(null, sentence))
    )

    /**
     * What every stage says of [corrected], the plan as the studio corrected it. The stages all run on a plan that
     * compiles, whatever the ones before them found, so that one answer tells every fault at once, each under its
     * shape: the written rules ([rulesFaults]) and the compiler, the concept and the direction, the picture rules on
     * the plan as the studio fitted its windows, and the proof of every size. A plan with no fault is accepted. A plan
     * whose only faults are pictures the studio can correct ([Corrections.pictures]) is judged again from the written
     * rules on, once, with the corrected windows ([mendPicturesAllowed] is false for that second judging): the
     * corrected plan stands only when it adds no fault the plan as written did not have, and the corrections are told.
     */
    private suspend fun judgePlan(
        ctx: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        corrected: LayoutPlan,
        mends: List<Mend>,
        concept: PlanConcept?,
        look: DesignLook?,
        mendPicturesAllowed: Boolean
    ): Judged {
        if (answerRepeatsKey(encodePlan(corrected), app.secretValues())) {
            return Judged(
                "rules",
                "refusedByRules",
                listOf(KEY_SENTENCE),
                canRepair = false,
                faults = listOf(Fault(null, KEY_SENTENCE))
            )
        }
        val rules = rulesFaults(corrected)
        val compiled = try {
            compilePlan(corrected, id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val accepted = (compiled as? PlanOk)?.let { AcceptedPlan(corrected, it.value) }
        val ruleFaults = buildList {
            addAll(rules)
            faultsOf((compiled as? PlanRefused)?.problems.orEmpty()).filterTo(this) { fault -> rules.none { it.sentence == fault.sentence } }
            addAll(listOfNotNull(Fault(null, "The plan could not be turned into a template.").takeIf { compiled == null }))
        }
        if (accepted != null && ruleFaults.isEmpty()) sameAsKnown(plan, concept, accepted)?.let { return it.copy(mends = mends, corrected = corrected) }
        // The concept is the candidate's own family, the color its words sit on, its motif and its ground: an answer
        // that leaves it makes three candidates one design.
        val conceptFaults = concept?.let { faultsOf(conceptProblems(corrected, it) + directionProblems(corrected, it) + systemProblems(corrected, it)) }.orEmpty()
        // The picture rules need the photograph, which a stored layout does not know, so only the designer runs them
        // (never the gate or the proof). Zoom and focus of a pack shot's window are arithmetic, so the studio sets them
        // first (fitPlan): the plan that is proved and stored is the fitted one.
        var proving = accepted
        var fitted = emptyList<String>()
        var pictureFaults = emptyList<Fault>()
        var picturesRan = true
        var filledMends = emptyList<Mend>()
        if (accepted != null && look != null) {
            val clean = ruleFaults.isEmpty() && conceptFaults.isEmpty()
            // The fill (PlanFill.kt) mends the size of what the plan has, once the written rules and the concept have
            // nothing to say; it stands only when it adds no fault.
            val filled = if (clean) filledJudgment(plan, accepted, look, concept, conceptFaults) else null
            val judged = filled?.first ?: if (clean) judgePictures(plan, accepted, look) else judgedPictures(plan, accepted, look)
            filledMends = filled?.second.orEmpty()
            picturesRan = judged != null
            judged?.let { proving = it.accepted; fitted = it.fitted; pictureFaults = faultsOf(it.problems) }
            // Only the designer asks what a plan leaves empty (never checkPlan, so a stored plan still passes): the
            // engine has mended the size, the model is asked about composition.
            if (clean) proving?.let { pictureFaults = pictureFaults + faultsOf(corrections.airy(it.plan)) }
            // The same for what the plan's division of the frame costs the headline: the fill cannot widen a column
            // that the picture beside it bounds, so the model is told, by measurement.
            if (clean) proving?.let { pictureFaults = pictureFaults + faultsOf(corrections.smallHeadline(it, plan.context.proof.let { p -> campaignMeter(formatsOf(plan), p.copy, p.tokens, p.fonts) })) }
        }
        val allMends = mends + filledMends
        val proof = proving?.let { proveAnswer(ctx, plan, index, it) }
        val secrets = app.secretValues()
        val faults = buildList {
            addAll(ruleFaults)
            addAll(conceptFaults)
            addAll(pictureFaults)
            proof?.faults.orEmpty().mapTo(this) { Fault(it.shape, it.sentence) }
        }.map { Fault(it.shape, redactSecrets(it.sentence, secrets)) }
        if (mendPicturesAllowed && pictureFaults.isNotEmpty() && ruleFaults.isEmpty() && proving != null && look != null) {
            mendedPictures(plan, proving, look)?.let { mendedPlan ->
                val again = judgePlan(
                    ctx,
                    plan,
                    index,
                    id,
                    mendedPlan.accepted.plan,
                    allMends + mendedPlan.mends,
                    concept,
                    look,
                    mendPicturesAllowed = false
                )
                val known = faults.map { it.sentence }.toSet()
                if (again.faults.all { it.sentence in known }) return again
            }
        }
        if (faults.isEmpty() && proving != null && picturesRan) {
            return Judged(
                "proof",
                "accepted",
                emptyList(),
                canRepair = false,
                accepted = proving,
                proof = proof,
                fitted = fitted,
                mends = allMends,
                corrected = corrected
            )
        }
        val (stage, outcome) = when {
            ruleFaults.isNotEmpty() -> "rules" to "refusedByRules"
            conceptFaults.isNotEmpty() -> "concept" to "refusedByConcept"
            pictureFaults.isNotEmpty() -> "picture" to "refusedByPicture"
            else -> "proof" to "refusedByProof"
        }
        return Judged(
            stage,
            outcome,
            spreadFaults(faults, MAX_REASONS, MAX_REASONS).map { it.sentence },
            canRepair = true,
            fitted = fitted,
            pictureProblems = pictureFaults.map { redactSecrets(it.sentence, secrets) },
            mends = allMends,
            corrected = corrected,
            faults = faults,
            kept = keptShapes(faults, compiled = proving != null && picturesRan)
        )
    }

    /**
     * [accepted] filled (PlanFill.kt) and judged by the picture rules again, with the shapes the fill changed told as
     * mends; null when the fill changes nothing, when the concept, the direction or the system finds a fault in the
     * filled plan that it did not find in [accepted], when the picture rules find a kind of fault in a shape that they
     * did not find in [accepted], or when the work stops. The plan then stays as the model wrote it.
     */
    private fun filledJudgment(
        plan: DesignPlan,
        accepted: AcceptedPlan,
        look: DesignLook,
        concept: PlanConcept?,
        conceptFaults: List<Fault>
    ): Pair<PictureJudgment, List<Mend>>? = try {
        val proofOf0 = plan.context.proof
        val filled = corrections.fill(
            accepted,
            campaignMeter(formatsOf(plan), proofOf0.copy, proofOf0.tokens, proofOf0.fonts, look.labeled)
        )
        val kept = conceptFaults.map { it.sentence }.toSet()
        val conceptAgain = buildList {
            addAll(concept?.let { faultsOf(conceptProblems(filled.accepted.plan, it) + directionProblems(filled.accepted.plan, it) + systemProblems(filled.accepted.plan, it)) }.orEmpty())
        }
        if (filled.mends.isEmpty() || conceptAgain.any { it.sentence !in kept }) {
            null
        } else {
            val judged = judgePictures(plan, filled.accepted, look)
            val formats = formatsOf(plan)
            val proofOf = plan.context.proof
            val content = plan.context.marketContent
            val before = judgePictures(plan, accepted, look)
            val faultsBefore = pictureFindings(
                before.accepted.template,
                formats,
                content,
                proofOf.tokens,
                proofOf.fonts,
                look.labeled
            ).map { it.shape to it.kind }.toSet()
            val faultsAfter = pictureFindings(
                judged.accepted.template,
                formats,
                content,
                proofOf.tokens,
                proofOf.fonts,
                look.labeled
            ).map { it.shape to it.kind }.toSet()
            // A size that has to leave out a line, or squeeze one, that it kept before the fill is a worse plan,
            // whatever the picture rules say.
            val leftOut = leftOutOf(accepted.template, formats, plan)
            if (faultsBefore.containsAll(faultsAfter) && leftOut.containsAll(leftOutOf(judged.accepted.template, formats, plan))) judged to filled.mends else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * The lines [template] leaves out or squeezes in each of [formats] with the campaign's own copy, each as the size
     * and the slot; a size that does not build is told as well.
     */
    private fun leftOutOf(template: Template, formats: List<Format>, plan: DesignPlan): Set<String> {
        val proofOf = plan.context.proof
        return formats.flatMap { format ->
            when (val built = buildDocument(template, format, plan.context.marketContent, proofOf.tokens, proofOf.fonts)) {
                is Built -> built.document.origin?.let { origin -> origin.dropped.map { "${format.id} left out ${it.slot}" } + origin.squeezed.map { "${format.id} squeezed ${it.slot}" } }.orEmpty()
                else -> listOf("${format.id} does not build")
            }
        }.toSet()
    }

    /** The proof of [accepted] on every size of the job, told with a stageStarted event of the stage "prove". */
    private suspend fun proveAnswer(ctx: JobContext, plan: DesignPlan, index: Int, accepted: AcceptedPlan): PlanProof {
        val sizes = formatsOf(plan).size
        ctx.emit(
            "stageStarted",
            "Checking layout $index on $sizes sizes.",
            "prove",
            buildJsonObject { put("index", index); put("sizes", sizes) }
        )
        return app.layoutLibrary.prove(accepted, plan.context)
    }

    /**
     * [Corrections.pictures] for [accepted], with the sizes and copy of the job: null when nothing is corrected or the
     * work stops.
     */
    private fun mendedPictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): MendedPlan? = try {
        val proofOf = plan.context.proof
        corrections.pictures(
            accepted,
            formatsOf(plan),
            plan.context.marketContent,
            proofOf.tokens,
            proofOf.fonts,
            look.labeled
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * What the picture stage comes to for [accepted]: zoom and focus of a pack shot's window are arithmetic, so the
     * studio sets them first (fitPlan), and the picture rules judge the plan as fitted. The picture rules need the
     * photograph, which a stored layout does not know, so only the designer runs them (never the gate or the proof).
     */
    private fun judgePictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment {
        val formats = formatsOf(plan)
        val proofOf = plan.context.proof
        val fit = fitPlan(accepted, formats, plan.context.marketContent, proofOf.tokens, proofOf.fonts, look.labeled)
        val problems = pictureProblems(
            fit.accepted.template,
            formats,
            plan.context.marketContent,
            proofOf.tokens,
            proofOf.fonts,
            look.labeled
        )
        return PictureJudgment(fit.accepted, fit.shapes.map { it.word }, problems)
    }

    /**
     * [judgePictures] for a plan that is refused at an earlier stage, which it must not turn into a failure: null when
     * the extra judging stops.
     */
    private fun judgedPictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment? = try {
        judgePictures(plan, accepted, look)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * The text of an answer, for the file and for a repair: what the provider said, cut to what is read, and with no
     * key in it.
     */
    private fun answerOf(reply: LayoutReply): String {
        val text = when (reply) {
            is LayoutText -> reply.text
            is LayoutCutOff -> reply.text
            is LayoutDeclined, is LayoutNone -> ""
        }
        val secrets = app.secretValues()
        // A value that the text writes with JSON unicode escapes is not in it as it stands: the file and the repair
        // hold the plan as it reads, or else the text with its escapes read (an answer that is no plan, or was cut
        // off), with the value removed.
        val shown = decodedPlanText(text)?.takeIf { holdsKey(it, secrets) } ?: escapesRead(text).takeIf { it != text && holdsKey(it, secrets) } ?: text
        return redactSecrets(shown.take(MAX_PLAN_TEXT), secrets)
    }

    private fun record(
        plan: DesignPlan,
        ctx: JobContext,
        index: Int,
        attempt: Int,
        prompt: String,
        answer: String,
        outcome: String,
        problems: List<String>,
        schemaDropped: Boolean = false,
        schemaRefusal: String? = null,
        kind: String = "compose",
        pictures: List<PromptPicture> = emptyList(),
        thinking: String? = null,
        fitted: List<String> = emptyList()
    ) {
        val secrets = app.secretValues()
        app.layouts.writeAnswer(
            ctx.jobId, index, attempt,
            LayoutAnswerFile(
                PROMPT_VERSION, plan.writer.id, plan.writer.model, redactSecrets(prompt, secrets), redactSecrets(answer, secrets), outcome,
                problems.map { redactSecrets(it, secrets) }.take(MAX_REASONS), if (schemaDropped) "jsonOnly" else "schema",
                refusalShown(schemaRefusal), kind, pictures.map { it.label }, thinking, fitted
            )
        )
    }
}
