package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.seam.RiderSpec

/**
 * The echoes the seam of a build drew on the photograph's side, with the line they follow, so that the ones that cannot be shown to read there can be drawn on the ground's side.
 * [unmoved] holds the slots of the riders whose echo lies on a photograph of unknown colors and that the ground's side could not hold: [holdDeviceStrength] takes each out whole and tells it.
 */
internal class SeamEchoes(
    val riders: List<RiderSpec>,
    val line: SeamLine
) {

    val unmoved: MutableSet<String> = mutableSetOf()
}
