package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome

/**
 * The product's own picture that a separation made: the saved [asset], who cut it ([cutBy], "studio" or "photoroom"), and
 * for a cut-out the studio made, the [studioCut] it came from, whose ground is still to be saved as the backdrop. [reused] is
 * true when the [asset] is a cut-out Photoroom made earlier and the library kept, so that nothing was sent this time.
 */
internal class SeparatedCutout(
    val asset: Asset,
    val cutBy: String,
    val studioCut: CutOutcome.CutOut?,
    val reused: Boolean = false
)
