package io.github.clacy44.creative.pipeline.generate

/** The faults a look can name: a closed list of four, each with the word the model answers it by. */
enum class LookFault(val word: String) {
    OVER_PRODUCT("overProduct"),
    PICTURE_NOTCHED("pictureNotched"),
    SLIVER("sliver"),
    EMPTY_END("emptyEnd"),
}

/** The fault the model's [word] names, or null for a word that is not on the list (the case counts). */
fun lookFaultOf(word: String): LookFault? = LookFault.entries.firstOrNull { it.word == word }

/** One fault seen in one picture; [picture] counts from 1, in the order the pictures were sent. */
data class LookFinding(
    val picture: Int,
    val fault: LookFault
)

/**
 * What looking at the finished pictures of one design came to. Every case holds the call's own record, [facts], so that
 * the caller can report the call. No case holds a byte, a Base64 text, a path or an asset id of a picture, and none
 * holds a word of the model's own: what the model said is read into [LookFinding]s or into a sentence the studio wrote.
 * The cases are plain classes, so that no text form of one can print more than its name.
 */
sealed interface LookResult {
    val facts: LayoutCallFacts
}

/** The model saw none of the faults. */
class LookClean(override val facts: LayoutCallFacts = LayoutCallFacts()) : LookResult

/** The model named [findings], at least one, in the order it gave them and with none twice. */
class LookFound(
    val findings: List<LookFinding>,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LookResult

/**
 * The answer was malformed, cut off, empty, or named a fault or a picture that is not on the list; [sentence] says
 * which in one plain sentence.
 */
class LookUnusable(
    val sentence: String,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LookResult

/**
 * The call failed (nothing to look at, no reply, a status that is not 200 or 429, no answer in time); [sentence] says
 * so in one plain sentence.
 */
class LookFailed(
    val sentence: String,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LookResult

/** The provider answered HTTP 429, so the caller should send no more requests. */
class LookRateLimited(override val facts: LayoutCallFacts = LayoutCallFacts()) : LookResult

/**
 * The seam between the studio and any provider that looks at finished renders of a design for the faults of
 * [LookFault], so that a provider is one new file and tests need no network. [look] never throws (except to pass on the
 * cancellation of its coroutine): whatever goes wrong is a [LookResult].
 */
interface DesignLooker {
    /** Names the provider in events and files, for example "gemini". */
    val id: String

    /** The provider's model name. */
    val model: String

    /** How much the model thinks before it answers, as the provider names the level. */
    val thinkingLevel: String

    /**
     * Looks at [pictures] (PNG), one for each of [sizes] in the same order, each size a one-line name of the picture's
     * format and pixels, for example "Vertical story 1080x1920". Nothing but the pictures and the sizes goes to the
     * provider.
     */
    suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult
}
