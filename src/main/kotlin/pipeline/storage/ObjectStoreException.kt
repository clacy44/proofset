package io.github.clacy44.creative.pipeline.storage

import java.io.IOException

/**
 * Why an object store could not do what was asked. Each one has its own sentence, written in the store's
 * implementation.
 */
enum class StoreProblem {
    /** The bucket does not exist, or not under the name given. */
    NO_BUCKET,

    /** The bucket exists in another region than the one in use. */
    WRONG_REGION,

    /** The sign-in is missing, or it has expired. */
    SIGNED_OUT,

    /** No region is set. */
    NO_REGION,

    /** The sign-in is valid but may not do this. */
    DENIED,

    /** The store could not be reached: no network, or no answer in time. */
    OFFLINE,

    /** Anything else; the sentence says what the store answered. */
    OTHER,
}

/**
 * The store could not do what was asked. [message] is a sentence for a person and holds no account number, ARN or
 * request id: it is written by the store's implementation from the kind of failure, never copied from the store's own
 * text. There is no cause on purpose, because a cause's text would reach a log with a stack trace.
 */
class ObjectStoreException(
    val problem: StoreProblem,
    message: String
) : IOException(message)
