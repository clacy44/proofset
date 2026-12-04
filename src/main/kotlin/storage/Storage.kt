package io.github.clacy44.creative.storage

import io.github.clacy44.creative.model.InvalidInputException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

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

    /** Where [key] lives, written for a person: a file path or an s3:// address. Used only in messages. */
    fun locationOf(key: String): String
}

/** Opens the storage that a --assets or --out value names: an s3://bucket/prefix address, or else a local folder. */
fun openStorage(location: String): Storage {
    if (location.startsWith(S3_SCHEME)) return openS3Storage(location)
    try {
        return LocalStorage(Path.of(location))
    } catch (e: InvalidPathException) {
        // A mistyped scheme such as "S3://bucket" is not a legal path on Windows; report it like any other bad location.
        val problem = "\"$location\" is not a folder path or s3://bucket/prefix: ${e.reason}"
        throw InvalidInputException("storage location", listOf(problem))
    }
}

/**
 * Storage in a local folder. Every key is checked to stay inside [root],
 * so a product id or campaign id can never reach a file outside the chosen folder.
 */
class LocalStorage(root: Path) : Storage {
    private val root: Path = root.toAbsolutePath().normalize()

    override fun exists(key: String) = Files.isRegularFile(pathFor(key))

    override fun read(key: String): ByteArray = Files.readAllBytes(pathFor(key))

    override fun write(key: String, bytes: ByteArray) {
        val path = pathFor(key)
        Files.createDirectories(path.parent)
        Files.write(path, bytes)
    }

    override fun locationOf(key: String): String = pathFor(key).toString()

    private fun pathFor(key: String): Path {
        require(key.isNotBlank()) { "storage key must not be blank" }
        require(!Path.of(key).isAbsolute) { "storage key \"$key\" must be relative" }
        val path = root.resolve(key).normalize()
        // "a/.." would name the folder itself, and on Windows a rooted key such as "/x" is not absolute but lands outside it.
        require(path != root && path.startsWith(root)) { "storage key \"$key\" is not inside the storage folder" }
        return path
    }
}
