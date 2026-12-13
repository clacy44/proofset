package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea

/** What the words of a size sit on: a color of the brand, a photograph, or nothing settled. */
enum class TextGround {
    /** The words sit on the primary color. */
    PRIMARY,

    /** The words sit on the secondary color. */
    SECONDARY,

    /** The words sit on the accent color. */
    ACCENT,

    /** The words sit on the surface color. */
    SURFACE,

    /** The words sit on ink. */
    INK,

    /** The words sit on a tinted photograph. */
    PHOTO,

    /** The rules cannot say what is under the words. */
    UNKNOWN
}

private fun groundOfRole(role: Role): TextGround = when (role) {
    Role.PRIMARY -> TextGround.PRIMARY
    Role.SECONDARY -> TextGround.SECONDARY
    Role.ACCENT -> TextGround.ACCENT
    Role.SURFACE -> TextGround.SURFACE
    Role.INK -> TextGround.INK
}

/**
 * What lies under the text area of [layout], read as the rules read it (`underArea`): the color it names, photo when
 * the words sit on a tinted photograph (the rules answer with the layout's background there, and the same layout with
 * an untoned picture is a problem), unknown when the rules find a problem, and unknown as well when a device lies under
 * the words ([Under.Measured]): the rules then name only the ground below the device, and what the words are seen on is
 * measured on the built document.
 */
fun groundOf(layout: ShapeLayout): TextGround {
    val own = underArea("", "text area", layout, layout.text.area)
    val untoned = layout.picture?.let { layout.copy(picture = it.copy(tone = PictureTone.NONE)) }
    val bare = untoned?.let { underArea("", "text area", it, it.text.area) }

    return when (own) {
        is Under.Problem -> TextGround.UNKNOWN
        is Under.Measured -> TextGround.UNKNOWN
        is Under.Color -> if (bare is Under.Problem) TextGround.PHOTO else groundOfRole(own.role)
    }
}
