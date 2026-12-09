package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.lowerLayoutThinking
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.provedTypeSets
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.concept.startedSentence
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.design.BRIEF_HOLDS_KEY_SENTENCE
import io.github.clacy44.creative.studio.design.DesignAsk
import io.github.clacy44.creative.studio.design.DesignDue
import io.github.clacy44.creative.studio.design.DesignRegistry
import io.github.clacy44.creative.studio.design.DesignSteps
import io.github.clacy44.creative.studio.design.SavedDesign
import io.github.clacy44.creative.studio.design.dueByClock
import io.github.clacy44.creative.studio.design.library.LAYOUT_LIMIT_SENTENCE
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.library.unreadable
import io.github.clacy44.creative.studio.design.look.LOOK_NOT_LOOKED
import io.github.clacy44.creative.studio.design.look.LOOK_STOPPED
import io.github.clacy44.creative.studio.design.look.sentWordsOf
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.DesignPictures
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.parseProvider
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import java.security.MessageDigest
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
internal const val MAX_REASONS = 16

/**
 * 422 for a campaign whose legal line is marked required: no layout passes the proof for it (the narrow banner sizes
 * have no place for that line), so no job is made.
 */
private fun legalRequiredRefusal() = ApiException(
    HttpStatusCode.UnprocessableEntity,
    "legal_required",
    "Layouts cannot be made while the legal line is marked required. " +
        "Mark it as not required in the brief, or choose one of the standard designs that come with the studio."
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
 * Layouts made by a model: a DESIGN_LAYOUT job that asks the provider for one to three layout plans, all of a job's
 * candidates at once and at most four calls for each (the second to fourth, repairs, only after a refusal that could be
 * mended; a production stops asking [FIRST_DESIGN_GRACE] after its first saved design or [PRODUCTION_DESIGN_BUDGET]
 * after it starts), and that saves a plan as a candidate only when it has passed the gate ([gateLayout]) and the proof.
 * Before the first candidate is asked, a scene photograph of a product is looked up in the workspace and, on a miss,
 * sent once to the locator (a providerCall event of the kind "locate"); a located product is judged by the picture
 * rules and fitted (see [DesignPictures.designLook]), and any failure of the locator is quiet. After the provider has
 * answered 429, to a layout call or a locating one, the job sends no further call. A candidate that passed is looked at
 * once (see [LayoutRepair.lookAndRepair]) and then saved, with the plan that passed or the one the look mended; a job
 * cancelled during the look still saves the plan that passed, so a cancelled job keeps what had finished. Every call is
 * reported with a providerCall event, every refusal with a layoutRefused event, every look with a layoutLooked event
 * (before the layoutSaved of its candidate), every candidate with a layoutSaved event and every answer the studio
 * corrected before it judged it with a layoutMended event (before its layoutSaved or its layoutRefused, with no further
 * call); every answer is kept in layouts/answers/ with what came of it.
 */
class LayoutDesign internal constructor(
    private val campaigns: CampaignStore,
    private val layouts: LayoutStore,
    private val jobs: JobStore,
    private val jobRunner: JobRunner,
    private val layoutLibrary: LayoutLibrary,
    private val designRegistry: DesignRegistry,
    private val providerService: ProviderService,
    private val layoutContexts: LayoutContexts,
    private val designSteps: DesignSteps,
    private val designPictures: DesignPictures,
    private val systemSpecs: () -> List<SystemSpec>
) {
    private val lock = Any()
    internal val calls = ProviderCalls(providerService, layouts)
    internal val judge = LayoutJudge(providerService, layoutLibrary, this)
    private val repair = LayoutRepair(
        secretSource = providerService,
        designPictures = designPictures,
        layouts = layouts,
        design = this,
        judge = judge,
        calls = calls
    )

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
        val source = request.fromLayoutId?.let { revisionSource(it, campaigns.require(campaignId).brandId) }

        // Said after the layout is known to be one of this brand's, so that a layout of another brand is not told apart
        // from one that is not there.
        if (source != null && direction == null) {
            throw badRequest("The \"direction\" must say what to change when a layout is revised.")
        }

        val context = layoutContexts.layoutContext(campaignId)
        if (context.legalRequired) throw legalRequiredRefusal()

        // Told once for the job, before the key check: the check builds the requests of this round, and the candidates
        // are made in it.
        val round = designRound(campaignId)
        if (designSteps.briefHoldsKey(context, direction, round, count)) throw badRequest(BRIEF_HOLDS_KEY_SENTENCE)

        val provider = request.provider?.let { parseProvider(it) }
        if (provider != null && provider != GeneratorName.GEMINI) throw badRequest(
            "Layouts are written by gemini only; \"${provider.flag}\" cannot write them yet."
        )

        val writer = providerService.layoutWriterFor()
        layoutLibrary.requireRoom()

        val plan = DesignPlan(
            context = context,
            writer = writer,
            count = count,
            direction = direction,
            request = request,
            source = source,
            locator = providerService.subjectLocatorFor(),
            looker = providerService.designLookerFor(),
            lookMode = providerService.layoutLookMode(),
            round = round,
            systems = systemSpecs()
        )

        // The job keeps the request as it was checked: the count filled in, the direction trimmed (and left out when
        // blank), not as it was sent.
        val checked = request.copy(count = count, direction = direction)
        val asJson = studioJson.encodeToJsonElement(GenerateLayoutsRequest.serializer(), checked) as JsonObject

        synchronized(lock) {
            if (jobRunner.active(campaignId).any { it.kind == JobKind.DESIGN_LAYOUT }) {
                throw conflict("conflict", "Layouts are already being made for this campaign.")
            }
            if (designRegistry.isDesigning(campaignId)) throw conflict(
                "conflict",
                "The production of this campaign is making its design. Wait for it to finish, or cancel it."
            )

            return jobRunner.submit(JobKind.DESIGN_LAYOUT, campaignId, asJson) { jobContext ->
                design(jobContext, plan)
            }
        }
    }

    /**
     * The round of a job of [campaignId]: how many earlier jobs of the campaign started a candidate with a concept,
     * whatever their end state (a revision starts none), so that a later request of a campaign is asked for the next
     * concepts in the cycle and not the same ones again (conceptsFor). Told once for a job. [self] is the job's own id
     * where it already exists (a production), and is not counted. A job that is still running is read as it is now, not
     * as its file was last written; a file that cannot be read is no job.
     */
    internal fun designRound(campaignId: String, self: String? = null): Int =
        jobs.readableForCampaign(campaignId).count { job ->
            val running = if (job.status.isActive) jobRunner.find(job.id) else null
            val current = running ?: job

            job.id != self && current.events.any { it.type == CANDIDATE_STARTED }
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
            when (directionFault(direction, providerService.secretValues())) {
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
            if (layouts.lookup(id) == LayoutLookup.Missing) throw noLayout(id)
        }

        return direction
    }

    private fun noLayout(id: String) = notFound("There is no layout \"$id\".")

    /**
     * The plan of the layout [id] to revise, of any status, for a campaign of [brandId]: another brand's is none, and a
     * file that cannot be read is the 422 every route gives.
     */
    private fun revisionSource(id: String, brandId: String): LayoutPlan = when (val found = layouts.lookup(id)) {
        LayoutLookup.Missing -> throw noLayout(id)
        is LayoutLookup.Unreadable -> {
            val ofOtherBrand = found.layout != null && found.layout.provenance.brandId != brandId

            throw if (ofOtherBrand) noLayout(id) else unreadable(found)
        }
        is LayoutLookup.Found -> when {
            found.layout.provenance.brandId != brandId -> throw noLayout(id)
            // The plan goes to the model in the request, and a design stored before the present key was configured may
            // hold it: the brief's own refusal.
            holdsKey(found.layout.plan.toString(), providerService.secretValues()) ->
                throw badRequest(BRIEF_HOLDS_KEY_SENTENCE)
            else -> found.accepted.plan
        }
    }

    /**
     * Reports that the provider is being asked and runs every candidate at once; every outcome is returned, whether it
     * came to a layout or not. A [timed] ask (a production's) stops asking when [productionTimer] says so.
     */
    private suspend fun ask(jobContext: JobContext, plan: DesignPlan, timed: Boolean = false): List<Outcome> {
        val writer = plan.writer
        val plural = if (plan.count == 1) "" else "s"
        jobContext.emit(
            type = "stageStarted",
            message = "Asking Gemini for ${plan.count} layout$plural.",
            stage = "ask",
            data = buildJsonObject {
                put("count", plan.count)
                put("provider", writer.id)
                put("model", writer.model)
                put("promptVersion", PROMPT_VERSION)
            }
        )

        val limit = Semaphore(CALLS_AT_ONCE)

        // A production's clock starts once the photographs are read and located and the type sets are tried on the
        // campaign's words: neither is the model's designing.
        if (timed) {
            plan.look.get {
                designPictures.designLook(
                    plan.context,
                    providerService.layoutPicturesOn(),
                    calls.locating(jobContext, plan)
                )
            }
            plan.base?.let { plan.typeSets = fittingSets(it, plan) }
        }

        return coroutineScope {
            val due = DesignDue(plan.firstSaved, plan.stopAsking, plan.outOfTime)
            val timer = if (timed) launch { productionTimer(due) } else null

            val outcomes = (1..plan.count)
                .map { index -> async(Dispatchers.Default) { limit.withPermit { candidate(jobContext, plan, index) } } }
                .awaitAll()

            timer?.cancel()
            outcomes
        }
    }

    /**
     * The design stage of a production: three candidates are asked for through the same calls, gate and proof as the
     * job's, with the production's own [jobContext], so every event, answer file and provenance names the production's
     * job. Nothing is adopted here; the saved ones are returned for the stage to choose from. "ask" always finishes,
     * also when no candidate was made. The [writer], [locator] and [looker] are the ones the production built when it
     * was accepted, so that one production uses one key.
     */
    internal suspend fun askForProduction(
        jobContext: JobContext,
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
            context = context,
            writer = writer,
            count = MAX_LAYOUT_COUNT,
            direction = direction,
            request = GenerateLayoutsRequest(MAX_LAYOUT_COUNT, direction),
            locator = locator,
            looker = looker,
            lookMode = providerService.layoutLookMode(),
            round = round,
            base = base,
            systems = systemSpecs()
        )

        val outcomes = ask(jobContext, plan, timed = true)
        val saved = outcomes.filterIsInstance<Outcome.Saved>().map {
            SavedDesign(
                layoutId = it.layoutId,
                index = it.index,
                name = it.name,
                dropped = it.dropped,
                squeezed = it.squeezed
            )
        }
        val stopped = outcomes.count { it is Outcome.Stopped }

        val seconds = started.elapsedNow().inWholeSeconds
        val budget = designBudget.inWholeSeconds
        val summary = when {
            stopped == 0 -> "Made ${saved.size} of ${plan.count} designs in $seconds s."
            saved.isNotEmpty() -> "Made ${saved.size} of ${plan.count} designs in $seconds s. " +
                "A design had passed the checks, so the studio stopped asking for $stopped more."
            else -> "Made 0 of ${plan.count} designs in $seconds s. " +
                "None had passed the checks within $budget s, so the studio stopped asking."
        }
        jobContext.emit("stageFinished", summary, "ask")

        if (saved.isNotEmpty()) {
            return DesignAsk(
                saved = saved,
                reason = null,
                sentence = null,
                stopped = stopped
            )
        }

        val failures = outcomes.filterIsInstance<Outcome.CallFailed>()

        return when {
            failures.size == outcomes.size -> DesignAsk(
                saved = saved,
                reason = FallbackReason.CALLS_FAILED,
                sentence = failures.last().sentence,
                stopped = stopped
            )
            outcomes.any { it is Outcome.Unsaved } -> DesignAsk(
                saved = saved,
                reason = FallbackReason.LIMIT,
                sentence = null,
                stopped = stopped
            )
            stopped > 0 -> DesignAsk(
                saved = saved,
                reason = FallbackReason.TIME_LIMIT,
                sentence = "No design by the model passed the checks within $budget s, so the studio stopped asking.",
                stopped = stopped
            )
            else -> DesignAsk(
                saved = saved,
                reason = FallbackReason.NONE_PASSED,
                sentence = null,
                stopped = stopped
            )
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

    private suspend fun design(jobContext: JobContext, plan: DesignPlan): JsonObject {
        val started = TimeSource.Monotonic.markNow()
        val outcomes = ask(jobContext, plan)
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

        jobContext.emit(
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
    private suspend fun candidate(jobContext: JobContext, plan: DesignPlan, index: Int): Outcome {
        val id = layouts.newId()

        // The photographs are read once for the job, by the first candidate that needs them: a scene's product is
        // located then (once for each photograph), before any call.
        val look = plan.look.get {
            designPictures.designLook(
                plan.context,
                providerService.layoutPicturesOn(),
                calls.locating(jobContext, plan)
            )
        }

        // A revision has no concept: it keeps what the layout it changes has. A new design is asked for its own family
        // and its own ground.
        val concepts = if (plan.source == null) {
            conceptsFor(
                count = plan.count,
                kind = look.kind,
                tokens = plan.context.proof.tokens,
                round = plan.round,
                typeSets = plan.typeSets,
                systems = plan.systems
            )
        } else {
            emptyList()
        }
        val concept = concepts.getOrNull(index - 1)
        concept?.let { emitCandidateStarted(jobContext, index, it) }

        val brief = plan.context.brief(
            concept = concept,
            direction = plan.direction,
            revises = plan.sourceText,
            others = concepts.filter { it !== concept },
            number = index,
            of = plan.count,
            pictures = look.notes
        )

        return CandidateRun(jobContext, plan, index, id, concept, look, brief).ask()
    }

    /** Tells that candidate [index] is asked for [concept]: the candidateStarted event. */
    private fun emitCandidateStarted(jobContext: JobContext, index: Int, concept: PlanConcept) {
        jobContext.emit(
            type = CANDIDATE_STARTED,
            message = concept.startedSentence(index),
            stage = "ask",
            data = buildJsonObject {
                put("index", index)
                put("family", planTypeWord(concept.family))
                put("wordsOn", concept.wordsOn.name.lowercase())
                put("concept", concept.id)
                concept.system?.let { system -> put("system", system) }
            }
        )
    }

    /**
     * [name] of an enum in SCREAMING_CASE as the camel-case word events carry: "DECOR_CROSSES_WORDS" is
     * "decorCrossesWords".
     */
    private fun camelWord(name: String): String =
        name
            .lowercase()
            .split('_')
            .mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar { it.uppercase() } }
            .joinToString("")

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

    /** The sizes a layout is judged on: the built-in ones and the campaign's custom ones, each once. */
    internal fun formatsOf(plan: DesignPlan): List<Format> =
        (builtInFormats() + plan.context.proof.customFormats).distinctBy { it.id }

    /** What one call of a candidate came to: the reply to judge, or the outcome that ends the candidate. */
    private sealed interface Called {
        class Answered(val reply: LayoutReply) : Called
        class Ended(val outcome: Outcome) : Called
    }

    /**
     * One candidate of a job: its calls, the judging of each answer, and the look and the save of the plan that passed.
     * The values that every step of the candidate shares are held here.
     */
    private inner class CandidateRun(
        private val jobContext: JobContext,
        private val plan: DesignPlan,
        private val index: Int,
        private val id: String,
        private val concept: PlanConcept?,
        private val look: DesignLook,
        private val brief: PlanBrief
    ) {
        private val first = planUserPrompt(brief)

        /** Asks until an answer passes, is refused for good, or the candidate is stopped or not made. */
        suspend fun ask(): Outcome {
            var prompt = first
            var thinking = plan.writer.thinkingLevel

            // The shapes that passed every check in the last answer that was a plan: the next answer's version of them
            // is ignored.
            var previous: Kept? = null

            for (attempt in 1..MAX_ATTEMPTS) {
                jobContext.ensureActive()
                plan.rateLimited?.let { sentence -> return notMade(sentence) }
                if (plan.stopAsking.isCompleted) return stopped(attempt = attempt, ms = null)

                val kind = if (attempt == 1) "compose" else "repair"
                val pictures = look.prompt
                val asked = thinking
                val called = callOnce(
                    attempt = attempt,
                    prompt = prompt,
                    pictures = pictures,
                    kind = kind,
                    thinking = asked
                )
                val reply = when (called) {
                    is Called.Answered -> called.reply
                    is Called.Ended -> return called.outcome
                }

                if (reply is LayoutCutOff) thinking = asked?.let { lowerLayoutThinking(it) }

                val result = judge.judge(jobContext, plan, index, id, reply, concept, look, previous)
                calls.record(
                    plan = plan,
                    jobContext = jobContext,
                    index = index,
                    attempt = attempt,
                    prompt = prompt,
                    answer = calls.answerOf(reply),
                    outcome = result.outcome,
                    problems = result.problems,
                    schemaDropped = reply.schemaDropped,
                    schemaRefusal = reply.facts.schemaRefusal,
                    kind = kind,
                    pictures = pictures,
                    thinking = asked,
                    fitted = result.fitted
                )

                if (result.accepted != null && result.proof != null) {
                    plan.anyPassed = true
                    val passed = ToSave(
                        accepted = result.accepted,
                        proof = result.proof,
                        attempts = attempt,
                        look = null,
                        mends = result.mends
                    )
                    val chosen = lookedAt(passed, result.fitted, thinking)

                    return save(chosen)
                }

                val willRepair = attempt < MAX_ATTEMPTS && result.canRepair
                if (result.mends.isNotEmpty()) mendedEvent(attempt = attempt, layoutId = null, mends = result.mends)
                emitRefused(attempt, result, willRepair)
                if (!willRepair) return Outcome.Refused

                jobContext.emit(
                    type = "warning",
                    message = "Layout $index: asking again with the reasons.",
                    stage = "ask",
                    data = buildJsonObject { put("index", index) }
                )

                previous = result.corrected?.takeIf { result.kept.isNotEmpty() }?.let { Kept(it, result.kept) }
                prompt = repair.repairRequest(plan, first, reply, result, look)
            }

            return Outcome.Refused
        }

        /** One call: its reply, or the outcome of a candidate that was stopped meanwhile or whose call failed. */
        private suspend fun callOnce(
            attempt: Int,
            prompt: String,
            pictures: List<PromptPicture>,
            kind: String,
            thinking: String?
        ): Called {
            try {
                val calling = TimeSource.Monotonic.markNow()
                val reply = stoppable(plan.stopAsking) {
                    calls.call(jobContext, plan, index, attempt, prompt, pictures, kind, thinking)
                }
                if (reply == null) return Called.Ended(stopped(attempt, calling.elapsedNow().inWholeMilliseconds))

                return Called.Answered(reply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val sentence = calls.failureSentence(plan.writer, e)
                if (calls.isRateLimited(e)) plan.rateLimited = plan.rateLimited ?: sentence

                calls.record(
                    plan = plan,
                    jobContext = jobContext,
                    index = index,
                    attempt = attempt,
                    prompt = prompt,
                    answer = "",
                    outcome = "failed",
                    problems = listOf(sentence),
                    schemaDropped = e is SchemaDroppedFailure,
                    schemaRefusal = (e as? SchemaDroppedFailure)?.schemaRefusal,
                    kind = kind,
                    pictures = pictures,
                    thinking = thinking
                )

                return Called.Ended(notMade(sentence))
            }
        }

        /** The look at a plan that passed: the plan as saved. A job stopped meanwhile keeps the plan as it passed. */
        private suspend fun lookedAt(passed: ToSave, fitted: List<String>, thinking: String?): ToSave = try {
            repair.lookAndRepair(
                jobContext = jobContext,
                plan = plan,
                index = index,
                id = id,
                passed = passed,
                first = first,
                fitted = fitted,
                concept = concept,
                look = look,
                thinking = thinking,
                sent = sentWordsOf(brief)
            )
        } catch (e: CancellationException) {
            // A job that is stopped keeps what had passed: the plan that passed is saved as it passed, and the
            // stop goes on.
            withContext(NonCancellable) { save(passed.withLook(LayoutLookRecord(LOOK_STOPPED))) }
            throw e
        } catch (e: Exception) {
            // Only the kind of failure is logged: the message of an unexpected exception may hold what a
            // provider or a transport echoed.
            serverLog.error("The look of a layout stopped with an unexpected ${e.javaClass.name}.")
            repair.looked(
                jobContext = jobContext,
                index = index,
                outcome = LOOK_NOT_LOOKED,
                reason = "error"
            )
            passed.withLook(LayoutLookRecord(LOOK_NOT_LOOKED, reason = "error"))
        }

        /** The layoutRefused event of call [attempt]'s refused answer [result]; [willRepair] is false when final. */
        private fun emitRefused(attempt: Int, result: Judged, willRepair: Boolean) {
            jobContext.emit(
                type = "layoutRefused",
                message = "Layout $index was refused: ${result.problems.first()}",
                stage = "ask",
                data = buildJsonObject {
                    put("index", index)
                    put("attempt", attempt)
                    put("final", !willRepair)
                    put("stage", result.stage)
                    put("problems", JsonArray(result.problems.take(MAX_REASONS).map { JsonPrimitive(it) }))
                }
            )
        }

        /**
         * Saves [chosen] as the candidate [id] and reports it with a layoutSaved event; a folder that holds the most
         * layouts it may removes one that nothing uses first, and says so in a warning event for each design removed;
         * when none may be removed it saves nothing and warns instead (an unsaved outcome). The event names what the
         * look came to when one was made.
         */
        private suspend fun save(chosen: ToSave): Outcome {
            val provenance = LayoutProvenance(
                provider = plan.writer.id,
                model = plan.writer.model,
                promptVersion = PROMPT_VERSION,
                jobId = jobContext.jobId,
                campaignId = plan.context.campaign.id,
                brandId = plan.context.brandId,
                direction = plan.direction,
                fromLayoutId = plan.request.fromLayoutId,
                emphasis = concept?.id,
                attempts = chosen.attempts,
                createdAt = nowIso(),
                look = chosen.look
            )
            val saved = layoutLibrary.saveCandidate(
                id = id,
                accepted = chosen.accepted,
                proof = chosen.proof,
                source = LayoutSource.MODEL,
                provenance = provenance
            )
            if (saved == null) {
                jobContext.emit(
                    type = "warning",
                    message = "Layout $index passed, but the most made layouts are stored and none can be removed " +
                        "to make room: every one of them is used by a campaign, belongs to a job that is still " +
                        "running, or cannot be read.",
                    stage = "ask",
                    data = buildJsonObject { put("index", index) }
                )

                return Outcome.Unsaved
            }

            saved.removed.forEach { removed ->
                jobContext.emit(
                    type = "warning",
                    message = removedSentence(removed),
                    stage = "ask",
                    data = buildJsonObject {
                        put("reason", "roomMade")
                        put("index", index)
                        put("removedLayoutId", removed.id)
                        put("removedName", removed.name)
                    }
                )
            }

            val layout = saved.layout
            if (chosen.mends.isNotEmpty()) {
                mendedEvent(attempt = chosen.attempts, layoutId = layout.id, mends = chosen.mends)
            }
            jobContext.emit(
                type = "layoutSaved",
                message = "Layout $index is ready: ${layout.name}.",
                stage = "ask",
                data = buildJsonObject {
                    put("layoutId", layout.id)
                    put("index", index)
                    put("name", layout.name)
                    put("attempts", chosen.attempts)
                    chosen.look?.let { put("look", it.outcome) }
                }
            )

            plan.firstSaved.complete(Unit)

            return Outcome.Saved(
                layoutId = layout.id,
                index = index,
                name = layout.name,
                dropped = chosen.proof.dropped,
                squeezed = chosen.proof.squeezed
            )
        }

        /**
         * The layoutMended event of layout [index], told before its layoutSaved or its layoutRefused: the studio
         * corrected the answer of call [attempt] before it judged it, with [mends] (one sentence for each), and every
         * check was run again on what it made. [layoutId] is the layout when it was saved. "sentences" holds the
         * sentences alone, and "mends" holds each with the shape it was made in (null for the name) and its kind.
         */
        private fun mendedEvent(attempt: Int, layoutId: String?, mends: List<Mend>) {
            val secrets = providerService.secretValues()
            val sentences = mends.map { redactSecrets(it.sentence, secrets) }
            val told = sentences.joinToString(" ")

            jobContext.emit(
                type = "layoutMended",
                message = "Layout $index: the studio corrected the answer before judging it. $told",
                stage = "ask",
                data = buildJsonObject {
                    put("index", index)
                    put("attempt", attempt)
                    layoutId?.let { put("layoutId", it) }
                    put("sentences", JsonArray(sentences.map { JsonPrimitive(it) }))
                    put(
                        "mends",
                        JsonArray(
                            mends.mapIndexed { i, mend ->
                                buildJsonObject {
                                    put("shape", mend.shape?.word)
                                    put("kind", camelWord(mend.kind.name))
                                    put("sentence", sentences[i])
                                }
                            }
                        )
                    )
                }
            )
        }

        /**
         * A candidate of a production that is stopped, after another design passed or when the budget is over: the
         * event that says why, and the outcome that ends it.
         */
        private fun stopped(attempt: Int, ms: Long?): Outcome {
            val ready = plan.anyPassed || plan.firstSaved.isCompleted
            val message = if (ready) {
                "Layout $index was stopped: another design had passed the checks."
            } else {
                "Layout $index was stopped: no design had passed the checks within ${designBudget.inWholeSeconds} s."
            }

            jobContext.emit(
                type = "candidateStopped",
                message = message,
                stage = "ask",
                data = buildJsonObject {
                    put("index", index)
                    put("attempt", attempt)
                    put("reason", if (ready) "designReady" else "timeLimit")
                    ms?.let { put("ms", it) }
                }
            )

            return Outcome.Stopped
        }

        /** A candidate that is not made: the warning with the provider's sentence, and the outcome that ends it. */
        private fun notMade(sentence: String): Outcome {
            jobContext.emit(
                type = "warning",
                message = "Layout $index was not made: $sentence",
                stage = "ask",
                data = buildJsonObject { put("index", index) }
            )

            return Outcome.CallFailed(sentence)
        }
    }
}
