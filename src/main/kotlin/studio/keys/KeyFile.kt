package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import io.github.clacy44.creative.studio.workspace.replaceFile
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.random.Random

/**
 * The settings file cannot be read or written; [notText] says it is not plain UTF-8 text, and [reason] names the kind
 * of failure (never its message, which may quote what was being written).
 */
class KeyFileException(
    val notText: Boolean,
    val reason: String
) : Exception(if (notText) "the settings file is not UTF-8 text" else "the settings file could not be written")

/** The most bytes a settings file may have for the studio to change it. */
private const val MAX_FILE_BYTES = 1024 * 1024

/**
 * One line of the file: its [text] and the [ending] that followed it (empty for a last line the file does not end with
 * a line break after).
 */
private class FileLine(
    val text: String,
    val ending: String
)

private val lineBreak = Regex("\r\n|\n|\r")

/** [text] as its lines with their endings, split where `String.lines()` (the reader's) splits. */
private fun linesOf(text: String): List<FileLine> {
    val lines = ArrayList<FileLine>()
    var start = 0

    for (match in lineBreak.findAll(text)) {
        lines += FileLine(text.substring(start, match.range.first), match.value)
        start = match.range.last + 1
    }

    if (start < text.length)
        lines += FileLine(text = text.substring(start), ending = "")

    return lines
}

/**
 * True when the reader ([readEnvFile]) takes [line] as a setting called [name]: the same four tests in the same order,
 * so the writer never claims a line the reader cannot see.
 */
private fun setsName(line: String, name: String): Boolean {
    val trimmed = line.trim()

    return trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.contains("=") && trimmed.substringBefore("=").trim() == name
}

/** The line break the file uses: a carriage return and a line feed when any line ends with them, else a line feed. */
private fun breakOf(lines: List<FileLine>): String = if (lines.any { it.ending == "\r\n" }) "\r\n" else "\n"

/**
 * The text of [lines] with [name] set to [value] (every line that sets it dropped, one line for it put where the first
 * was, or at the end when there was none) or, for a null [value], with every line that sets it dropped. Every other
 * line keeps its text and its ending.
 */
private fun settingChanged(lines: List<FileLine>, name: String, value: String?): String {
    val out = StringBuilder()
    var placed = false

    for (line in lines) {
        when {
            !setsName(line.text, name) -> out.append(line.text).append(line.ending)
            value != null && !placed -> {
                out.append(name).append('=').append(value).append(line.ending)
                placed = true
            }
        }
    }

    if (value != null && !placed) {
        val ending = breakOf(lines)

        if (out.isNotEmpty() && out.last() != '\n' && out.last() != '\r')
            out.append(ending)

        out.append(name).append('=').append(value).append(ending)
    }

    return out.toString()
}

/**
 * The settings file the studio reads at start (the desktop app's `.env` in its data folder, or the development
 * server's) and the one place that changes it, a line at a time: every line that sets the name is replaced or removed
 * and every other line keeps its bytes. A change is written to a temporary file beside it, read back with [readEnvFile]
 * and compared, then moved over the file, so the file is whole before and after. [move] puts the temporary file in
 * place; tests replace it to see a move fail.
 */
class KeyFile(
    path: Path,
    private val move: (from: Path, to: Path) -> Unit = ::replaceFile
) {

    /** The file, as an absolute and normalized path. */
    val path: Path = path.toAbsolutePath().normalize()

    /** What the file sets, as the start reads it (nothing when it does not exist). */
    fun read(): Map<String, String> = readEnvFile(path)

    /**
     * Sets [name] to [value], or removes it when [value] is null; true when the file changed. Throws [KeyFileException]
     * when the file is not plain UTF-8 text (and is left as it was) or cannot be written.
     */
    @Synchronized
    fun write(name: String, value: String?): Boolean {
        val text = currentText()
        val updated = settingChanged(linesOf(text), name, value)

        if (updated == text)
            return false

        replaceWith(name, value, updated.toByteArray(Charsets.UTF_8))

        return true
    }

    /** Removes the temporary files an interrupted write left beside the file; a file that cannot be removed is left. */
    fun removeStaleTemps() {
        val folder = path.parent?.takeIf { Files.isDirectory(it) } ?: return

        val stale = Regex(Regex.escape(path.fileName.toString()) + "\\.[0-9a-f]{8}\\.tmp")
        runCatching {
            Files.newDirectoryStream(folder).use { entries ->
                entries
                    .filter { stale.matches(it.fileName.toString()) }
                    .forEach { runCatching { Files.deleteIfExists(it) } }
            }
        }
    }

    /**
     * The file's text, empty when there is no file; a file that is not plain UTF-8 text of a size the studio changes is
     * a [KeyFileException].
     */
    private fun currentText(): String {
        if (!Files.exists(path))
            return ""

        val bytes = try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE_BYTES)
                throw KeyFileException(notText = true, reason = "NotPlainFile")

            Files.readAllBytes(path)
        } catch (e: KeyFileException) {
            throw e
        } catch (e: Exception) {
            throw KeyFileException(notText = false, reason = e.javaClass.simpleName)
        }

        val decoder = Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        val text = try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            throw KeyFileException(notText = true, reason = "NotUtf8")
        }

        if (text.contains('\u0000'))
            throw KeyFileException(notText = true, reason = "NulCharacter")

        return text
    }

    /**
     * Writes [bytes] to a temporary file, reads it back and compares it with the file as it should be, moves it over
     * the file and always removes the temporary file.
     */
    private fun replaceWith(name: String, value: String?, bytes: ByteArray) {
        val suffix = Random.nextInt().toUInt().toString(16).padStart(8, '0')
        val temp = path.resolveSibling(path.fileName.toString() + "." + suffix + ".tmp")

        try {
            Files.createDirectories(path.parent)
            createPrivate(temp)
            Files.write(temp, bytes)

            val onDisk = readEnvFile(path)
            val expected = if (value == null) onDisk - name else onDisk + (name to value)

            if (readEnvFile(temp) != expected)
                throw KeyFileException(notText = false, reason = "ReadBackDiffers")

            move(temp, path)
        } catch (e: KeyFileException) {
            throw e
        } catch (e: Exception) {
            throw KeyFileException(notText = false, reason = e.javaClass.simpleName)
        } finally {
            runCatching { Files.deleteIfExists(temp) }
        }
    }

    /**
     * Creates [temp] with the permissions of the file (or owner-only for a new file) where the file system has POSIX
     * permissions.
     */
    private fun createPrivate(temp: Path) {
        if ("posix" !in temp.fileSystem.supportedFileAttributeViews()) {
            Files.createFile(temp)
            return
        }

        val permissions = if (Files.exists(path)) {
            Files.getPosixFilePermissions(path)
        } else {
            PosixFilePermissions.fromString("rw-------")
        }

        Files.createFile(temp, PosixFilePermissions.asFileAttribute(permissions))
    }
}
