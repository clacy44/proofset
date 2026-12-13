package io.github.clacy44.creative.studio.design.layout

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the replay made of one candidate's first answer, and the studio's mends and notes on the way. */
internal class CandidateReport(
    val campaign: String,
    val candidate: Int,
    val cast: String,
    val saved: Boolean,
    val layoutId: String?,
    val name: String?,
    val stage: String?,
    val sentences: List<String>,
    val mends: List<String>,
    val notes: List<String>,
    val live: RecordedFirst?,
    val sheet: String?
) {

    /** True when the replay did what the live run's first answer did: the same decision and, for a refusal, the same sentences. */
    val sameAsLive: Boolean get() = live == null || (live.accepted == saved && (saved || live.sentences == sentences))

    /** How the replay differs from the live record, in words; empty when it does not. */
    fun differences(): List<String> {
        val recorded = live ?: return emptyList()

        if (recorded.accepted != saved)
            return listOf("live: first answer " + (if (recorded.accepted) "accepted" else "refused (${recorded.outcome})") + "; replay: " + (if (saved) "saved" else "refused at $stage"))

        if (saved || recorded.sentences == sentences)
            return emptyList()

        return recorded.sentences.filter { it !in sentences }.map { "only in the live record: $it" } +
            sentences.filter { it !in recorded.sentences }.map { "only in the replay: $it" }
    }

    /** The text of this candidate for report.txt. */
    fun text(): String = buildString {
        appendLine("candidate $candidate")
        appendLine("  cast: $cast")
        appendLine(if (saved) "  first answer: saved as $layoutId ($name)" else "  first answer: refused at the $stage stage")
        sentences.forEach { appendLine("    - $it") }

        if (mends.isNotEmpty())
            appendLine("  mends:")

        mends.forEach { appendLine("    - $it") }

        if (notes.isNotEmpty())
            appendLine("  notes:")

        notes.forEach { appendLine("    - $it") }
        sheet?.let { appendLine("  sheet: $it") }
    }

    /** The same for report.json. */
    fun json(): JsonObject = buildJsonObject {
        put("campaign", campaign)
        put("candidate", candidate)
        put("cast", cast)
        put("saved", saved)
        layoutId?.let { put("layoutId", it) }
        name?.let { put("name", it) }
        stage?.let { put("stage", it) }
        put("sentences", strings(sentences))
        put("mends", strings(mends))
        put("notes", strings(notes))
        sheet?.let { put("sheet", it) }
        live?.let {
            put("liveAccepted", it.accepted)
            put("liveOutcome", it.outcome)
            put("liveSentences", strings(it.sentences))
            put("sameAsLive", sameAsLive)
        }
    }
}

private fun strings(values: List<String>): JsonArray = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }
