package io.github.clacy44.creative.studio.delivery

/** What a post came to for the creative (or the summary) it carried. */
enum class PostOutcome {
    /** A 200 that carried the receipt. */
    DELIVERED,

    /** Not delivered, and the receiver did not file it as far as the answer says. */
    FAILED,

    /** An answer, or none, that may mean the receiver filed it without a receipt. */
    NOT_CONFIRMED,
}
