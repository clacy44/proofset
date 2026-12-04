package io.github.clacy44.creative.model

import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlinx.serialization.SerializationException

/**
 * Thrown when a brief or brand kit cannot be used. It carries every problem found, so the user can fix them all at once.
 * [source] is a short noun such as "brief" or "brand kit". The message is a heading followed by one indented line per
 * problem, for example "The brief is invalid:" then "  - message must not be blank, but is \" \"".
 */
class InvalidInputException(val source: String, val problems: List<String>) :
    Exception((listOf("The $source is invalid:") + problems.map { "  - $it" }).joinToString("\n"))

/**
 * Words a JSON syntax or shape error as one problem. Only the first line of the library's message is kept, because the
 * rest is advice about builder options and a dump of the input, which is noise to someone fixing a file.
 */
internal fun jsonProblem(e: SerializationException): String {
    val firstLine = e.message?.lineSequence()?.first() ?: return "not valid JSON"
    return "not valid JSON: $firstLine"
}

/**
 * Reads an input file as UTF-8 text. A file that is missing or cannot be read becomes an [InvalidInputException] for
 * [source], the same as any other bad input, so the user gets one kind of message for every problem with a file.
 */
internal fun readInputFile(source: String, file: Path): String =
    try {
        Files.readString(file)
    } catch (e: NoSuchFileException) {
        throw InvalidInputException(source, listOf("file not found: $file"))
    } catch (e: IOException) {
        throw InvalidInputException(source, listOf("cannot read $file: ${e.message}"))
    }
