package io.github.clacy44.creative.studio.delivery

/**
 * The answer to one post, as the rules of the delivery webhook tell them apart. [outcome] is what the creative is left as,
 * [stops] says the delivery of the export stops here (the answer may mean the creative was filed, or every later post
 * would be refused), [retries] says the same post is sent again (nothing reached the receiver, or the receiver asked for
 * it), and [word] is the outcome word of the log line.
 */
enum class PostKind(
    val outcome: PostOutcome,
    val stops: Boolean,
    val retries: Boolean,
    val word: String
) {

    /** A 200 and a JSON object whose receipt field is a non-empty string or true. */
    RECEIPT(PostOutcome.DELIVERED, stops = false, retries = false, word = "delivered"),

    /** No connection was made (unknown host, connection refused, no route). */
    UNREACHABLE(PostOutcome.FAILED, stops = false, retries = true, word = "not reached"),

    /** The call ran out of time after the request went out. */
    TIMED_OUT(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "timed out"),

    /** The connection was lost after the request went out. */
    NO_ANSWER(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "no answer"),

    /** The reply was larger than the 64 KB that is read. */
    OVERSIZED_REPLY(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "reply too large"),

    /** The body of the reply is only "Accepted": the scenario is off or did not answer in time. */
    ACCEPTED_ONLY(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "accepted only"),

    /** 401 or 403: the key was refused. */
    KEY_REFUSED(PostOutcome.FAILED, stops = true, retries = false, word = "key refused"),

    /** 5xx or 422: the receiver asks for another try. */
    SERVER_ERROR(PostOutcome.FAILED, stops = false, retries = true, word = "server error"),

    /** A 2xx with no receipt, or a 200 whose answer is no receipt: the scenario may have filed it. */
    NO_RECEIPT(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "no receipt"),

    /** 502, 504 or 524: a gateway that answers so may already have passed the request on. */
    GATEWAY_ERROR(PostOutcome.NOT_CONFIRMED, stops = true, retries = false, word = "gateway"),

    /**
     * Nothing was sent: the request could not be made, or the connection (the secure handshake, say) failed or timed out
     * before the request began to be written.
     */
    NOT_SENT(PostOutcome.FAILED, stops = true, retries = false, word = "not sent"),

    /** Any other status (a redirect, 400, 404, 410, 429, 202 ...). */
    OTHER_STATUS(PostOutcome.FAILED, stops = false, retries = false, word = "not delivered"),
}
