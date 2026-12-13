package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/** How a sentence of the picture rules names a rider: "rider 2 band" (the layer's slot with its dashes taken out). */
private val riderName = Regex("\\brider (\\d)\\b")

/** How a sentence of the picture rules names a panel: "panel 3". */
private val panelName = Regex("\\bpanel (\\d+)\\b")

/** How a sentence of the picture rules names the wedge of the seam: "the seam wedge left". */
private const val WEDGE_NAME = "seam wedge"

/** How a sentence of the picture rules names the logo or its plate, or the badge, at its start: "tall logo plate (Vertical story 1080x1920): ...". */
private val cornerDevice = Regex("^\\w+ (logo plate|logo|badge) \\(")

/**
 * A device a finding names, which the ladder can mend: a rider of the shape's seam by its place in the list, the wedge
 * of the seam, a panel by its place in the list, the logo (with its plate) or the badge.
 */
internal sealed interface LadderDevice {
    data class RiderAt(val index: Int) : LadderDevice

    data object Wedge : LadderDevice

    data class PanelAt(val index: Int) : LadderDevice

    data object Logo : LadderDevice

    data object BadgeLayer : LadderDevice
}

/**
 * The devices the [sentence] of a finding names in [layout], in the order it names them: the logo or the badge, a rider, or the wedge, or the
 * panels (a thin strip between two panels names both); empty when it names none (the ground, the picture, a text or a
 * mark, which are not the ladder's). The finding names the layer by its slot, so the device is known.
 */
internal fun devicesOf(sentence: String, layout: ShapeLayout): List<LadderDevice> {
    cornerDevice.find(sentence)?.let { return listOf(if (it.groupValues[1] == "badge") LadderDevice.BadgeLayer else LadderDevice.Logo) }

    val rider = riderName.find(sentence)?.groupValues?.get(1)?.toInt()

    if (rider != null && rider in 1..layout.riders.size)
        return listOf(LadderDevice.RiderAt(rider - 1))

    if (WEDGE_NAME in sentence)
        return listOf(LadderDevice.Wedge)

    return panelName.findAll(sentence)
        .map { it.groupValues[1].toInt() }
        .filter { it in 1..layout.panels.size && !layout.panels[it - 1].shape.isMark }
        .distinct()
        .map { LadderDevice.PanelAt(it - 1) }
        .toList()
}
