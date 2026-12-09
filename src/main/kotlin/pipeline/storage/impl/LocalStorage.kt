package io.github.clacy44.creative.pipeline.storage.impl

import io.github.clacy44.creative.pipeline.storage.Storage
import java.nio.file.Files
import java.nio.file.Path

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

        // "a/.." would name the folder itself, and on Windows a rooted key such as "/x" is not absolute but lands
        // outside it.
        require(path != root && path.startsWith(root)) { "storage key \"$key\" is not inside the storage folder" }

        return path
    }
}
