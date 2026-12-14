package io.github.clacy44.creative.pipeline.generate.photoroom

/** What came of one cut-out request to Photoroom; [word] is all a log line says of it. */
enum class PhotoroomOutcome(val word: String) {
    /** Photoroom answered 200 with a picture. */
    CUT("cut"),

    /** Photoroom answered 400: it refused the picture. */
    PICTURE_REFUSED("picture refused"),

    /** Photoroom answered 401: it does not know the key, or the account has no images left. */
    KEY_REFUSED("key refused"),

    /** Photoroom answered 402: the account has no images left. */
    NO_IMAGES_LEFT("no images left"),

    /** Photoroom answered 403 without saying why. */
    FORBIDDEN("forbidden"),

    /** Photoroom answered 429: it is limiting requests. */
    LIMITED("limited"),

    /** Photoroom answered with a status of 500 to 599. */
    SERVICE_FAILED("service failed"),

    /** Photoroom answered with a status this client does not know. */
    OTHER_STATUS("other status"),

    /** Photoroom did not answer within the limit of the call. */
    TIMED_OUT("timed out"),

    /** Photoroom could not be reached, so nothing was sent. */
    UNREACHABLE("unreachable"),

    /** The connection ended without an answer. */
    NO_ANSWER("no answer"),

    /** The answer was larger than the cap, so it was not read. */
    OVERSIZED("oversized")
}
