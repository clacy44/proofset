package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.LIGHT_ROLES
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.studio.MachinePaths
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.model.TemplateInfo
import io.github.clacy44.creative.studio.catalog.model.TemplateSource
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.LayoutContexts
import io.github.clacy44.creative.studio.design.layout.LayoutRoom
import io.github.clacy44.creative.studio.design.layout.RemovedDesign
import io.github.clacy44.creative.studio.design.layout.gateLayout
import io.github.clacy44.creative.studio.design.layout.removedSentence
import io.github.clacy44.creative.studio.design.model.ImportLayoutRequest
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProofView
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.LayoutSystemView
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.model.MadeLayoutView
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.Reproof
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.design.store.templateDigest
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * The name of the lock that serializes every change to the folder of made layouts; a campaign id cannot hold a colon,
 * so it names no campaign.
 */
const val LAYOUTS_LOCK = "layouts:store"

/** How many proofs run at once, whoever asks for them (a job's candidates and imports share the places). */
private const val PROOFS_AT_ONCE = 2

/** The most notes a layout keeps of its proof. */
private const val MAX_NOTES = 10

/** The most characters of the first problem that a stored design which fails its proof again is told with. */
private const val MAX_REPROOF_PROBLEM = 300

/**
 * The most characters of an idea, and of a provider, model, campaign or date, that a layout file which cannot be used
 * is listed with.
 */
internal const val MAX_SHOWN_IDEA = 200
internal const val MAX_SHOWN_WORD = 64

/** The most sentences a refusal carries. */
private const val MAX_SENTENCES = 30

/** 422 "This layout was refused." with the sentences that say why under details.problems. */
fun layoutRefused(problems: List<String>) = ApiException(
    status = HttpStatusCode.UnprocessableEntity,
    code = "layout_refused",
    message = "This layout was refused.",
    details = detailsOf("problems", problems.take(MAX_SENTENCES))
)

/** The sentence for a stored design that could not be proved again just now, for a reason that is not the design's. */
private const val UNPROVED_SENTENCE = "the design could not be checked again just now; try again in a moment"

internal fun unreadable(found: LayoutLookup.Unreadable) = invalid(
    "The made layout" + (found.name?.let { " \"$it\"" } ?: "") + " cannot be read: ${found.problem}.",
    listOf(found.problem)
)

/**
 * A design saved by [LayoutLibrary.saveCandidate], and the designs that were removed to make room for it, in the order
 * they were removed.
 */
class SavedCandidate(
    val layout: MadeLayout,
    val removed: List<RemovedDesign>
)

/**
 * What came of adopting a design for a campaign: it was, the campaign was not as the production left it, or the design
 * is no longer one that can be adopted.
 */
internal sealed interface AdoptResult {
    class Adopted(
        val before: Campaign,
        val after: Campaign
    ) : AdoptResult
    class CampaignChanged(val current: Campaign) : AdoptResult
    data object LayoutGone : AdoptResult
}

/**
 * The made layouts: what is kept in layouts/, the catalog of the accepted ones, and the routes' work (import, accept,
 * reject, delete). A layout comes in through [gateLayout] and the proof and nowhere else; it is saved as a candidate,
 * and a person decides. A plan is never edited: a changed layout is a new one.
 */
