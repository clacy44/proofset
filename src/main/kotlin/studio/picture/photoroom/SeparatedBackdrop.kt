package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.asset.model.Asset

/**
 * The backdrop that a separation made: the saved [asset], and what it is ([kind]: "photo" for the photograph's own
 * ground, "generated" for one a provider drew, "plain" for a plain color). [drawnBy] is the provider that drew a
 * generated one; none otherwise.
 */
internal class SeparatedBackdrop(
    val asset: Asset,
    val kind: String,
    val drawnBy: String? = null
) {

    /** True when only this separation knows the asset, so that it may be deleted when the separation does not finish. */
    val onlyHere: Boolean get() = kind != GENERATED_BACKDROP
}

/** The kind of a backdrop that a picture provider drew. */
internal const val GENERATED_BACKDROP = "generated"

/** The kind of a backdrop that is the photograph's own ground with the gap drawn across. */
internal const val PHOTO_BACKDROP = "photo"

/** The kind of a backdrop that is one plain color. */
internal const val PLAIN_BACKDROP = "plain"
