package io.github.clacy44.creative.pipeline.format

import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.invalidInput
import io.github.clacy44.creative.pipeline.model.slugPattern
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val formatJson = Json { ignoreUnknownKeys = false }
private val sizeTokenPattern = Regex("(\\d{1,5})x(\\d{1,5})")

private val presets: List<Format> by lazy {
    val resource = Format::class.java.getResourceAsStream("/formats.json")
    val text = resource?.use { String(it.readAllBytes(), Charsets.UTF_8) }
        ?: error("formats.json is missing from the pipeline's resources")

    formatJson.decodeFromString(ListSerializer(Format.serializer()), text)
}

/** The seventeen presets of resources/formats.json, in table order. */
fun builtInFormats(): List<Format> = presets

/** What is wrong with [format], as sentences: id shape, name, and a size outside 16..4096 px. */
fun formatProblems(format: Format): List<String> = buildList {
    if (!slugPattern.matches(format.id)) {
        add("format id \"${format.id}\" must be lowercase letters and digits joined by single hyphens")
    }
    if (format.name.isBlank()) add("format \"${format.id}\" needs a name")
    if (format.width !in 16..4096 || format.height !in 16..4096) {
        add("format \"${format.id}\" must be 16 to 4096 px each way, but is ${format.width} x ${format.height}")
    }
}

/** The format a `<W>x<H>` token such as 600x300 stands for: group CUSTOM, id custom-600x300. */
fun customFormat(width: Int, height: Int): Format = Format(
    id = "custom-${width}x${height}",
    name = "Custom $width x $height",
    group = FormatGroup.CUSTOM,
    width = width,
    height = height,
    inDefaultSet = false
)

/**
 * Reads the user's own formats (the studio's workspace/formats.json: a JSON list of [Format]). A file that does not
 * exist gives none. Every format must be valid and in group CUSTOM, and ids must not repeat or reuse a preset's id.
 * Throws [InvalidInputException] listing every problem.
 */
fun loadCustomFormats(path: Path): List<Format> {
    val text = try {
        Files.readString(path)
    } catch (_: NoSuchFileException) {
        return emptyList()
    }

    val formats = try {
        formatJson.decodeFromString(ListSerializer(Format.serializer()), text)
    } catch (e: SerializationException) {
        throw InvalidInputException(
            "custom format list",
            listOf("not valid JSON: ${e.message?.lineSequence()?.first()}")
        )
    }

    val taken = builtInFormats().map { it.id }.toMutableSet()
    val problems = formats.flatMap { format ->
        val ownProblems = formatProblems(format)
        val notCustom = if (format.group != FormatGroup.CUSTOM) {
            "format \"${format.id}\" must be in group custom"
        } else {
            null
        }
        val repeated = if (!taken.add(format.id)) "format id \"${format.id}\" is already used" else null

        ownProblems + listOfNotNull(notCustom, repeated)
    }
    if (problems.isNotEmpty()) throw InvalidInputException("custom format list", problems)

    return formats
}

/**
 * The formats to produce. [flag] is a list the caller was given (null when absent): comma-separated ids from [all],
 * `<W>x<H>` tokens, or `all` for every one of [all]. With no flag the brand's own `formats` list is used, and with
 * neither, every format of [all] whose inDefaultSet is true. An unknown id or a malformed token throws
 * [InvalidInputException] naming it. Order follows the request; a repeated token is produced once.
 */
fun selectFormats(flag: String?, brand: Brand, all: List<Format> = builtInFormats()): List<Format> {
    val tokens = when {
        flag != null -> flag.split(",").map { it.trim() }
        brand.formats.isNotEmpty() -> brand.formats.map { it.trim() }
        else -> return all.filter { it.inDefaultSet }
    }
    if (tokens.distinct() == listOf("all")) return all // "all,all" is just all

    // Each problem is made with its field ("formats") and kind here, so the studio never has to read a sentence to say
    // what it is about.
    val problems = mutableListOf<InputProblem>()
    if ("all" in tokens) {
        val message = "all cannot be combined with other formats: use all alone, or list the formats you want"
        problems += InputProblem("formats", ProblemKind.INVALID, message)
    }

    val picked = tokens
        .withIndex()
        .filter { it.value != "all" }
        .mapNotNull { (index, token) ->
            val size = sizeTokenPattern.matchEntire(token)
            val found = when {
                size != null -> {
                    val custom = customFormat(size.groupValues[1].toInt(), size.groupValues[2].toInt())
                    problems += formatProblems(custom).map {
                        InputProblem(
                            field = "formats",
                            kind = ProblemKind.INVALID,
                            message = it,
                            index = index
                        )
                    }
                    custom
                }
                else -> all.firstOrNull { it.id == token }
            }

            if (found == null) {
                problems += InputProblem(
                    field = "formats",
                    kind = ProblemKind.UNKNOWN,
                    message = "unknown format \"$token\"; use a preset id, WIDTHxHEIGHT such as 600x300, or all",
                    index = index
                )
            }

            found
        }
    if (problems.isNotEmpty()) throw invalidInput("format list", problems.distinctBy { it.message })

    return picked.distinctBy { it.id }
}
