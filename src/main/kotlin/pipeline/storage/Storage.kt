package io.github.clacy44.creative.pipeline.storage

/**
 * Where creatives and assets live, addressed by key: a relative path with forward slashes, such as
 * "citrus-sparkling-water/hero.png". S3, Azure Blob Storage and Dropbox all offer these three operations,
 * which is why there is no listing and no delete. Every operation throws IOException when the storage itself fails.
 */
interface Storage {
    /** True when something is stored under [key]. */
    fun exists(key: String): Boolean

    /** The bytes stored under [key]. */
    fun read(key: String): ByteArray

    /** Stores [bytes] under [key], replacing anything already there. */
    fun write(key: String, bytes: ByteArray)

    /** Where [key] lives, written for a person: for a local folder, the file path. Used only in messages. */
    fun locationOf(key: String): String
}
