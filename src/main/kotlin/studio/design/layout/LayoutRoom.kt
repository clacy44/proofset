package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.design.library.LAYOUTS_LOCK
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.job.JobRunner
import java.time.Instant
import java.time.format.DateTimeParseException

/** The most characters of a removed design's name that the sentence about it quotes. */
private const val MAX_REMOVED_NAME = 80

/** When a design was made, for ordering; a date that cannot be read counts as the oldest. */
internal fun createdInstant(iso: String): Instant = try {
    Instant.parse(iso)
} catch (_: DateTimeParseException) {
    Instant.MIN
}

/** A design that was removed to make room: its id, and its name as the plan gave it. */
class RemovedDesign(
    val id: String,
    val name: String
)

/**
 * The sentence that says [removed] was removed: told in the job of the production or of "New layout", and in the reply
 * of an import or a taking. It names the design even when it was made for another brand: the studio has one user and
 * every brand is that person's own, so no one sees a name they could not already see.
 */
fun removedSentence(removed: RemovedDesign): String {
    val name = shortText(removed.name, MAX_REMOVED_NAME)

    return "The oldest unused made design, $name, was removed to make room for a new one."
}

/**
 * The design to remove from [layouts] to make room, or null when none may go. In this order, the oldest first (then the
 * lowest id) within each group: a rejected design; a candidate that no campaign uses and that does not belong to a job
 * that is still running; an accepted design that no campaign uses and that does not belong to a job that is still
 * running (a running production may be about to adopt it). A design that [inUse] says is used is never chosen, a design
 * of a job that [running] says is running is never chosen unless it is rejected, and neither is one whose id is in
 * [keep]. [inUse] and [running] are asked only of the designs that come before the first that may go.
 */
internal fun chooseForRemoval(
    layouts: Collection<MadeLayout>,
    inUse: (MadeLayout) -> Boolean,
    running: (MadeLayout) -> Boolean,
    keep: Set<String> = emptySet()
): MadeLayout? {
    val oldestFirst = compareBy<MadeLayout>({ createdInstant(it.provenance.createdAt) }, { it.id })

    fun oldestThatMayGo(status: LayoutStatus): MadeLayout? = layouts
        .filter { it.status == status && it.id !in keep }
        .sortedWith(oldestFirst)
        .firstOrNull { !inUse(it) && (status == LayoutStatus.REJECTED || !running(it)) }

    return oldestThatMayGo(LayoutStatus.REJECTED)
        ?: oldestThatMayGo(LayoutStatus.CANDIDATE)
        ?: oldestThatMayGo(LayoutStatus.ACCEPTED)
}

/**
 * Makes room for a new made design: when the folder holds [MAX_MADE_LAYOUTS], it removes the one [chooseForRemoval]
 * picks. [hasRoom] is the check that asks, and [makeRoom] is the act.
 *
 * [makeRoom] must be called holding [LAYOUTS_LOCK], and that is why it is safe against a second writer and against an
 * adoption. Every write that makes a campaign or a creative name a made design (an adoption, a campaign saved, a
 * creative switched) holds [LAYOUTS_LOCK] too (withLayoutChoice), so what is read of the campaigns under the lock is
 * what stands until it is let go, and a design adopted a moment before is already named by its campaign. One write is
 * the exception: duplicating a campaign (CampaignRoutes) copies the creatives that were switched by hand under
 * [LAYOUTS_LOCK] only when the copy's own design is a made one. That is safe, because the source campaign still names
 * the design the copied creatives name, so the design is in use whatever the race. The count, the choice, the removal
 * and the write that follows are one step under that lock, so the count never passes the limit and no design is removed
 * twice. [makeRoom] takes no other lock (the stores it reads are not locked, and the job runner's own lock is held for
 * no longer than a read of one job's status), so it cannot wait for a lock that someone who holds [LAYOUTS_LOCK] waits
 * for: the campaign's lock is taken before [LAYOUTS_LOCK] by whoever takes both, never after it. Removing a design is
 * the layout store's delete ([layouts]), which is what DELETE of a design does: the mirror (S3) first, then the folder.
 */
internal class LayoutRoom(
    private val layouts: LayoutStore,
    private val campaigns: CampaignStore,
    private val documents: DocumentStore,
    private val jobRunner: JobRunner
) {
    /**
     * True when a new design can be stored: there is a place, or one design may be removed. It holds no lock and writes
     * nothing, so it is a question about this moment (used before a job is queued and before a request is answered);
     * the answer that counts is [makeRoom]'s, under the lock.
     */
    fun hasRoom(): Boolean = layouts.ids().let {
        it.size < MAX_MADE_LAYOUTS || choose(ids = it, keep = emptySet()) != null
    }

    /**
     * Removes designs until the folder holds fewer than [MAX_MADE_LAYOUTS] (one, when it holds exactly that many),
     * never one whose id is in [keep], and returns them in the order they were removed (none when there was room). Null
     * when none may be removed: the new design is refused. The caller holds [LAYOUTS_LOCK].
     */
    fun makeRoom(keep: Set<String> = emptySet()): List<RemovedDesign>? {
        val removed = mutableListOf<RemovedDesign>()
        var ids = layouts.ids()

        while (ids.size >= MAX_MADE_LAYOUTS) {
            val choice = choose(ids, keep + removed.map { it.id }) ?: return null
            layouts.delete(choice.id)

            removed += RemovedDesign(choice.id, choice.name)
            ids = layouts.ids()
        }

        return removed
    }

    /**
     * The designs that the creatives of [campaign] were switched to by hand (a creative whose origin says its template
     * was overridden): a design one of them uses is used. A creative that cannot be read says nothing of its design.
     */
    fun overriddenDesigns(campaign: Campaign): Set<String> = documents.keys(campaign.id).mapNotNull { key ->
        val origin = try {
            documents.read(campaign.id, key)?.origin
        } catch (_: Exception) {
            null
        }

        origin?.takeIf { it.templateOverridden }?.templateId
    }.toSet()

    private fun choose(ids: List<String>, keep: Set<String>): MadeLayout? {
        val layouts = ids.mapNotNull { this.layouts.peek(it) }
        if (layouts.isEmpty()) return null

        val campaigns by lazy { this.campaigns.all() }
        val named by lazy { campaigns.map { it.templateId }.toSet() }

        // Only an accepted design can be chosen for a creative by hand (templateFor), so the creatives are read only
        // when the choice reaches the accepted ones.
        val overridden by lazy { campaigns.flatMap { overriddenDesigns(it) }.toSet() }

        return chooseForRemoval(
            layouts = layouts,
            inUse = { it.id in named || (it.status == LayoutStatus.ACCEPTED && it.id in overridden) },
            running = { layout -> layout.provenance.jobId?.let(jobRunner::isActive) == true },
            keep = keep
        )
    }
}
