package io.github.clacy44.creative.studio.render.preview

/** What a preview picture shows of the candidate, as the header X-Preview-Shows says it. */
enum class PreviewShows(val word: String) {
    /** The creative draws the candidate picture. */
    CANDIDATE("candidate"),

    /** The creative keeps a picture chosen for it alone, so the candidate is not in it. */
    OWN("own")
}

/** A preview drawn: the PNG, what it [shows] of the candidate and the milliseconds the service spent on it. */
class PreviewPng(
    val png: ByteArray,
    val shows: PreviewShows,
    val renderMs: Long
)
