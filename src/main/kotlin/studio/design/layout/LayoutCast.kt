package io.github.clacy44.creative.studio.design.layout

/**
 * The setting that says who chooses the systems of the candidates of a directed job: "model" (one short call casts the
 * request before any candidate is asked, and the studio checks the cast) or "studio" (the studio's own cells, the way back),
 * in any case. Absent or blank means model. Any other word means studio, so that a word that is not understood sends the job
 * the way it went before: a word that does not name a cast never adds the call. A cast is made only for a new request on the
 * directed path, and when the model's call fails or cannot be read the studio's own cells cast it.
 */
const val LAYOUT_CAST_SETTING = "LAYOUT_CAST"

/** Who chooses the systems of a job's candidates (see [LAYOUT_CAST_SETTING]). */
enum class LayoutCast { STUDIO, MODEL }

/**
 * The cast that [word] names, read as [LAYOUT_CAST_SETTING] says: model for no word and a blank one, studio for "studio" and
 * for one that is not known.
 */
fun layoutCastOf(word: String?): LayoutCast = when (word?.trim()?.lowercase()) {
    null, "", "model" -> LayoutCast.MODEL
    else -> LayoutCast.STUDIO
}
