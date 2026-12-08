package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.storage.Storage
import java.io.IOException

/**
 * Where a production's own files go: nowhere. The pipeline writes a report and a picture and a document for every
 * creative to its output; the studio keeps the documents in its stores and the facts of the run in the job, and nothing
 * reads those files, so they are not written (to the folder or to S3).
 */
object DiscardingStorage : Storage {
    override fun exists(key: String): Boolean = false

    override fun read(key: String): ByteArray = throw IOException(
        "The studio keeps no output files; there is nothing under \"$key\"."
    )

    override fun write(key: String, bytes: ByteArray) = Unit

    override fun locationOf(key: String): String = "(not kept) $key"
}
