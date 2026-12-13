package io.github.clacy44.creative.studio

import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.campaign.model.Campaign
import java.nio.file.Path

/**
 * What a studio is started with: the [workspace] folder, the [port], the built front end [web] (null to serve the API
 * only), the [examples] folder and [localOnly], set by the development server's --local: the workspace stays a plain
 * folder whatever the settings say of S3 (openStudio reads it from the caller).
 */
data class StudioConfig(
    val workspace: Path,
    val port: Int,
    val web: Path?,
    val examples: Path,
    val localOnly: Boolean = false
)

/**
 * Where the core routes tell the production code that something changed. Both default to doing nothing; the code that rebuilds
 * documents (Propagation) sets them at start. They are called after the change is saved and the campaign lock is
 * released, so a hook may take the lock itself.
 */
class StudioHooks {
    /**
     * A campaign was changed through the API: `before` is null for a new one. Copy, media, template and format changes
     * propagate from here.
     */
    var campaignSaved: suspend (before: Campaign?, after: Campaign) -> Unit = { _, _ -> }

    /** A brand kit was saved; a changed logo propagates from here. */
    var brandSaved: suspend (before: BrandKitMeta?, after: BrandKitMeta) -> Unit = { _, _ -> }

    /**
     * The brand's default button text or legal line (its adCopy) was changed by a save: the creatives of its campaigns
     * that use a default are rebuilt.
     */
    var brandCopyChanged: suspend (brandId: String) -> Unit = { }

    /**
     * The brand's colors or typography were changed by a save: the creatives of its campaigns are laid out again,
     * because the weight and width of what they draw are written into them.
     */
    var brandLookChanged: suspend (brandId: String) -> Unit = { }

    /**
     * An export finished and is whole (its record is written) and its job was not cancelled: [exportId] of [campaignId]
     * may be delivered. Called from the export's job, after its work returned; a refusal it throws is told in a warning of
     * the export job, and never changes the export.
     */
    var exportFinished: (campaignId: String, exportId: String) -> Unit = { _, _ -> }
}
