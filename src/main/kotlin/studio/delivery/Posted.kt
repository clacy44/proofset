package io.github.clacy44.creative.studio.delivery

/**
 * What a post came to, after its tries. [kind] is the last answer; [status] is its HTTP status, null when there was no
 * answer; [exception] is the simple class name of the failure that ended the call, and never its message (an HTTP client's
 * message names the host); [receipt] is the receiver's token when the answer carried one that is 1 to 128 of
 * [A-Za-z0-9._:-], else null (a receipt that is not a clean token still counts as delivered, and is not kept);
 * [tries] is how many posts were made; [limitSeconds] is the call limit of the client that made them. There is no reply
 * text in it: nothing of what a webhook says is kept but a receipt token.
 */
class Posted(
    val kind: PostKind,
    val status: Int?,
    val exception: String?,
    val receipt: String?,
    val tries: Int,
    val limitSeconds: Long
) {

    val outcome: PostOutcome get() = kind.outcome

    /** True when the delivery of the export stops after this answer. */
    val stops: Boolean get() = kind.stops

    override fun toString() = "Posted(kind=$kind, status=$status, tries=$tries)"
}
