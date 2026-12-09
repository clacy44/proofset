package io.github.clacy44.creative.pipeline.translate

import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import kotlin.time.Duration

/**
 * The text fields a campaign writes in each language. [key] is the name the studio's API and its campaign file give the
 * field; [limit] is the most characters one line of it may have (the lengths the brief form advises, which the layout
 * engine then fits); [lines] is how many lines the field may have.
 */
enum class CopyField(
    val key: String,
    val limit: Int,
    val lines: Int = 1
) {

    HEADLINE("headline", 40),
    EYEBROW("eyebrow", 26),
    SUBHEADLINE("subheadline", 80),
    CTA("cta", 18),
    LEGAL("legal", 120),
    BADGE("badge", 24, lines = 3)
}

/**
 * What a translator is asked. [source] holds the words to write from, in [sourceLocale], one entry for each field that
 * has words (a badge has one line
 * for each of its lines). [region] and [audience] say who the words are for, [tone] is the brand kit's voice and tone
 * as written there (blank when the kit says none), [namesToKeep] are brand and product names that must stay as they
 * are, and [wordsToAvoid] are words the brand kit prohibits in [targetLocale].
 */
data class TranslationRequest(
    val source: Map<CopyField, List<String>>,
    val sourceLocale: String,
    val targetLocale: String,
    val region: String,
    val audience: String,
    val tone: String,
    val namesToKeep: List<String>,
    val wordsToAvoid: List<String>
)

/**
 * What came of one field: the [lines] a model wrote that passed every check, or the [FieldOutcome.Failed.problem] that
 * says why they were left out.
 */
sealed interface FieldOutcome {
    /** The words of one field that passed the checks: one line, or the lines of a badge. */
    data class Written(val lines: List<String>) : FieldOutcome

    /** A field that failed a check: nothing of it is kept, and [problem] says why in one plain sentence. */
    data class Failed(val problem: String) : FieldOutcome
}

/**
 * What asking a translator came to. Every case holds what was measured: [elapsed] is the time the call took, and
 * [facts] holds the usage counts as the provider sent them (a count it did not send is null; none is computed).
 */
sealed interface TranslationResult {
    val elapsed: Duration
    val facts: LayoutCallFacts

    /**
     * The model wrote the words; [fields] has one outcome for each field that was asked for, in the order of
     * [CopyField].
     */
    data class Written(
        val fields: Map<CopyField, FieldOutcome>,
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult

    /**
     * The model would not write these words; [reason] is its own short sentence, as one line with its links removed, or
     * null when it gave none.
     */
    data class Declined(
        val reason: String?,
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult

    /** The answer was cut off, empty, not JSON, or not in the shape that was asked for; [sentence] says which. */
    data class Unusable(
        val sentence: String,
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult

    /** The provider answered HTTP 429, so the account is limited and nothing more is sent. */
    data class RateLimited(
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult

    /** The provider did not answer within [limit]. */
    data class TimedOut(
        val limit: Duration,
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult

    /**
     * The call failed (no reply, a status that is not 200 or 429); [sentence] is the provider's status line, never its
     * own text.
     */
    data class Failed(
        val sentence: String,
        override val elapsed: Duration,
        override val facts: LayoutCallFacts = LayoutCallFacts()
    ) : TranslationResult
}

/**
 * The seam between the studio and any provider that writes a campaign's words in another language, so a provider is one
 * new file and tests need no network. [translate] never throws (except to pass on the cancellation of its coroutine):
 * whatever goes wrong is a [TranslationResult].
 */
interface Translator {
    /** Names the provider in events and files, for example "gemini". */
    val id: String

    /** The provider's model name. */
    val model: String

    /**
     * How much the model thinks before it answers, as the provider names the level; null when the translator has no
     * such setting.
     */
    val thinkingLevel: String? get() = null

    /**
     * Writes the fields of [request] in its target language, as a native writer of the market would, and checks each
     * one.
     */
    suspend fun translate(request: TranslationRequest): TranslationResult
}
