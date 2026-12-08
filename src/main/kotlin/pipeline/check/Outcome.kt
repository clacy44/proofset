package io.github.clacy44.creative.pipeline.check

import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ordered: worst last, so the worst of several is their maximum. */
@Serializable
enum class Status {
    @SerialName("pass") PASS,
    @SerialName("info") INFO,
    @SerialName("notChecked") NOT_CHECKED,
    @SerialName("warning") WARNING,
    @SerialName("blocking") BLOCKING,
}

/** One finding about a creative: the check's name, how bad it is, and what to do about it. */
@Serializable
data class CheckOutcome(
    val check: String,
    val status: Status,
    val message: String, // an actionable sentence
    val layerId: String? = null,
    val measured: String? = null,
    val limit: String? = null
)

/** The worst status among [outcomes]; PASS when there are none. */
fun worst(outcomes: List<CheckOutcome>): Status = outcomes.maxOfOrNull { it.status } ?: Status.PASS

/**
 * This number with [decimals] decimal places and a point, whatever the machine's language: the form the checks'
 * sentences and measures give numbers in.
 */
internal fun Double.format(decimals: Int = 1): String = String.format(Locale.ROOT, "%.${decimals}f", this)
