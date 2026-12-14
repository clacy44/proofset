package io.github.clacy44.creative.pipeline.generate.photoroom

/**
 * One answer of Photoroom: its [outcome], the HTTP [status] when one came, the [image] (the bytes of the picture) on a
 * cut, the [codeWord] of a refusal when it gave one in letters and underscores only, the [uncertainty] score the
 * service reported (0 to 1, and -1 when it saw people), and how long the call took in [ms].
 */
class PhotoroomAnswer(
    val outcome: PhotoroomOutcome,
    val status: Int? = null,
    val image: ByteArray? = null,
    val codeWord: String? = null,
    val uncertainty: Double? = null,
    val ms: Long = 0
)
