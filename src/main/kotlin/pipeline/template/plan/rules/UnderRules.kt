package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.holdsInSolidHalf
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isFade
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/** What an area sits on: the color of the topmost thing under it, or why that cannot be settled. */
internal sealed interface Under {
    open class Color(val role: Role) : Under

    /**
     * A ground with a device lying on it (a line, ring, arcs, band, circle and the like, or a plain panel that is
     * see-through): [role] is the nominal ground, what the next element down gives, and the words take their color from
     * it. Whether they can be read is decided on the built document, at every size (WordsGround.kt), not in cells.
     * It is a color to every rule that asks for one.
     */
    class Measured(role: Role) : Color(role)

    class Problem(val sentence: String) : Under
}

/**
 * What is under [area] of [layout]: the elements in drawing order are the background, the panels below the picture, the
 * picture and the panels over it, and the topmost one that touches the area decides. It must contain the whole area, be
 * the background or an opaque plain (rect or rounded) panel, and not be the secondary color, which has no text color
 * of its own. [what] names the area in a sentence. A device that touches the area is looked through: the element below
 * it decides, and the answer is then [Under.Measured].
 */
internal fun underArea(where: String, what: String, layout: ShapeLayout, area: Area): Under {
    val at = "$where $what"
    val over = layout.panels
        .withIndex()
        .filter { it.value.overPicture }
        .reversed()
    val below = layout.panels
        .withIndex()
        .filter { !it.value.overPicture }
        .reversed()
    var measured = false

    for ((index, value) in over) {
        if (value.isDeviceOn(area)) {
            measured = true
            continue
        }

        val covering = panelUnder(
            at = at,
            number = index + 1,
            panel = value,
            area = area
        )

        if (covering != null)
            return covering.measuredIf(measured)
    }

    layout.picture?.let { picture ->
        // A tinted photograph is laid under the layout's background color, so words on it sit on that color, as on
        // the background itself (PlanTint.kt holds them to a contrast that survives any photograph).
        val tinted = picture.tone == PictureTone.TINTED && layout.background != Role.SECONDARY

        if (picture.area.shares(area) && tinted)
            return Under.Color(layout.background).measuredIf(measured)

        if (picture.area.shares(area))
            return Under.Problem("$at: it sits on the picture; move it, or put an opaque panel over the picture behind it")
    }

    for ((index, value) in below) {
        if (value.isDeviceOn(area)) {
            measured = true
            continue
        }

        val covering = panelUnder(
            at = at,
            number = index + 1,
            panel = value,
            area = area
        )

        if (covering != null)
            return covering.measuredIf(measured)
    }

    if (layout.background == Role.SECONDARY)
        return Under.Problem("$at: the background behind it is secondary, which has no text color; use primary, accent, surface or ink")

    return Under.Color(layout.background).measuredIf(measured)
}

/** [this] as [Under.Measured] when a device was looked through to reach it; a problem stays a problem. */
private fun Under.measuredIf(measured: Boolean): Under = if (measured && this is Under.Color) Under.Measured(role) else this

/**
 * Whether [this] is a device lying where [area] is: a panel that touches it and is neither a texture mark nor a fade,
 * and is not a plain (rect or rounded) panel at full opacity. The words may lie over a device; the built document
 * decides whether they can be read there.
 */
private fun Panel.isDeviceOn(area: Area): Boolean {
    if (shape.isMark || shape.isFade || !this.area.shares(area))
        return false

    return (shape != PanelShape.RECT && shape != PanelShape.ROUNDED) || opacity != MAX_OPACITY
}

/**
 * The answer when [panel] touches [area] and is not a device; null when it does not and the next element down decides.
 * A fade is solid enough for words only in its solid half.
 */
private fun panelUnder(at: String, number: Int, panel: Panel, area: Area): Under? {
    // A texture mark is never what the words sit on: the studio draws only the marks that keep off them
    // (MarkShapes.kt).
    if (panel.shape.isMark || !panel.area.shares(area))
        return null

    val covers =
        panel.area.x <= area.x &&
        panel.area.y <= area.y &&
        panel.area.x + panel.area.w >= area.x + area.w &&
        panel.area.y + panel.area.h >= area.y + area.h

    return when {
        !covers ->
            Under.Problem(
                "$at: panel $number crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"
            )
        panel.opacity != MAX_OPACITY ->
            Under.Problem("$at: panel $number behind it is see-through; use opacity $MAX_OPACITY there")
        panel.color == Role.SECONDARY ->
            Under.Problem(
                "$at: panel $number behind it is secondary, which has no text color; use primary, accent, surface or ink"
            )
        !panel.holdsInSolidHalf(area) ->
            Under.Problem(
                "$at: it sits on the fading half of panel $number; keep it in the half nearest the fade's solid edge, or make the fade larger"
            )
        else -> Under.Color(panel.color)
    }
}

internal fun underProblems(where: String, layout: ShapeLayout): List<String> = buildList {
    val text = underArea(
        where = where,
        what = "text area",
        layout = layout,
        area = layout.text.area
    )

    if (text is Under.Problem)
        add(text.sentence)

    val legal = underArea(
        where = where,
        what = "legal area",
        layout = layout,
        area = layout.legal.area
    )

    if (legal is Under.Problem)
        add(legal.sentence)

    val buttonArea = layout.button.area
    val straddle = layout.button.straddle

    // A straddling button sits half on the picture: what it is measured on is the ground beside the picture, so the
    // picture and the shapes that are only decoration (they lie round the picture) are left out of the layout it is
    // judged in.
    val button = when {
        buttonArea == null -> text
        straddle ->
            underArea(
                where = where,
                what = "button area",
                layout = layout.onGroundSide(),
                area = buttonArea
            )
        else ->
            underArea(
                where = where,
                what = "button area",
                layout = layout,
                area = buttonArea
            )
    }

    if (buttonArea != null && button is Under.Problem)
        add(button.sentence)

    if (button is Under.Color && button.role.name == layout.button.color.name)
        add("$where button: its color, ${layout.button.color.name.lowercase()}, is the color it sits on; use the other color")

    if (layout.button.shape == ButtonShape.CIRCLE && buttonArea == null)
        add("$where button: a circle needs an area of its own; give it one")

    if (straddle)
        addAll(straddleProblems(where, layout, buttonArea))
}

/**
 * [this] as the ground side of a straddling button sees it: without the picture and without the panels that are not
 * plain color (rings, circles, arcs and the other decoration words), which the button is drawn over.
 */
internal fun ShapeLayout.onGroundSide(): ShapeLayout =
    copy(
        picture = null,
        panels = panels.filter { it.shape == PanelShape.RECT || it.shape == PanelShape.ROUNDED || it.shape.isFade }
    )

/**
 * Why a button that straddles the picture does not: it needs an area of its own, which shares cells with the picture
 * and does not lie wholly inside it.
 */
private fun straddleProblems(where: String, layout: ShapeLayout, area: Area?): List<String> {
    val picture = layout.picture?.area

    return when {
        area == null -> listOf("$where button: a straddling button needs an area of its own; give it one")
        picture == null -> {
            listOf("$where button: it straddles the picture, and this shape has none; write straddle false")
        }
        !area.shares(picture) ->
            listOf(
                "$where button: it straddles the picture and lies wholly on the ground; move its area so that it shares cells with the picture"
            )
        picture.containsWhole(area) ->
            listOf(
                "$where button: it straddles the picture and lies wholly inside it; move its area so that part of it lies beyond the picture's edge"
            )
        else -> emptyList()
    }
}

/** Whether [other] lies wholly inside this area. */
private fun Area.containsWhole(other: Area) = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h
