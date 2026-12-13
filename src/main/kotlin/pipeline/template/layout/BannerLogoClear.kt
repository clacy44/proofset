package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box

/** The width, in px, from which a wide banner the plan wrote has room to stand its words beside its logo and to give its photograph a wider share. */
internal const val ROOMY_BANNER_WIDTH = 600

/**
 * Whether the words of this build clear the logo by the builder's own rule: the wide banner of a directed plan from [ROOMY_BANNER_WIDTH] px wide, whose words' columns
 * run to the frame's edge on the logo's side ([withWordsToLogoSide]).
 */
internal fun LayoutBuilder.wideWordsBesideLogo(): Boolean = roomyWritten() && aspectClassOf(format.width, format.height) == AspectClass.WIDE

/**
 * The part of [box], a column of the words of a wide banner from [ROOMY_BANNER_WIDTH] px wide, that is clear of the logo. The words stand beside the logo and its plate, on the
 * side of the logo they are on, as far from it as the logo's own reach and the gap the build keeps between a logo and words ([besideLogoOrNull]), whatever the logo's width, and
 * under it where no width is left beside it. The logo keeps the seat the plan gave it, so a column that lies over its width is moved beside it whatever its height:
 * the legal line, which is the last row of the frame, goes beside the logo with the words and does not stand alone under it. Null when no part has any room.
 */
internal fun LayoutBuilder.clearOfWideLogo(box: Box, logo: Box): Box? {
    val sideways = box.x < logo.x + logo.width && logo.x < box.x + box.width

    if (!sideways)
        return box

    return besideLogoOrNull(box, logo) ?: columnClearOfLogo(box, logo, LOGO_GAP * frame.u)
}
