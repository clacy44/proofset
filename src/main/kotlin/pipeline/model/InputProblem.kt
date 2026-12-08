package io.github.clacy44.creative.pipeline.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What is wrong with one input value, in a form a page can act on without reading the sentence. */
// Sent to the page as `kind`; `TOO_MANY` is named only by the serializer.
@Suppress("unused")
@Serializable
enum class ProblemKind {
    @SerialName("blank") BLANK, // required text empty or whitespace; a required choice absent
    @SerialName("tooFew") TOO_FEW, // a list shorter than [InputProblem.limit]
    // a list longer than [InputProblem.limit] (no producer today; reserved for the set)
    @SerialName("tooMany") TOO_MANY,
    @SerialName("tooLong") TOO_LONG, // text longer than [InputProblem.limit] characters
    @SerialName("invalid") INVALID, // wrong shape: not an id, not a language tag, not #RRGGBB, not WxH
    @SerialName("reserved") RESERVED, // a Windows device name (con, aux, com1 ...) used as an id or locale
    @SerialName("duplicate") DUPLICATE, // the same id or value given twice
    @SerialName("unknown") UNKNOWN, // names something that does not exist (format, template, font, asset, placeholder)
}

/**
 * A validation sentence and its machine-readable twin. The producer of the sentence fills in the rest, so nothing ever
 * has to read [message] to learn what it was about. [field] names a field from the closed lists of the brief and the
 * brand kit; "" is the request as a whole.
 */
@Serializable
data class InputProblem(
    val field: String,
    val kind: ProblemKind,
    /** The existing sentence, byte for byte. */
    val message: String,
    /** A map key: a locale ("es-MX"), a logo variant ("primary"), a product id for media, a format id. */
    val key: String? = null,
    /** A list position: products[index], formats[index]. */
    val index: Int? = null,
    /** tooFew and tooMany: the bound; tooLong: the maximum length. */
    val limit: Int? = null,
    /** tooFew and tooMany: the count found; tooLong: the length found. */
    val actual: Int? = null
)

/** An [InvalidInputException] whose sentences are those of [issues], in order. */
fun invalidInput(source: String, issues: List<InputProblem>): InvalidInputException =
    InvalidInputException(source, issues.map { it.message }, issues)
