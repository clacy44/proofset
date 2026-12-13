package io.github.clacy44.creative.studio.activity

import java.time.Instant
import java.time.format.DateTimeParseException

/** The moment [text] writes in ISO-8601, or null when there is none or it cannot be read. */
internal fun instantOrNull(text: String?): Instant? = try {
    text?.let(Instant::parse)
} catch (_: DateTimeParseException) {
    null
}
