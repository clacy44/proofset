package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.LayoutRoom
import io.github.clacy44.creative.studio.design.layout.RemovedDesign
import io.github.clacy44.creative.studio.design.layout.gateLayout
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.design.layout.overriddenDesigns
import io.github.clacy44.creative.studio.design.layout.removedSentence
import io.github.clacy44.creative.studio.design.library.LayoutReuse
import io.github.clacy44.creative.studio.design.model.ImportLayoutRequest
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProofView
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.model.MadeLayoutView
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.Reproof
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.design.store.templateDigest
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.model.TemplateInfo
import io.github.clacy44.creative.studio.model.TemplateSource
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.store.UnsafePathException
import io.github.clacy44.creative.studio.studioJson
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
    HttpStatusCode.UnprocessableEntity,
    "layout_refused",
    "This layout was refused.",
    detailsOf("problems", problems.take(MAX_SENTENCES))
)

/** The sentence for a stored design that could not be proved again just now, for a reason that is not the design's. */
private const val UNPROVED_SENTENCE = "the design could not be checked again just now; try again in a moment"

/**
 * The sentence for the folder that holds the most layouts it may when none of them can be removed to make room
 * (LayoutRoom.kt): the new design is refused only then, and these are the reasons a design is kept.
 */
internal const val LAYOUT_LIMIT_SENTENCE =
    "$MAX_MADE_LAYOUTS made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, " +
        "or cannot be read. Choose other layouts for those campaigns, or wait for those jobs to finish."

/**
 * The sentence for taking a design when the one design that could be removed to make room is the design being taken.
 */
internal const val ONLY_SOURCE_COULD_GO_SENTENCE = "The only made design that could be removed to make room is the one being taken."

private fun noTemplate(id: String) = badRequest("There is no template \"$id\".")

/**
 * What a person is told when a made layout is named for a campaign whose legal line is marked required (a made layout
 * is not proved for that).
 */
const val LAYOUT_LEGAL_REQUIRED_SENTENCE =
    "This layout cannot be used while the legal line is marked required. Choose one of the standard designs that come with the studio, or mark the legal line as not required."

/** 422 legal_required with [LAYOUT_LEGAL_REQUIRED_SENTENCE]. */
private fun legalRequiredLayout() = ApiException(
    HttpStatusCode.UnprocessableEntity,
    "legal_required",
    LAYOUT_LEGAL_REQUIRED_SENTENCE
)

/**
 * True when [c] marks the legal line required in any of its languages (the rule that refuses the making of a layout,
 * [LayoutContext.legalRequired]).
 */
fun StudioApp.marksLegalRequired(c: Campaign): Boolean = campaignViews.locales(c).any { c.copy[it]?.legalRequired == true }

/**
 * Runs [block] holding [LAYOUTS_LOCK] when [templateId] is a made layout's, and as it is otherwise. The caller already
 * holds the campaign's lock: the order is the campaign's lock, then this one (a reject or a delete takes this one
 * only), so that a layout cannot be rejected or deleted between the check that it is accepted and the write of a
 * campaign or a creative that names it.
 */
suspend fun <T> StudioApp.withLayoutChoice(templateId: String?, block: suspend () -> T): T =
    if (templateId != null && isMadeLayoutId(templateId)) workspace.withCampaignLock(LAYOUTS_LOCK) { block() } else block()

/**
 * The template for [id] for a campaign of [brandId]: one of the standard designs that ship, or a made layout of that
 * brand. A made layout of another brand is no template at all, the same 400 as an id that names nothing, so that
 * nothing says it exists elsewhere. A made layout is looked up afresh (its plan decoded, checked and compiled again,
 * and kept while its file is unchanged), so a file edited by hand is judged by the same rules as an answer. 400 for an
 * id that names nothing or a rejected layout; 409 not_accepted for a candidate unless [allowCandidate] (a preview may
 * show one); 422 for a file that can no longer be read.
 */
fun StudioApp.templateFor(id: String, brandId: String, allowCandidate: Boolean = false): Template {
    builtInTemplate(id)?.let { return it }
    return when (val found = layouts.lookup(id)) {
        LayoutLookup.Missing -> throw noTemplate(id)
        is LayoutLookup.Unreadable -> throw if (found.layout != null && found.layout.provenance.brandId != brandId) noTemplate(id) else unreadable(found)
        is LayoutLookup.Found -> if (found.layout.provenance.brandId != brandId) throw noTemplate(id) else when (found.layout.status) {
            LayoutStatus.ACCEPTED -> found.accepted.template
            LayoutStatus.CANDIDATE -> if (allowCandidate) found.accepted.template else throw conflict("not_accepted", "Use this layout first.")
            LayoutStatus.REJECTED -> throw noTemplate(id)
        }
    }
}

