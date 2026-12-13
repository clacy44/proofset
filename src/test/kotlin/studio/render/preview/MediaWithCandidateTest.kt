package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.asset.AssetAcceptance
import io.github.clacy44.creative.studio.asset.NOT_SEPARATE_MESSAGE
import io.github.clacy44.creative.studio.asset.model.AcceptAssetRequest
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.seededApp
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/** What a preview puts in the media of a product is what an accept of the same picture saves. */
class MediaWithCandidateTest {
    @TempDir
    lateinit var dir: Path

    private fun acceptance(app: StudioApp) = AssetAcceptance(
        assets = app.assets,
        campaigns = app.campaigns,
        renderContexts = app.renderContexts,
        hooks = app.hooks,
        locks = app.workspace
    )

    private fun request(role: AcceptRole) =
        if (role == AcceptRole.HERO)
            AcceptAssetRequest(campaignId = GOLDEN, useAsHeroFor = CAKE)
        else
            AcceptAssetRequest(campaignId = GOLDEN, useAs = role, forProduct = CAKE)

    /** The media an accept saves for a picture of [kind] in [role] on the seeded product, which has a backdrop. */
    private fun assertSameAsAccept(role: AcceptRole, kind: AssetKind) {
        val app = seededApp(dir)
        val before = app.campaigns.require(GOLDEN).media.getValue(CAKE)
        val candidate = app.addCandidate("parity-${role.name.lowercase()}", kind)
        val expected = mediaWithCandidate(before, role, candidate.id)

        runBlocking { acceptance(app).accept(candidate.id, request(role)) }

        assertEquals(expected, app.campaigns.require(GOLDEN).media.getValue(CAKE))
    }

    @Test
    fun `a hero is what an accept of a hero saves`() = assertSameAsAccept(AcceptRole.HERO, AssetKind.LIFESTYLE)

    @Test
    fun `a product is what an accept of a product saves when the product has a backdrop`() =
        assertSameAsAccept(AcceptRole.PRODUCT, AssetKind.CUTOUT)

    @Test
    fun `a backdrop is what an accept of a backdrop saves`() = assertSameAsAccept(AcceptRole.BACKDROP, AssetKind.BACKGROUND)

    @Test
    fun `a product with no backdrop keeps none, where an accept would file a plain one`() {
        val media = ProductMedia(heroAssetId = "ast_aaaaaaaaaaaa")

        val next = mediaWithCandidate(media, AcceptRole.PRODUCT, "ast_bbbbbbbbbbbb")

        assertEquals(ProductMedia(heroAssetId = "ast_aaaaaaaaaaaa", productAssetId = "ast_bbbbbbbbbbbb"), next)
    }

    @Test
    fun `a backdrop for a product that is one photograph is refused as an accept refuses it`() {
        val refusal = assertFailsWith<ApiException> {
            mediaWithCandidate(ProductMedia(heroAssetId = "ast_aaaaaaaaaaaa"), AcceptRole.BACKDROP, "ast_bbbbbbbbbbbb")
        }

        assertEquals("not_separate", refusal.code)
        assertEquals(NOT_SEPARATE_MESSAGE, refusal.message)
    }
}
