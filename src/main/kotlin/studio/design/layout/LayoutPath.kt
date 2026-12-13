package io.github.clacy44.creative.studio.design.layout

/**
 * The setting that says what a candidate of a job is asked for: "directed" (an art direction from every candidate,
 * whatever studio system its concept carries), "mixed" (an art direction from the first two candidates that carry no studio
 * system, a plan from the rest) or "plain" (a layout plan, as every job asked before the directed path became the
 * default), in any case. Absent or blank means directed. Any other word means plain, the way back, so that a word that is
 * not understood sends the job the way it went before: a word that does not name a path never starts the newer one. The
 * provider is a setting too, so both models can run any path by the same means.
 */
const val LAYOUT_PATH_SETTING = "LAYOUT_PATH"

/** What a job asks its candidates for (see [LAYOUT_PATH_SETTING]). */
enum class LayoutPath { PLAIN, MIXED, DIRECTED }

/**
 * The path that [word] names, read as [LAYOUT_PATH_SETTING] says: directed for no word and a blank one, plain for "plain" and
 * for one that is not known.
 */
fun layoutPathOf(word: String?): LayoutPath = when (word?.trim()?.lowercase()) {
    null, "", "directed" -> LayoutPath.DIRECTED
    "mixed" -> LayoutPath.MIXED
    else -> LayoutPath.PLAIN
}
