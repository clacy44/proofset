package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanStance
import io.github.clacy44.creative.pipeline.template.plan.concept.wireWord
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.promptWord
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The cell each logo corner is anchored at, on the twelve by twelve grid of a plan. */
private val logoAnchors = mapOf(
    LogoCorner.TOP_LEFT to Area(0, 0, 1, 1),
    LogoCorner.TOP to Area(5, 0, 1, 1),
    LogoCorner.TOP_RIGHT to Area(11, 0, 1, 1),
    LogoCorner.BOTTOM_LEFT to Area(0, 11, 1, 1),
    LogoCorner.BOTTOM to Area(5, 11, 1, 1),
    LogoCorner.BOTTOM_RIGHT to Area(11, 11, 1, 1)
)

/** One shape of a plan as the variety mend left it, and what it changed there. */
private class ClassMend(
    val layout: ShapeLayout,
    val changes: List<String>
)

private fun Area.holds(cell: Area): Boolean = x <= cell.x && y <= cell.y && x + w >= cell.x + cell.w && y + h >= cell.y + cell.h

/**
 * What [layout] of [shape] becomes under [stance]: the alignment of the words, the
 * logo's corner (unless the corner's anchor cell lies inside the picture window, where the model's place stays), the
 * button's shape and icon ([withButton] is false for a candidate that carries a system, whose button is its plan's own)
 * and the picture's tone in a shape that has a picture, when the stance has a tone. The button's area, color and
 * straddle, and everything else, stay.
 */
private fun mendClass(layout: ShapeLayout, shape: AspectClass, stance: PlanStance, withButton: Boolean): ClassMend {
    val changes = mutableListOf<String>()
    var made = layout

    val align = stance.align.getValue(shape)

    if (layout.text.align != align) {
        made = made.copy(text = made.text.copy(align = align))
        changes += "the words' alignment to ${align.wireWord()}"
    }

    val anchor = logoAnchors.getValue(stance.logo)
    val insidePicture = layout.picture?.area?.holds(anchor) == true

    if (layout.logo.place != stance.logo && !insidePicture) {
        made = made.copy(logo = made.logo.copy(place = stance.logo))
        changes += "the logo to ${stance.logo.wireWord()}"
    }

    val sameButton = layout.button.shape == stance.buttonShape && layout.button.icon == stance.buttonIcon

    if (withButton && !sameButton) {
        made = made.copy(button = made.button.copy(shape = stance.buttonShape, icon = stance.buttonIcon))
        changes += "the button to ${stance.buttonShape.wireWord()} ${iconPhrase(stance.buttonIcon)}"
    }

    val tone = stance.tone

    if (tone != null && layout.picture != null && layout.picture.tone != tone) {
        made = made.copy(picture = layout.picture.copy(tone = tone))
        changes += "the picture's tone to ${tone.wireWord()}"
    }

    return ClassMend(made, changes)
}

private fun iconPhrase(icon: ButtonIcon): String = when (icon) {
    ButtonIcon.ARROW -> "with an arrow"
    ButtonIcon.CHEVRON -> "with a chevron"
    ButtonIcon.NONE -> "with no icon"
}

/**
 * [plan] mended to the stance of [concept], and what was changed, one mend of the kind
 * variety for each shape that changed and one for the type set: in every shape the words are aligned as the stance says,
 * the logo is in its corner (where the corner lies outside the picture window), the button has its shape and icon (not
 * for a candidate that carries a system) and the picture has its tone (when the stance has one); the type set is the
 * concept's. The same plan and no mends for a concept with no stance. The studio sets these axes itself, so that the
 * model spends its answer on where the picture, the words and the decoration go, and so that the candidates of a request
 * differ by construction.
 */
fun mendVariety(plan: LayoutPlan, concept: PlanConcept): CorrectedPlan {
    val stance = concept.stance ?: return CorrectedPlan(plan = plan, mends = emptyList())
    val made = planShapes.mapNotNull { shape ->
        plan.layouts[shape]?.let { shape to mendClass(it, shape, stance, withButton = concept.system == null) }
    }
    val layouts = made.fold(plan.layouts) { layouts, (shape, one) -> layouts.with(shape, one.layout) }
    val classMends = made.filter { (_, one) -> one.changes.isNotEmpty() }.map { (shape, one) ->
        Mend(
            shape = shape,
            kind = MendKind.VARIETY,
            sentence = "${shape.word}: the studio set ${one.changes.inWords()}, as this candidate's concept asks."
        )
    }
    val typeMends = listOfNotNull(
        Mend(
            shape = null,
            kind = MendKind.VARIETY,
            sentence = "The studio set the type set to ${concept.typeSet.promptWord()}, as this candidate's concept asks."
        ).takeIf { plan.typeSet != concept.typeSet }
    )

    return CorrectedPlan(plan = plan.copy(layouts = layouts, typeSet = concept.typeSet), mends = classMends + typeMends)
}
