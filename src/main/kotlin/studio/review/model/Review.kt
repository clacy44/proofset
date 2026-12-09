package io.github.clacy44.creative.studio.review.model

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.review.Sealed
import io.github.clacy44.creative.studio.review.StaleReason
import io.github.clacy44.creative.studio.review.countsFor
import kotlinx.serialization.Serializable

/**
 * The result of reviewing one creative. It records what it was made for: the document's [revision], the sha256 of the
 * saved document's bytes ([documentHash]) and the brand kit ([brandInstance] and [brandRevision]). It counts only while
 * all of them still match (see [countsFor]); a result stored without them
 * counts for nothing.
 */
@Serializable
data class ReviewResult(
    val key: String,
    override val revision: Long,
    val reviewedAt: String,
    val worst: Status,
    val outcomes: List<CheckOutcome>,
    override val documentHash: String? = null,
    override val brandRevision: Long? = null,
    override val brandInstance: String? = null,
    /**
     * Set when the result is read, never stored: true when the creative or its brand kit has changed since, so this
     * result no longer counts.
     */
    val stale: Boolean = false,
    /** Set with [stale]: the creative wins when both changed. */
    val staleReason: StaleReason? = null,
    /**
     * Set when the result is read, never stored: the creative's approval, present only when it exists and counts for
     * the creative as it is now.
     */
    val approval: ApprovalSummary? = null
) : Sealed

/** What a screen shows of an approval: which revision, when, and the note (absent when there is none). */
@Serializable
data class ApprovalSummary(
    val revision: Long,
    val approvedAt: String,
    val note: String? = null
)

/**
 * An approval records what it was given for, as a review does. One that no longer matches the creative is "stale":
 * shown, not counted.
 */
@Serializable
data class Approval(
    val key: String,
    override val revision: Long,
    val approvedAt: String,
    val note: String = "",
    override val documentHash: String? = null,
    override val brandRevision: Long? = null,
    override val brandInstance: String? = null
) : Sealed
