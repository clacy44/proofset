package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance

/**
 * True when this asset is the cut-out the studio itself made from [hero]: a cut-out that removed a ground (one made from
 * a service's outline has none) whose origin, sources and prompt are those a cut-out of [hero] is given. That holds for an
 * uploaded photograph and for a generated one alike.
 */
internal fun Asset.isStudioCutOf(hero: Asset): Boolean {
    if (kind != AssetKind.CUTOUT || cutout?.ground == null)
        return false

    val made = derivedProvenance(hero, "")

    return provenance.origin == made.origin && provenance.derivedFrom == made.derivedFrom && provenance.prompt == made.prompt
}
