package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.template.plan.codec.jsonNestingExceeds
import io.github.clacy44.creative.pipeline.template.plan.codec.scanProblem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Reads the short JSON answers of the locator, the looker and the translator, whatever provider wrote them. */
internal object ShortAnswer {
    private const val MAX_LENGTH = 4_096
    private const val MAX_NESTING = 8

    /** The sentence of an answer that is too long, too deep or has a key given twice. */
    const val NOT_EXPECTED_FORM = "The answer was not the expected form."

    /**
     * Reads [text] as a JSON answer of at most [MAX_LENGTH] characters and [MAX_NESTING] levels, with no key given
     * twice, and hands it to [read]; otherwise the result is [unusable] with the sentence that says why not. Total.
     */
    fun <T> read(text: String, unusable: (sentence: String) -> T, read: (root: JsonElement) -> T): T {
        if (text.isBlank())
            return unusable("The answer was empty.")

        // A key given twice in one object: the JSON reader keeps the last, so the answer would be read differently from
        // how it was written.
        if (text.length > MAX_LENGTH || jsonNestingExceeds(text, MAX_NESTING) || scanProblem(text) != null)
            return unusable(NOT_EXPECTED_FORM)

        val root = try {
            Json.parseToJsonElement(text.trim())
        } catch (_: Exception) {
            return unusable("The answer was not JSON.")
        }

        return read(root)
    }
}
