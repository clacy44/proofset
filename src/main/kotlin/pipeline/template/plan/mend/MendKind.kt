package io.github.clacy44.creative.pipeline.template.plan.mend

/**
 * What kind of fault a correction mended; [LAW_NOTE] is no fault: it is what a law of an art direction left out or changed
 * when it expanded the direction.
 */
enum class MendKind {
    NAME,
    BUTTON_COLOR,
    DECOR_CROSSES_WORDS,
    DECOR_OVER_PICTURE,
    WINDOW_SIZE,
    WINDOW_CUT,
    WINDOW_MARGIN,
    FILL,
    ACCENT_FACE_DROPPED,
    BANNER_FAMILY,
    VARIETY,
    RIDER_SLID,
    RIDER_THINNED,
    RIDER_SHRUNK,
    RIDER_FADED,
    RIDER_REMOVED,
    SEAM_FLIPPED,
    SEAM_FLATTER,
    SEAM_STRAIGHT,
    DISC_TO_COLUMN,
    PANEL_FADED,
    PANEL_SLID,
    PANEL_REMOVED,
    LOGO_MOVED,
    BADGE_MOVED,
    BADGE_REMOVED,
    LAW_NOTE
}
