package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.storage.redactAws
import java.nio.file.Path
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val drivePath = Regex("(?<![A-Za-z0-9])[A-Za-z]:[\\\\/][^\\s\"'<>|*?]*")
private val uncPath = Regex("(?<![A-Za-z0-9\\\\])\\\\\\\\[A-Za-z0-9_.$-]+\\\\[^\\s\"'<>|*?]*")
private val unixPath = Regex("(?<![\\w.:/\\\\-])/(?:home|Users|tmp|var|srv|etc|opt|mnt|root|usr)/[^\\s\"'<>|*?]*")

/**
 * THE one scrub for the folders of this machine. A message that is written for a person (an answer's error, a job's
 * event or failure, a reason kept in an export's record) may carry a path from a loader, the pipeline or an exception;
 * on the owner's machine that path holds a user name, and it would show on the studio's page. [hide] replaces the
 * folders the studio was started with (workspace, examples, web) and those of the machine it runs on (home, temporary
 * files) by a label, and then any other absolute path (a drive letter, or one of the usual top folders of a Unix
 * machine) by `"[path]"`. When the studio keeps its record in S3 ([awsErrors]), what AWS puts in its error texts (ARNs,
 * account numbers, request ids) is removed too, by [redactAws]; with no bucket the text is not touched for that. It
 * never fails and never lengthens a message beyond its labels.
 */
class MachinePaths(
    folders: List<Pair<Path, String>>,
    private val awsErrors: Boolean = false
) {

    private val known: List<Pair<Regex, String>> = folders
        .map { (folder, label) -> folder.toAbsolutePath().normalize().toString() to label }
        .filter { (absolute, _) -> absolute.length >= 4 }
        .sortedByDescending { (absolute, _) -> absolute.length }
        .flatMap { (absolute, label) ->
            val forms = listOf(absolute, absolute.replace('\\', '/'), absolute.replace('/', '\\')).distinct()

            forms.map { Regex(Regex.escape(it), RegexOption.IGNORE_CASE) to label }
        }

    /** [text] without the folders of this machine and, with [awsErrors], without the names in an AWS error. */
    fun hide(text: String): String {
        var hidden = if (awsErrors) redactAws(text) else text

        for ((form, label) in known)
            hidden = form.replace(hidden) { label }

        hidden = drivePath.replace(hidden, "[path]")
        hidden = uncPath.replace(hidden, "[path]")

        return unixPath.replace(hidden, "[path]")
    }

    /** [element] with every string in it passed through [hide]; keys and numbers stay. */
    fun hide(element: JsonElement): JsonElement = when (element) {
        is JsonPrimitive -> if (element.isString) JsonPrimitive(hide(element.content)) else element
        is JsonObject -> JsonObject(element.mapValues { hide(it.value) })
        is JsonArray -> JsonArray(element.map { hide(it) })
        JsonNull -> element
    }

    fun hide(element: JsonObject?): JsonObject? = element?.let { hide(it as JsonElement) as JsonObject }

    companion object {
        /**
         * The folders the studio was started with, and those of the machine it runs on. [workingCopy] is the folder the
         * workspace is really kept in when it is not [StudioConfig.workspace] (the working copy of a bucket), and
         * [awsErrors] says that the record is in S3.
         */
        fun of(
            config: StudioConfig,
            workingCopy: Path? = null,
            awsErrors: Boolean = false
        ): MachinePaths = MachinePaths(
            listOfNotNull(
                config.workspace to "[workspace]",
                workingCopy?.let { it to "[workspace]" },
                config.examples to "[examples]",
                config.web?.let { it to "[web]" },
                System.getProperty("user.home")?.let { Path.of(it) to "[home]" },
                System.getProperty("java.io.tmpdir")?.let { Path.of(it) to "[temp]" }
            ),
            awsErrors
        )
    }
}
