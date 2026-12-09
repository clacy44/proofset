package io.github.clacy44.creative.studio.workspace

import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.time.Instant

private val random = SecureRandom()
private const val idAlphabet = "abcdefghijklmnopqrstuvwxyz0123456789"

/** A new identifier: [prefix], an underscore and twelve lowercase letters or digits ("ast_k2m9q4x1c8p7"). */
fun newId(prefix: String): String = prefix + "_" + CharArray(12) { idAlphabet[random.nextInt(idAlphabet.length)] }.concatToString()

/** The current time as ISO-8601 in UTC, for createdAt and updatedAt. */
fun nowIso(): String = Instant.now().toString()

/** The folders directly under [parent], in the order the file system lists them; none when [parent] is not a folder. */
fun childFolders(parent: Path): List<Path> {
    if (!Files.isDirectory(parent))
        return emptyList()

    return Files.list(parent).use { children -> children.filter { Files.isDirectory(it) }.toList() }
}

/**
 * The names of the folders directly under [parent] that hold a file called [record], sorted: the ids of the campaigns,
 * brands or assets that have one.
 */
fun foldersHolding(parent: Path, record: String): List<String> = childFolders(parent)
    .filter { Files.isRegularFile(it.resolve(record)) }
    .map { it.fileName.toString() }
    .sorted()
