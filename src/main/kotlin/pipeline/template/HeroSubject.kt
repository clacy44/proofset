package io.github.clacy44.creative.pipeline.template

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable

/**
 * Where the product is in the hero photograph, measured (a pack shot) or located (a scene); null in
 * [CreativeContent.heroSubject] when it is unknown. [width] and [height] are the photograph's size in pixels, and [x],
 * [y], [w] and [h] are the product's box as shares of that size: [x] and [w] of the width, [y] and [h] of the height,
 * as the picture rules' subject box is. [scene] is true for the located product of a scene (a pack shot's measured box is exact); the window is drawn closer on a located product only ([closerCrop]).
 * Never written when false: a content stored before the field existed reads as false, and a harness that replays one must set it ([heroSubject] does, from the picture's kind).
 */
@Serializable
data class HeroSubject(
    val width: Int,
    val height: Int,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val scene: Boolean = false
)
