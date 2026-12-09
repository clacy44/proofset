package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * The most a located box may be: each coordinate is an integer from 0 to this, in thousandths of the photograph's side.
 */
const val SUBJECT_BOX_SCALE = 1000

/**
 * The smallest share, in percent, of the photograph's area a located box may take; a smaller one is not a product the
 * layout can be built around.
 */
private const val SUBJECT_MIN_PERCENT = 2

/**
 * The largest share, in percent, of the photograph's area a located box may take; a larger one is the whole photograph,
 * which locates nothing.
 */
private const val SUBJECT_MAX_PERCENT = 90

/**
 * The box of [ymin], [xmin], [ymax], [xmax] (the provider's box_2d, integers in thousandths of the photograph's height
 * and width) as fractions of the photograph, or null when it fails the checks: each number from 0 to
 * [SUBJECT_BOX_SCALE], [ymin] below [ymax], [xmin] below [xmax], and an area of at least [SUBJECT_MIN_PERCENT] and at
 * most [SUBJECT_MAX_PERCENT] percent of the photograph (both ends allowed). The area is counted in whole thousandths,
 * so no rounding decides a box at the limit.
 */
fun subjectBoxOf(ymin: Int, xmin: Int, ymax: Int, xmax: Int): Frac? {
    if (listOf(ymin, xmin, ymax, xmax).any { it !in 0..SUBJECT_BOX_SCALE })
        return null

    if (ymin >= ymax || xmin >= xmax)
        return null

    val area = (ymax - ymin).toLong() * (xmax - xmin)
    val whole = SUBJECT_BOX_SCALE.toLong() * SUBJECT_BOX_SCALE

    if (area * 100 < whole * SUBJECT_MIN_PERCENT || area * 100 > whole * SUBJECT_MAX_PERCENT)
        return null

    val scale = SUBJECT_BOX_SCALE.toDouble()
    return Frac(xmin / scale, ymin / scale, (xmax - xmin) / scale, (ymax - ymin) / scale)
}

/**
 * [element] as an Int when it is a JSON number written as an optional minus and digits only (no fraction, no exponent,
 * no string), else null.
 */
internal fun wholeNumber(element: JsonElement): Int? =
    (element as? JsonPrimitive)?.takeIf { !it.isString && wholeNumberText.matches(it.content) }?.intOrNull

private val wholeNumberText = Regex("-?(0|[1-9][0-9]{0,8})")

/**
 * What asking where the product is came to. Every case holds the call's own record, [facts] (as the layout writer's
 * reply does: the status word and the usage numbers as the provider sent them, every field null when it did not say),
 * so that the caller can report the call. No case holds a byte, a Base64 text, a path or an asset id of the photograph,
 * and no sentence says anything of it.
 */
sealed interface SubjectLocation {
    val facts: LayoutCallFacts
}

/**
 * The product is in the photograph, in [box] (fractions of its width and height, [Frac.x] and [Frac.y] the top left
 * corner); the box passed [subjectBoxOf].
 */
data class SubjectFound(
    val box: Frac,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : SubjectLocation

/** The model answered that the product is not clearly in the photograph. */
data class SubjectNotFound(override val facts: LayoutCallFacts = LayoutCallFacts()) : SubjectLocation

/**
 * The answer was malformed, cut off, empty, or its box failed [subjectBoxOf]; [sentence] says which in one plain
 * sentence.
 */
data class SubjectUnusable(
    val sentence: String,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : SubjectLocation

/**
 * The call failed (no reply, a status that is not 200 or 429, no answer in time, a name or description that holds a
 * key); [sentence] says so in one plain sentence.
 */
data class SubjectFailed(
    val sentence: String,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : SubjectLocation

/** The provider answered HTTP 429 (after the tries of the transport), so the caller should send no more requests. */
data class SubjectRateLimited(override val facts: LayoutCallFacts = LayoutCallFacts()) : SubjectLocation

/**
 * The seam between the studio and any provider that finds the product in a photograph, so that a provider is one new
 * file and tests need no network. [locate] never throws (except to pass on the cancellation of its coroutine): whatever
 * goes wrong is a [SubjectLocation].
 */
interface SubjectLocator {
    /** Names the provider in events and files, for example "gemini". */
    val id: String

    /** The provider's model name. */
    val model: String

    /**
     * How much the model thinks before it answers, as the provider names the level; null when the locator has no such
     * setting.
     */
    val thinkingLevel: String? get() = null

    /**
     * Finds the product called [name] and described by [description] in [photograph] (PNG bytes, sent as they are: not
     * scaled and not encoded again). A name or description that looks like a secret key is a [SubjectFailed] and
     * nothing is sent.
     */
    suspend fun locate(photograph: ByteArray, name: String, description: String): SubjectLocation
}