/**
 * [templateFor] for a layout that a person names for [c] (a rebuild, a preview, a production): the same refusals first,
 * so that a made layout of another brand is none, and then 422 legal_required for a made layout when [c] marks the
 * legal line required. Nothing is built before this answers.
 */
fun StudioApp.templateChosenFor(c: Campaign, id: String, allowCandidate: Boolean = false): Template {
    val template = templateFor(id, c.brandId, allowCandidate)
    if (isMadeLayoutId(id) && marksLegalRequired(c)) throw legalRequiredLayout()
    return template
}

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
class LayoutLibrary(private val app: StudioApp) {
    private val proofs = Semaphore(PROOFS_AT_ONCE)
    private val room = LayoutRoom(app)

    /** Taking an accepted design of another brand into a campaign (LayoutReuse.kt). */
    val reuse = LayoutReuse(app, this)

    init {
        // Every made design is looked up through the store, so the store is given the way to prove one again: nothing
        // that uses a design can miss it.
        app.layouts.reprover = ::reprove
    }

    /**
     * The record a layout keeps of [proof], the proof of [accepted]: the numbers, the notes cleaned of any key, and the
     * digest of the template that was proved.
     */
    private fun proofRecord(proof: PlanProof, accepted: AcceptedPlan) = LayoutProofRecord(
        proof.sizes,
        proof.locales,
        proof.builds,
        proof.dropped,
        proof.squeezed,
        proof.notes.map(::clean).take(MAX_NOTES),
        templateDigest(accepted.template)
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
                !exists { app.campaigns.exists(campaignId) } -> return@runBlocking stale(
                    "the campaign it was made for no longer exists"
                )
                !exists { app.brands.exists(brandId) } -> return@runBlocking stale(
                    "the brand kit it was made for no longer exists"
                )
            }
            if (holdsKey(layout.plan.toString(), app.secretValues())) return@runBlocking stale(
                "its text holds something that looks like a secret key"
            )
            val context = app.layoutContext(campaignId)
            if (context.brandId != brandId) return@runBlocking stale(
                "the campaign it was made for now belongs to another brand"
            )
            val proof = prove(accepted, context)
            if (proof.passed) Reproof.Passed(proofRecord(proof, accepted)) else stale(shortText(clean(proof.problems.first()), MAX_REPROOF_PROBLEM))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            stale(shortText(clean(e.message.orEmpty()), MAX_REPROOF_PROBLEM).ifBlank { "the campaign it was made for cannot be used" })
        } catch (e: Exception) {
            // Nothing of the exception's own message is told: it could name a file. The log has its class.
            serverLog.warn("A stored design could not be proved again: {}", e.javaClass.name)
            Reproof.Failed(UNPROVED_SENTENCE, transient = true)
        }
    }

    private fun stale(problem: String) = Reproof.Failed(staleLayoutProblem(problem))

    /** [check] for an id that a file named: an id that is no plain name names nothing. */
    private fun exists(check: () -> Boolean): Boolean = try {
        check()
    } catch (_: UnsafePathException) {
        false
    }

    /** Runs the proof of [accepted] against [context], at most two at once across the studio. */
    suspend fun prove(accepted: AcceptedPlan, context: LayoutContext): PlanProof {
        val proof = proofs.withPermit {
            withContext(Dispatchers.Default) { proveTemplate(accepted.template, context.proof) }
        }
        // The engine's own errors are for this log and for nobody else: no sentence a person reads quotes them.
        proof.engineErrors.forEach { serverLog.warn("The layout engine stopped while a layout was proved: {}", app.scrubPaths(clean(it))) }
        return proof
    }

    /**
     * POST .../layouts: the plan of [request] is gated and proved against the campaign, then saved as a candidate; a
     * refusal is a 422 with the sentences. When a stored design was removed to make room, the reply's proof notes say
     * so ([removedSentence]).
     */
    suspend fun import(campaignId: String, request: ImportLayoutRequest): MadeLayoutView = importPlan(
        campaignId,
        request.plan,
        null
    )

    /**
     * The path an imported plan takes: the key check, the written rules, and the proof against [campaignId]'s own
     * words, fonts, languages and sizes, then saved as a new design of that campaign. [from] is set when the plan is
     * that of an accepted design of another brand, taken into this campaign: the new design is then accepted, and its
     * provenance says which design it was taken from and keeps the writer's provider and model. [from] itself is never
     * the design removed to make room.
     */
    internal suspend fun importPlan(campaignId: String, plan: JsonObject, from: MadeLayout?): MadeLayoutView {
        val context = app.layoutContext(campaignId)
        requireRoom()
        val id = app.layouts.newId()
        val accepted = when (val gated = gateLayout(plan.toString(), id, app.secretValues())) {
            is PlanOk -> gated.value
            is PlanRefused -> throw layoutRefused(gated.problems.map(::clean))
        }
        val proof = prove(accepted, context)
        if (!proof.passed) throw layoutRefused(proof.problems.map(::clean))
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
        val saved = saveCandidate(id, accepted, proof, LayoutSource.FILE, provenance, status, setOfNotNull(from?.id)) ?: throw if (from != null && room.hasRoom()) conflict("layout_limit", ONLY_SOURCE_COULD_GO_SENTENCE) else limitReached()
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
    ): SavedCandidate? = app.workspace.withCampaignLock(LAYOUTS_LOCK) {
        val removed = room.makeRoom(keep) ?: return@withCampaignLock null
        val layout = MadeLayout(
            id = id, name = accepted.plan.name, idea = accepted.plan.idea, status = status,
            plan = studioJson.parseToJsonElement(encodePlan(accepted.plan)) as JsonObject, source = source, provenance = provenance,
            proof = proofRecord(proof, accepted), decidedAt = if (status == LayoutStatus.CANDIDATE) null else nowIso()
        )
        app.layouts.write(layout)
        SavedCandidate(layout, removed)
    }

    /** 409 layout_limit when the folder holds the most it may and no design can be removed to make room. */
    fun requireRoom() {
        if (!room.hasRoom()) throw limitReached()
    }

    /**
     * True when a new design can be stored (see [LayoutRoom.hasRoom]); the design stage asks it before it asks the
     * model.
     */
    fun hasRoom(): Boolean = room.hasRoom()

    private fun limitReached() = conflict("layout_limit", LAYOUT_LIMIT_SENTENCE)

    private fun clean(text: String) = redactSecrets(text, app.secretValues())

    /**
     * GET /api/layouts: the layouts made for [campaignId] when given, with [status] when given, newest first. A file
     * that cannot be read is listed with its problem.
     */
    fun list(campaignId: String?, status: LayoutStatus?): List<MadeLayoutView> = list(
        app.layouts.ids(),
        campaignId,
        status
    )

    /** [list] over the given [ids]: one whose file has gone since the ids were read is left out. */
    internal fun list(ids: List<String>, campaignId: String?, status: LayoutStatus?): List<MadeLayoutView> =
        ids.map { app.layouts.lookup(it) }.filter { found ->
            val layout = when (found) {
                is LayoutLookup.Found -> found.layout
                is LayoutLookup.Unreadable -> found.layout
                LayoutLookup.Missing -> return@filter false
            }
            // A file that tells nothing of its campaign or status is shown only when nothing was asked for.
            if (layout == null) campaignId == null && status == null
            else (campaignId == null || layout.provenance.campaignId == campaignId) && (status == null || layout.status == status)
        }.map(::view).sortedWith(compareByDescending<MadeLayoutView> { it.createdAt }.thenBy { it.id })

    /**
     * The accepted layouts made for [brandId] as the catalog lists them beside the standard designs: a layout belongs
     * to the brand it was made for.
     */
    fun acceptedTemplates(brandId: String): List<TemplateInfo> = app.layouts.ids().mapNotNull { id ->
        (app.layouts.lookup(id) as? LayoutLookup.Found)
            ?.takeIf { it.layout.status == LayoutStatus.ACCEPTED && it.layout.provenance.brandId == brandId }
            ?.let {
                val family = it.accepted.plan.type.name.lowercase()
                TemplateInfo(
                    it.layout.id,
                    it.accepted.plan.name,
                    it.accepted.plan.idea,
                    emptyList(),
                    TemplateSource.MADE,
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
        app.workspace.withCampaignLock(campaignId) {
            app.workspace.withCampaignLock(LAYOUTS_LOCK) {
                val current = app.campaigns.require(campaignId)
                if (current.templateId != expectedTemplateId || current.designMode != DesignMode.AI || app.marksLegalRequired(current)) {
                    return@withCampaignLock AdoptResult.CampaignChanged(current)
                }
                val found = withContext(Dispatchers.IO) { app.layouts.lookup(layoutId) } as? LayoutLookup.Found
                    ?: return@withCampaignLock AdoptResult.LayoutGone
                if (found.layout.status == LayoutStatus.REJECTED || found.layout.provenance.brandId != current.brandId) return@withCampaignLock AdoptResult.LayoutGone
                if (found.layout.status != LayoutStatus.ACCEPTED) app.layouts.write(
                    found.layout.copy(status = LayoutStatus.ACCEPTED, decidedAt = nowIso())
                )
                val next = current.copy(templateId = layoutId, revision = current.revision + 1, updatedAt = nowIso())
                app.campaigns.write(next)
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
        if (layout.status == LayoutStatus.REJECTED) return@decide layout
        requireUnused(id)
        layout.copy(status = LayoutStatus.REJECTED, decidedAt = nowIso())
    }

    /** DELETE: the file goes; 409 in_use as for a reject. */
    suspend fun delete(id: String) = app.workspace.withCampaignLock(LAYOUTS_LOCK) {
        if (app.layouts.lookup(id) == LayoutLookup.Missing) throw notFound("There is no such layout.")
        requireUnused(id)
        app.layouts.delete(id)
    }

    private suspend fun decide(id: String, change: (MadeLayout) -> MadeLayout): MadeLayoutView = app.workspace.withCampaignLock(LAYOUTS_LOCK) {
        val found = when (val looked = app.layouts.lookup(id)) {
            LayoutLookup.Missing -> throw notFound("There is no such layout.")
            is LayoutLookup.Unreadable -> throw unreadable(looked)
            is LayoutLookup.Found -> looked
        }
        val changed = change(found.layout)
        if (changed != found.layout) app.layouts.write(changed)
        view(app.layouts.lookup(id))
    }

    /** 409 in_use, naming the campaigns, when a campaign's layout is [id] or a creative of one was switched to it. */
    private fun requireUnused(id: String) {
        val users = app.campaigns.all().filter { c -> c.templateId == id || id in app.overriddenDesigns(c) }
        if (users.isEmpty()) return
        throw conflict(
            "in_use", "In use by ${users.joinToString { it.name }}. Choose another layout there first.",
            detailsOf("campaignIds", users.map { it.id })
        )
    }

    private fun view(found: LayoutLookup): MadeLayoutView = when (found) {
        is LayoutLookup.Found -> viewOf(found.layout, found.accepted.plan.name, found.accepted.plan.idea)
        // The id shown is the file's own: a copy kept under another name must not pass for the layout it was copied
        // from. Nothing is repeated whole from a file that cannot be used: its words are cut short, and its notes are
        // left out.
        is LayoutLookup.Unreadable -> found.layout?.let { unusable(it, found) }
            ?: MadeLayoutView(found.id, found.name ?: "A layout", "", LayoutStatus.REJECTED, LayoutSource.FILE, null, null, "", "", 0, LayoutProofView(0, emptyList()), found.problem)
        LayoutLookup.Missing -> throw notFound("There is no such layout.")
    }

    private fun unusable(layout: MadeLayout, found: LayoutLookup.Unreadable) = MadeLayoutView(
        found.id,
        found.name ?: "A layout",
        shortText(layout.idea, MAX_SHOWN_IDEA),
        layout.status,
        layout.source,
        layout.provenance.provider?.let { shortText(it, MAX_SHOWN_WORD) },
        layout.provenance.model?.let { shortText(it, MAX_SHOWN_WORD) },
        shortText(layout.provenance.campaignId, MAX_SHOWN_WORD),
        shortText(layout.provenance.createdAt, MAX_SHOWN_WORD),
        layout.provenance.attempts,
        LayoutProofView(layout.proof.sizes, emptyList()),
        found.problem
    )

    private fun viewOf(layout: MadeLayout, name: String, idea: String) = MadeLayoutView(
        layout.id,
        name,
        idea,
        layout.status,
        layout.source,
        layout.provenance.provider,
        layout.provenance.model,
        layout.provenance.campaignId,
        layout.provenance.createdAt,
        layout.provenance.attempts,
        LayoutProofView(layout.proof.sizes, layout.proof.notes),
        null
    )
}
