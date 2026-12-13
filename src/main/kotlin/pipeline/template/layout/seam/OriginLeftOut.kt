package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Origin

/** Whether this dropped entry is a stroke that was moved to another corner ([STROKE_MOVED]): it is drawn, so it was not left out. */
internal fun DroppedSlot.isMovedStroke(): Boolean = reason.startsWith(STROKE_MOVED)

/**
 * The slots [this] build left out, by name: its list of what was dropped without the strokes that were moved to another corner ([STROKE_MOVED]), which are
 * drawn and not left out. A stroke that stands in another corner because the words moved is not a slot that changed.
 */
internal fun Origin.leftOut(): List<String> = dropped.filter { !it.isMovedStroke() }.map { it.slot }
