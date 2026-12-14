package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetFile
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val STAMP = "2026-01-01T00:00:00Z"

private const val GENERATED_PROMPT = "A bottle of water on a rock."

private val facts = CutoutFacts(canvasWidth = 100, canvasHeight = 100, x = 10, y = 10, ground = "#336699")

private fun assetOf(id: String, kind: AssetKind, provenance: Provenance, cutout: CutoutFacts? = null) = Asset(
    id = id,
    name = id,
    kind = kind,
    brandId = "brand",
    file = AssetFile("$id.png", "image/png", 100, 100, 1L, "0", hasAlpha = cutout != null),
    provenance = provenance,
    cutout = cutout,
    createdAt = STAMP,
    updatedAt = STAMP
)

private val uploaded = assetOf("ast_photo", AssetKind.HERO, Provenance(origin = AssetOrigin.UPLOADED, createdAt = STAMP))

private val generated = assetOf(
    "ast_drawn",
    AssetKind.HERO,
    Provenance(origin = AssetOrigin.GENERATED, provider = "gemini", prompt = GENERATED_PROMPT, createdAt = STAMP)
)

class StudioCutOfTest {

    @Test
    fun `a cut-out that took the ground off an uploaded photograph is the studio's cut of it`() {
        val made = assetOf("ast_cut", AssetKind.CUTOUT, derivedProvenance(uploaded, "note"), facts)

        assertTrue(made.isStudioCutOf(uploaded))
    }

    @Test
    fun `a cut-out that took the ground off a generated photograph is the studio's cut of it`() {
        val made = assetOf("ast_cut", AssetKind.CUTOUT, derivedProvenance(generated, "note"), facts)

        assertTrue(made.isStudioCutOf(generated))
    }

    @Test
    fun `a cut-out of Photoroom, which has no ground, is not the studio's cut`() {
        val photoroom = derivedProvenance(uploaded, "note").copy(provider = "photoroom")
        val made = assetOf("ast_cut", AssetKind.CUTOUT, photoroom, facts.copy(ground = null))
        val ofGenerated = assetOf("ast_cut", AssetKind.CUTOUT, derivedProvenance(generated, "note"), facts.copy(ground = null))

        assertFalse(made.isStudioCutOf(uploaded))
        assertFalse(ofGenerated.isStudioCutOf(generated))
    }

    @Test
    fun `a picture that is no cut-out, or a cut of another photograph, or of a cut-out, is not the studio's cut`() {
        val product = assetOf("ast_product", AssetKind.HERO, derivedProvenance(generated, "note"), facts)
        val other = assetOf("ast_cut", AssetKind.CUTOUT, derivedProvenance(uploaded, "note"), facts)
        val another = assetOf("ast_other", AssetKind.HERO, Provenance(origin = AssetOrigin.UPLOADED, createdAt = STAMP))
        val largest = assetOf("ast_largest", AssetKind.CUTOUT, derivedProvenance(other, "note"), facts)

        assertFalse(product.isStudioCutOf(generated))
        assertFalse(other.isStudioCutOf(another))
        assertFalse(largest.isStudioCutOf(uploaded))
    }
}
