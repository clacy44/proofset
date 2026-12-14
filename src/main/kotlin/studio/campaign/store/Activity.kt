package io.github.clacy44.creative.studio.campaign.store

import java.time.Instant

/** The moment [text] names, or null when it is not an ISO-8601 instant. */
fun momentOf(text: String): Instant? = runCatching { Instant.parse(text) }.getOrNull()

/**
 * The time of a campaign's latest activity, written as the campaign record writes its own: the later of the record's
 * own [recordedAt] and the newest of [changes] (the moments its creatives were reviewed or approved and its exports
 * were made). The times are compared as moments, not as text, because instants are written with a varying number of
 * fraction digits. [recordedAt] is returned as it is when it is the latest, or when it cannot be read as a moment and
 * nothing in [changes] is later.
 */
fun latestActivity(recordedAt: String, changes: Collection<Instant>): String {
    val newest = changes.maxOrNull() ?: return recordedAt
    val recorded = momentOf(recordedAt)

    return if (recorded != null && recorded >= newest) recordedAt else newest.toString()
}
