package io.github.clacy44.creative.studio.campaign.store

import io.github.clacy44.creative.studio.activity.instantOrNull
import java.time.Instant

/**
 * The time of a campaign's latest activity, written as the campaign record writes its own: the later of the record's
 * own [recordedAt] and the newest of [changes] (the moments its creatives were reviewed or approved and its exports
 * were made). The times are compared as moments, not as text, because instants are written with a varying number of
 * fraction digits. When [changes] is empty, [recordedAt] is returned as it is. Otherwise [recordedAt] is returned as it is
 * when it can be read as a moment that is not earlier than the newest change, and in every other case (it is earlier,
 * or it cannot be read as a moment) the newest change is returned.
 */
fun latestActivity(recordedAt: String, changes: Collection<Instant>): String {
    val newest = changes.maxOrNull() ?: return recordedAt
    val recorded = instantOrNull(recordedAt)

    return if (recorded != null && recorded >= newest) recordedAt else newest.toString()
}
