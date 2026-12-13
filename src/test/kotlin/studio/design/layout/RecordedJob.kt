package io.github.clacy44.creative.studio.design.layout

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The name of a recorded file: the job, the candidate (0 is the cast) and the attempt. */
private val answerFileName = Regex("""^(.+)-(\d+)-(\d+)\.json$""")

/** Every recorded answer of one job: the cast (candidate 0), each candidate's compose and repair answers and its looks. */
internal class RecordedJob(
    val id: String,
    val answers: List<RecordedAnswer>
) {

    val provider: String = answers.first().provider
    val model: String = answers.first().model
    val cast: RecordedAnswer? = answers.firstOrNull { it.candidate == 0 && it.kind == "cast" }

    /** The look answers in the order of their candidates, which is the order the replay serves them in. */
    val looks: List<RecordedAnswer> = answers.filter { it.kind == "look" }.sortedBy { it.candidate }

    /** The candidates that were asked to compose, in order. */
    val candidates: List<Int> = answers.filter { it.kind == "compose" }.map { it.candidate }.distinct().sorted()

    /** The campaign's message, read from the cast request. */
    val message: String? = cast?.prompt?.let { Regex("message: \"([^\"]*)\"").find(it)?.groupValues?.get(1) }

    /** The candidate's first answer to its compose request: the one the replay serves. */
    fun first(candidate: Int): RecordedAnswer? = answers.firstOrNull { it.candidate == candidate && it.kind == "compose" && it.attempt == 1 }
}

/** Every job whose answers [workspace] holds, each with its answers, ordered by the time its cast was written. */
internal fun recordedJobs(workspace: Path): List<RecordedJob> {
    val folder = workspace.resolve("layouts/answers")

    if (!Files.isDirectory(folder))
        return emptyList()

    val files = Files.list(folder).use { paths -> paths.filter { answerFileName.matches(it.fileName.toString()) }.toList() }
    val byJob = files.groupBy { answerFileName.matchEntire(it.fileName.toString())!!.groupValues[1] }

    return byJob.map { (job, paths) ->
        val answers = paths.map { path ->
            val numbers = answerFileName.matchEntire(path.fileName.toString())!!.groupValues
            recordedAnswerOf(job, numbers[2].toInt(), numbers[3].toInt(), Json.parseToJsonElement(Files.readString(path)).jsonObject)
        }

        RecordedJob(job, answers.sortedWith(compareBy({ it.candidate }, { it.attempt })))
    }.sortedBy { Files.getLastModifiedTime(folder.resolve(it.id + "-0-1.json")) }
}

private fun recordedAnswerOf(job: String, candidate: Int, attempt: Int, file: JsonObject) = RecordedAnswer(
    job = job,
    candidate = candidate,
    attempt = attempt,
    provider = file.getValue("provider").jsonPrimitive.content,
    model = file.getValue("model").jsonPrimitive.content,
    kind = file.getValue("kind").jsonPrimitive.content,
    answer = file.getValue("answer").jsonPrimitive.content,
    outcome = file.getValue("outcome").jsonPrimitive.content,
    problems = file.getValue("problems").jsonArray.map { it.jsonPrimitive.content },
    prompt = file.getValue("userPrompt").jsonPrimitive.content,
    thinking = file["thinkingLevel"]?.jsonPrimitive?.content,
    fitted = file["fitted"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
    pictures = file["pictures"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
)
