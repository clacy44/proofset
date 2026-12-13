package io.github.clacy44.creative.pipeline.template.seam

/** The thickness of a ghost, which is a second, narrower band, as a share of the thickness of the band it follows. */
internal const val GHOST_BAND_SHARE = 0.4

/** The share of a band's thickness that lies on the ground's side of the seam: a band rides across the seam, not off it. */
internal const val BAND_ON_GROUND = 0.45

/** The share of a band's thickness that lies on the photograph's side of the seam. */
internal const val BAND_ON_PHOTO = 1.0 - BAND_ON_GROUND