class LayoutLibrary internal constructor(
    private val layouts: LayoutStore,
    private val campaigns: CampaignStore,
    private val brands: BrandStore,
    private val campaignViews: CampaignViews,
    private val layoutContexts: LayoutContexts,
    private val room: LayoutRoom,
    private val secretSource: SecretSource,
    private val machinePaths: MachinePaths,
    private val locks: CampaignLocks
) {

    private val proofs = Semaphore(PROOFS_AT_ONCE)

    /** Taking an accepted design of another brand into a campaign (LayoutReuse.kt). */
    val reuse = LayoutReuse(
        campaigns = campaigns,
        layouts = layouts,
        brands = brands,
        library = this
    )

    init {
        // Every made design is looked up through the store, so the store is given the way to prove one again: nothing
        // that uses a design can miss it.
        layouts.reprover = ::reprove
    }

    /** Runs the proof of [accepted] against [context], at most two at once across the studio. */
    suspend fun prove(accepted: AcceptedPlan, context: LayoutContext): PlanProof {
        val proof = proofs.withPermit {
            withContext(Dispatchers.Default) { proveTemplate(accepted.template, context.proof) }
        }

        // The engine's own errors are for this log and for nobody else: no sentence a person reads quotes them.
        proof.engineErrors.forEach {
            serverLog.warn("The layout engine stopped while a layout was proved: {}", machinePaths.hide(clean(it)))
        }

        return proof
    }

    /**
     * POST .../layouts: the plan of [request] is gated and proved against the campaign, then saved as a candidate; a
     * refusal is a 422 with the sentences. When a stored design was removed to make room, the reply's proof notes say
     * so ([removedSentence]).
     */
    suspend fun import(campaignId: String, request: ImportLayoutRequest): MadeLayoutView =
        importPlan(campaignId = campaignId, plan = request.plan, from = null)

    /**
     * The path an imported plan takes: the key check, the written rules, and the proof against [campaignId]'s own
     * words, fonts, languages and sizes, then saved as a new design of that campaign. [from] is set when the plan is
     * that of an accepted design of another brand, taken into this campaign: the new design is then accepted, and its
     * provenance says which design it was taken from and keeps the writer's provider and model; that plan is one the
     * studio stored, so it is read as such and may carry a direction, which a plan imported from outside may not. [from]
     * itself is never the design removed to make room.
     */
    internal suspend fun importPlan(campaignId: String, plan: JsonObject, from: MadeLayout?): MadeLayoutView {
        val context = layoutContexts.layoutContext(campaignId)
        requireRoom()

        val id = layouts.newId()
        val form = if (from != null) PlanForm.STORED else PlanForm.ANSWER

        val accepted = when (val gated = gateLayout(plan.toString(), id, secretSource.secretValues(), form)) {
            is PlanResult.Ok -> gated.value
            is PlanResult.Refused -> throw layoutRefused(gated.problems.map(::clean))
        }

        val proof = prove(accepted, context)

        if (!proof.passed)
            throw layoutRefused(proof.problems.map(::clean))

        val provenance = LayoutProvenance(
            provider = from?.provenance?.provider,
            model = from?.provenance?.model,
            promptVersion = PROMPT_VERSION,
            campaignId = campaignId,
            brandId = context.brandId,
            fromLayoutId = from?.id,
            attempts = 0,
            createdAt = nowIso()
        )

        val status = if (from == null) LayoutStatus.CANDIDATE else LayoutStatus.ACCEPTED
        val candidate = saveCandidate(
            id = id,
            accepted = accepted,
            proof = proof,
            source = LayoutSource.FILE,
            provenance = provenance,
            status = status,
            keep = setOfNotNull(from?.id)
        )
        val saved = candidate ?: throw if (from != null && room.hasRoom()) {
            conflict("layout_limit", ONLY_SOURCE_COULD_GO_SENTENCE)
        } else {
            limitReached()
        }

        // The reply is built from the design in hand: a concurrent save may have removed it again (a candidate goes
        // before any accepted design), and a person must not be told 404 for a plan that was stored.
        val shown = viewOf(saved.layout, saved.layout.name, saved.layout.idea)
        return shown.copy(proof = shown.proof.copy(notes = shown.proof.notes + saved.removed.map(::removedSentence)))
    }

    /**
     * Saves [accepted], which has passed the gate and the proof, under [id] with [status] (a candidate, or an accepted
     * design when a person asked for it by name). When the folder holds the most it may, one design is removed first to
     * make room ([LayoutRoom]; never one whose id is in [keep]), and the result says which. Null when none may be
     * removed, and nothing is written then. The count, the removal and the write are one step under [LAYOUTS_LOCK].
     */
    suspend fun saveCandidate(
        id: String,
        accepted: AcceptedPlan,
        proof: PlanProof,
        source: LayoutSource,
        provenance: LayoutProvenance,
        status: LayoutStatus = LayoutStatus.CANDIDATE,
        keep: Set<String> = emptySet()
    ): SavedCandidate? = locks.withCampaignLock(LAYOUTS_LOCK) {
        val removed = room.makeRoom(keep) ?: return@withCampaignLock null

        val layout = MadeLayout(
            id = id,
            name = accepted.plan.name,
            idea = accepted.plan.idea,
            status = status,
            plan = studioJson.parseToJsonElement(encodePlan(accepted.plan)) as JsonObject,
            source = source,
            provenance = provenance,
            proof = proofRecord(proof, accepted),
            decidedAt = if (status == LayoutStatus.CANDIDATE) null else nowIso()
        )
        layouts.write(layout)

        SavedCandidate(layout, removed)
    }

    /** 409 layout_limit when the folder holds the most it may and no design can be removed to make room. */
    fun requireRoom() {
        if (!room.hasRoom())
            throw limitReached()
    }

    /**
     * True when a new design can be stored (see [LayoutRoom.hasRoom]); the design stage asks it before it asks the
     * model.
     */
    fun hasRoom(): Boolean = room.hasRoom()

    /**
     * GET /api/layouts: the layouts made for [campaignId] when given, with [status] when given, newest first. A file
     * that cannot be read is listed with its problem.
     */
    fun list(campaignId: String?, status: LayoutStatus?): List<MadeLayoutView> = list(layouts.ids(), campaignId, status)

    /** [list] over the given [ids]: one whose file has gone since the ids were read is left out. */
    internal fun list(ids: List<String>, campaignId: String?, status: LayoutStatus?): List<MadeLayoutView> = ids
        .map { layouts.lookup(it) }
        .filter { found ->
            val layout = when (found) {
                is LayoutLookup.Found -> found.layout
                is LayoutLookup.Unreadable -> found.layout
                LayoutLookup.Missing -> return@filter false
            }

            // A file that tells nothing of its campaign or status is shown only when nothing was asked for.
            if (layout == null)
                campaignId == null && status == null
            else
                (campaignId == null || layout.provenance.campaignId == campaignId) && (status == null || layout.status == status)
        }
        .map(::view)
        .sortedWith(compareByDescending<MadeLayoutView> { it.createdAt }.thenBy { it.id })

    /**
     * The accepted layouts made for [brandId] as the catalog lists them beside the standard designs: a layout belongs
     * to the brand it was made for.
     */
    fun acceptedTemplates(brandId: String): List<TemplateInfo> = layouts.ids().mapNotNull { id ->
        (layouts.lookup(id) as? LayoutLookup.Found)
            ?.takeIf { it.layout.status == LayoutStatus.ACCEPTED && it.layout.provenance.brandId == brandId }
            ?.let {
                val family = it.accepted.plan.type.name.lowercase()

                TemplateInfo(
                    id = it.layout.id,
                    name = it.accepted.plan.name,
                    description = it.accepted.plan.idea,
                    categories = emptyList(),
                    source = TemplateSource.MADE,
                    provider = it.layout.provenance.provider,
                    model = it.layout.provenance.model,
                    family = family,
                    familyName = builtInTemplate(family)?.name
                )
            }
    }

    /**
     * Makes [layoutId] the design of [campaignId] and accepts it, in one step under the campaign's lock and then the
     * layouts lock (the order of [withLayoutChoice]); it does not call [accept], which takes the layouts lock itself.
     * The campaign is read again first: one whose template is no longer [expectedTemplateId], that the model no longer
     * designs, or that now marks the legal line required is [AdoptResult.CampaignChanged] and nothing is written. A
     * design that is gone, unreadable, of another brand or rejected is [AdoptResult.LayoutGone]. The other candidates
     * stay as they are.
     */
    internal suspend fun adoptForCampaign(
        campaignId: String,
        layoutId: String,
        expectedTemplateId: String
    ): AdoptResult =
        locks.withCampaignLock(campaignId) {
            locks.withCampaignLock(LAYOUTS_LOCK) {
                val current = campaigns.require(campaignId)

                if (
                    current.templateId != expectedTemplateId ||
                    current.designMode != DesignMode.AI ||
                    campaignViews.marksLegalRequired(current)
                )
                    return@withCampaignLock AdoptResult.CampaignChanged(current)

                val looked = withContext(Dispatchers.IO) { layouts.lookup(layoutId) }
                val found = looked as? LayoutLookup.Found ?: return@withCampaignLock AdoptResult.LayoutGone
                val layout = found.layout
                val unusable = layout.status == LayoutStatus.REJECTED || layout.provenance.brandId != current.brandId

                if (unusable)
                    return@withCampaignLock AdoptResult.LayoutGone

                if (layout.status != LayoutStatus.ACCEPTED)
                    layouts.write(layout.copy(status = LayoutStatus.ACCEPTED, decidedAt = nowIso()))

                val next = current.copy(templateId = layoutId, revision = current.revision + 1, updatedAt = nowIso())
                campaigns.write(next)

                AdoptResult.Adopted(current, next)
            }
        }

    /** POST .../accept: a candidate becomes usable. An accepted layout stays accepted; a rejected one is 409. */
    suspend fun accept(id: String): MadeLayoutView = decide(id) { layout ->
        when (layout.status) {
            LayoutStatus.CANDIDATE -> layout.copy(status = LayoutStatus.ACCEPTED, decidedAt = nowIso())
            LayoutStatus.ACCEPTED -> layout
            LayoutStatus.REJECTED -> throw conflict("conflict", "That layout was rejected. Make a new one.")
        }
    }

    /** POST .../reject: the layout is hidden and kept; 409 in_use when a campaign or one of its creatives uses it. */
    suspend fun reject(id: String): MadeLayoutView = decide(id) { layout ->
        if (layout.status == LayoutStatus.REJECTED)
            return@decide layout

        requireUnused(id)
        layout.copy(status = LayoutStatus.REJECTED, decidedAt = nowIso())
    }

    /** DELETE: the file goes; 409 in_use as for a reject. */
    suspend fun delete(id: String) = locks.withCampaignLock(LAYOUTS_LOCK) {
        if (layouts.lookup(id) == LayoutLookup.Missing)
            throw notFound("There is no such layout.")

        requireUnused(id)
        layouts.delete(id)
    }

    /**
     * The record a layout keeps of [proof], the proof of [accepted]: the numbers, the notes cleaned of any key, and the
     * digest of the template that was proved.
     */
    private fun proofRecord(proof: PlanProof, accepted: AcceptedPlan) = LayoutProofRecord(
        sizes = proof.sizes,
        locales = proof.locales,
        builds = proof.builds,
        dropped = proof.dropped,
        squeezed = proof.squeezed,
        notes = proof.notes.map(::clean).take(MAX_NOTES),
        templateDigest = templateDigest(accepted.template)
    )

    /**
     * Proves [layout], stored by an earlier version of the studio, again with the proof an imported plan gets
     * ([prove]), against the campaign and brand of its own provenance. A lookup is not a coroutine, so this waits for
     * the proof the way [StudioRenderContexts.forBrand] waits for a kit; the store lets one lookup of a design at a
     * time get here. Its plan first passes the key check an imported plan passes ([holdsKey]), and nothing is proved or
     * written for one that fails it. A campaign or brand that is gone, a proof that fails, and an engine that stops on
     * the design's own template (the proof says so in a fixed sentence) are the design's own failure: they say so in
     * the sentence of [staleLayoutProblem] and are kept while the file is as it is. A failure that is not the design's
     * (an unexpected exception) is not kept, and is asked again.
     */
    // Runs only on a Dispatchers.IO thread: every LayoutStore.lookup caller is a request handler or switches to IO
    // first; the proof itself runs on Default (prove).
    private fun reprove(layout: MadeLayout, accepted: AcceptedPlan): Reproof = runBlocking {
        val campaignId = layout.provenance.campaignId
        val brandId = layout.provenance.brandId

        try {
            when {
                !exists { campaigns.exists(campaignId) } -> return@runBlocking stale(
                    "the campaign it was made for no longer exists"
                )
                !exists { brands.exists(brandId) } -> return@runBlocking stale(
                    "the brand kit it was made for no longer exists"
                )
            }

            if (holdsKey(layout.plan.toString(), secretSource.secretValues()))
                return@runBlocking stale("its text holds something that looks like a secret key")

            val context = layoutContexts.layoutContext(campaignId)

            if (context.brandId != brandId)
                return@runBlocking stale("the campaign it was made for now belongs to another brand")

            val proof = prove(accepted, context)

            if (proof.passed)
                Reproof.Passed(proofRecord(proof, accepted))
            else
                stale(shortText(clean(proof.problems.first()), MAX_REPROOF_PROBLEM))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val shown = shortText(clean(e.message.orEmpty()), MAX_REPROOF_PROBLEM)
            stale(shown.ifBlank { "the campaign it was made for cannot be used" })
        } catch (e: Exception) {
            // Nothing of the exception's own message is told: it could name a file. The log has its class.
            serverLog.warn("A stored design could not be proved again: {}", e.javaClass.name)
            Reproof.Failed(problem = UNPROVED_SENTENCE, transient = true)
        }
    }

    private fun stale(problem: String) = Reproof.Failed(staleLayoutProblem(problem))

    /** [check] for an id that a file named: an id that is no plain name names nothing. */
    private fun exists(check: () -> Boolean): Boolean = try {
        check()
    } catch (_: UnsafePathException) {
        false
    }

    private fun limitReached() = conflict("layout_limit", LAYOUT_LIMIT_SENTENCE)

    private fun clean(text: String) = redactSecrets(text, secretSource.secretValues())

    private suspend fun decide(id: String, change: (MadeLayout) -> MadeLayout): MadeLayoutView =
        locks.withCampaignLock(LAYOUTS_LOCK) {
            val found = when (val looked = layouts.lookup(id)) {
                LayoutLookup.Missing -> throw notFound("There is no such layout.")
                is LayoutLookup.Unreadable -> throw unreadable(looked)
                is LayoutLookup.Found -> looked
            }

            val changed = change(found.layout)

            if (changed != found.layout)
                layouts.write(changed)

            view(layouts.lookup(id))
        }

    /** 409 in_use, naming the campaigns, when a campaign's layout is [id] or a creative of one was switched to it. */
    private fun requireUnused(id: String) {
        val users = campaigns.all().filter { campaign ->
            campaign.templateId == id || id in room.overriddenDesigns(campaign)
        }

        if (users.isEmpty())
            return

        throw conflict(
            "in_use",
            "In use by ${users.joinToString { it.name }}. Choose another layout there first.",
            detailsOf("campaignIds", users.map { it.id })
        )
    }

    private fun view(found: LayoutLookup): MadeLayoutView = when (found) {
        is LayoutLookup.Found -> viewOf(found.layout, found.accepted.plan.name, found.accepted.plan.idea, systemOf(found))
        // The id shown is the file's own: a copy kept under another name must not pass for the layout it was copied
        // from. Nothing is repeated whole from a file that cannot be used: its words are cut short, and its notes are
        // left out.
        is LayoutLookup.Unreadable -> found.layout?.let { unusable(it, found) }
            ?: MadeLayoutView(
                id = found.id,
                name = found.name ?: "A layout",
                idea = "",
                status = LayoutStatus.REJECTED,
                source = LayoutSource.FILE,
                provider = null,
                model = null,
                campaignId = "",
                createdAt = "",
                attempts = 0,
                proof = LayoutProofView(sizes = 0, notes = emptyList()),
                problem = found.problem
            )
        LayoutLookup.Missing -> throw notFound("There is no such layout.")
    }

    private fun unusable(layout: MadeLayout, found: LayoutLookup.Unreadable) = MadeLayoutView(
        id = found.id,
        name = found.name ?: "A layout",
        idea = shortText(layout.idea, MAX_SHOWN_IDEA),
        status = layout.status,
        source = layout.source,
        provider = layout.provenance.provider?.let { shortText(it, MAX_SHOWN_WORD) },
        model = layout.provenance.model?.let { shortText(it, MAX_SHOWN_WORD) },
        campaignId = shortText(layout.provenance.campaignId, MAX_SHOWN_WORD),
        createdAt = shortText(layout.provenance.createdAt, MAX_SHOWN_WORD),
        attempts = layout.provenance.attempts,
        proof = LayoutProofView(sizes = layout.proof.sizes, notes = emptyList()),
        problem = found.problem,
        path = layout.provenance.path?.let { shortText(it, MAX_SHOWN_WORD) },
        style = layout.provenance.style?.let { shortText(it, MAX_SHOWN_WORD) },
        density = layout.provenance.density?.let { shortText(it, MAX_SHOWN_WORD) },
        cast = layout.provenance.cast?.let { shortText(it, MAX_SHOWN_WORD) },
        castReason = layout.provenance.castReason?.let { shortText(it, MAX_SHOWN_IDEA) }
    )

    /**
     * The system of the design [found] as its own art direction says it, or null for a plan that has none. The ground is
     * read against the roles that are light in the brand's kit, as the cast read it; a brand that cannot be read leaves
     * only the surface light. Like [reprove], this waits for the kit, which is nearly always loaded already.
     */
    private fun systemOf(found: LayoutLookup.Found): LayoutSystemView? {
        if (found.accepted.plan.direction == null)
            return null

        val lightRoles = try {
            runBlocking { layoutContexts.lightRolesFor(found.layout.provenance.brandId) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            LIGHT_ROLES
        }

        return systemViewOf(found.accepted.plan, lightRoles)
    }

    private fun viewOf(layout: MadeLayout, name: String, idea: String, system: LayoutSystemView? = null) = MadeLayoutView(
        id = layout.id,
        name = name,
        idea = idea,
        status = layout.status,
        source = layout.source,
        provider = layout.provenance.provider,
        model = layout.provenance.model,
        campaignId = layout.provenance.campaignId,
        createdAt = layout.provenance.createdAt,
        attempts = layout.provenance.attempts,
        proof = LayoutProofView(layout.proof.sizes, layout.proof.notes),
        problem = null,
        path = layout.provenance.path,
        style = layout.provenance.style,
        density = layout.provenance.density,
        cast = layout.provenance.cast,
        castReason = layout.provenance.castReason,
        system = system,
        arrangementNote = layout.provenance.arrangementNote
    )
}
