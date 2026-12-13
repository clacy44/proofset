package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.concept.ARTBOARD_CELLS
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsOnArtboard
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign

/**
 * What one shape class of a design looks like: where the [place] of the picture
 * is against the words, its [share] of the artboard from 0 to 1, the shape of its window ([mask]), what the words sit
 * on ([ground]), the families of the [devices] that are seen, the picture's [tone], the [align] of the words, the corner
 * of the [logo], the look of the button ([buttonShape] and [buttonIcon]) and the style of the [badge], null for none.
 */
data class ClassSignature(
    val place: PicturePlace,
    val share: Double,
    val mask: MaskClass,
    val ground: TextGround,
    val devices: Set<DeviceFamily>,
    val tone: PictureTone,
    val align: TextAlign,
    val logo: LogoCorner,
    val buttonShape: ButtonShape,
    val buttonIcon: ButtonIcon,
    val badge: BadgeStyle?
)

/** The signature of [layout], with [devices] as the families of the devices that are seen in the class. */
fun classSignatureOf(layout: ShapeLayout, devices: Set<DeviceFamily>): ClassSignature = ClassSignature(
    place = placeOf(layout.picture, layout.text.area),
    share = (layout.picture?.area?.cellsOnArtboard() ?: 0).toDouble() / ARTBOARD_CELLS,
    mask = maskClassOf(layout.picture),
    ground = groundOf(layout),
    devices = devices,
    tone = layout.picture?.tone ?: PictureTone.NONE,
    align = layout.text.align,
    logo = layout.logo.place,
    buttonShape = layout.button.shape,
    buttonIcon = layout.button.icon,
    badge = layout.badge?.shape
)
