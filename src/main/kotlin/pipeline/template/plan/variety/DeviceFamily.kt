package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape

/**
 * The family a device belongs to for the signature: the words of one family look
 * alike at a glance, so two designs that draw different words of one family do not differ in that family.
 */
enum class DeviceFamily {
    /** Parallelograms and slanted bands: bandUp, bandDown, slantUp, slantDown, leanRight, leanLeft and chevrons. */
    BANDS,

    /** Triangles: the four corner words, triangle and triangleOutline. */
    TRIANGLES,

    /** Round surfaces: ellipse, circle and arch. */
    ROUNDS,

    /** Shapes that are only a line: ring, arcs, rectOutline, roundedOutline, bandUpOutline, bandDownOutline and rule. */
    LINES,

    /** Texture marks: dots, hatch, perforation, barcode, rays, cornerMarks and brush. */
    MARKS
}

/** The family of the panel word [shape]; null for a rect, a rounded rectangle and the four fades, which are no device. */
fun familyOf(shape: PanelShape): DeviceFamily? = when (shape) {
    PanelShape.BAND_UP,
    PanelShape.BAND_DOWN,
    PanelShape.SLANT_UP,
    PanelShape.SLANT_DOWN,
    PanelShape.LEAN_RIGHT,
    PanelShape.LEAN_LEFT,
    PanelShape.CHEVRONS -> DeviceFamily.BANDS
    PanelShape.CORNER_TOP_LEFT,
    PanelShape.CORNER_TOP_RIGHT,
    PanelShape.CORNER_BOTTOM_LEFT,
    PanelShape.CORNER_BOTTOM_RIGHT,
    PanelShape.TRIANGLE,
    PanelShape.TRIANGLE_OUTLINE -> DeviceFamily.TRIANGLES
    PanelShape.ELLIPSE,
    PanelShape.CIRCLE,
    PanelShape.ARCH -> DeviceFamily.ROUNDS
    PanelShape.RING,
    PanelShape.ARCS,
    PanelShape.RECT_OUTLINE,
    PanelShape.ROUNDED_OUTLINE,
    PanelShape.BAND_UP_OUTLINE,
    PanelShape.BAND_DOWN_OUTLINE,
    PanelShape.RULE -> DeviceFamily.LINES
    PanelShape.DOTS,
    PanelShape.HATCH,
    PanelShape.PERFORATION,
    PanelShape.BARCODE,
    PanelShape.RAYS,
    PanelShape.CORNER_MARKS,
    PanelShape.BRUSH -> DeviceFamily.MARKS
    PanelShape.RECT,
    PanelShape.ROUNDED,
    PanelShape.FADE_FROM_TOP,
    PanelShape.FADE_FROM_BOTTOM,
    PanelShape.FADE_FROM_LEFT,
    PanelShape.FADE_FROM_RIGHT -> null
}
