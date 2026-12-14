package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.model.typographyProblems
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.ResolvedFont
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.font.model.FontImpact
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.render.StudioRenderContexts

/** The code of the answer to a removal that would change what a brand kit or a creative is drawn with. */
const val FONT_IN_USE = "font_in_use"

private val roleNames = mapOf("display" to "headline", "text" to "body")

/** The families of a font reference that name a role of the brand kit instead of a font. */
private const val DISPLAY_ROLE = "brand:display"
private const val TEXT_ROLE = "brand:text"

/** The creatives of one campaign that a change of fonts would draw differently: [creatives] of them. */
private class CampaignImpact(
    val id: String,
    val name: String,
    val creatives: Int
)

/** The faces the roles "brand:display" and "brand:text" stand for in one kit; null where the kit gives none of its own. */
private class RoleFaces(
    val display: FontRef?,
    val text: FontRef?
)

/** The creatives of one kit that a change of fonts would draw differently, and whether the kit could be loaded to find out. */
private class KitImpact(
    val campaigns: List<CampaignImpact>,
    val loaded: Boolean
)

/**
 * What a change of the added fonts does to what is drawn: whether taking a font away would change the typography of a
 * brand kit that can see it (the kit must still pass its own check) or any font a current document of those kits names
 * (each must resolve to the same face, with the same fallback flag, before and after), and, for a font that is added,
 * how many creatives of each kit are drawn with another face afterwards.
 *
 * A kit that cannot be loaded now is not skipped: the typography of its stored brand.json is still compared, a creative
 * of it that names a family outright is still compared, and a creative that names the kit's own display or text font by
 * its role is resolved to the face that stored typography names. Only a kit whose brand.json cannot be read as a brand
 * has nothing to resolve a role with: a removal fails there (its typography check cannot be made), so no font is
 * removed while that typography is unknown, and an add's impact leaves such a role out.
 */
class FontInUse(
    private val brands: BrandStore,
    private val campaigns: CampaignStore,
    private val documents: DocumentStore,
    private val renderContexts: StudioRenderContexts
) {

    /**
     * The kits that see the font of [change] and how many of their creatives it draws differently, for those with one or
     * more, by the name of the kit.
     */
    suspend fun changedBy(change: FontChange): List<FontImpact> = kitsOf(change.scope)
        .mapNotNull { kitId ->
            val creatives = creativesOf(change, kitId).campaigns.sumOf { it.creatives }

            if (creatives > 0) FontImpact(kitId, brands.readMeta(kitId)?.name ?: kitId, creatives) else null
        }
        .sortedBy { it.name }

    private fun kitsOf(scope: FontScope): List<String> = when (scope) {
        FontScope.Studio -> brands.ids()
        is FontScope.Kit -> listOf(scope.brandId)
    }

    /** The 409 [FONT_IN_USE] that tells what uses the font of [change], or null when nothing does. */
    suspend fun refusal(change: FontChange): ApiException? {
        val kits = kitsOf(change.scope)

        return typographyRefusal(change, kits) ?: creativesRefusal(change, kits)
    }

    private fun typographyRefusal(change: FontChange, kits: List<String>): ApiException? {
        val users = kits.mapNotNull { kitId ->
            val typography = brands.readBrand(kitId)?.typography ?: return@mapNotNull null
            val roles = brokenRoles(typography, change, kitId)

            if (roles.isEmpty()) null else kitId to roles
        }

        if (users.isEmpty())
            return null

        val uses = users.map { (kitId, roles) ->
            "the ${roles.joinToString(" and ") { roleNames.getValue(it) }} font of ${brands.readMeta(kitId)?.name ?: kitId}"
        }
        val font = change.removed

        return conflict(
            FONT_IN_USE,
            "${font.family}, weight ${font.weight}, is ${uses.joinToString(", ")}. Choose another font there first.",
            detailsOf("brandIds", users.map { it.first })
        )
    }

    /** The roles ("display", "text") of [typography] that pass the kit's check now and would not pass it without the font. */
    private fun brokenRoles(typography: Typography, change: FontChange, kitId: String): List<String> {
        val failing = typographyProblems(typography, change.before(kitId).brandFamilies()).map { it.field }.toSet()
        val afterwards = typographyProblems(typography, change.after(kitId).brandFamilies()).map { it.field }.filter { it !in failing }

        return afterwards.map { it.removePrefix("typography.") }
    }

    private suspend fun creativesRefusal(change: FontChange, kits: List<String>): ApiException? {
        val changed = linkedMapOf<String, Int>()
        val names = mutableMapOf<String, String>()

        for (kitId in kits) {
            val impact = creativesOf(change, kitId)
            val kitName = brands.readMeta(kitId)?.name ?: kitId

            for (campaign in impact.campaigns) {
                changed[campaign.id] = campaign.creatives
                names[campaign.id] = if (impact.loaded) campaign.name else "${campaign.name} (brand kit $kitName, which cannot be loaded now)"
            }
        }

        if (changed.isEmpty())
            return null

        val font = change.removed
        val total = changed.values.sum()
        val creatives = if (total == 1) "1 creative" else "$total creatives"

        return conflict(
            FONT_IN_USE,
            "${font.family}, weight ${font.weight}, is used by $creatives of ${names.values.joinToString(", ")}; removing it would change how they are drawn. Choose another font for them first.",
            detailsOf("campaignIds", changed.keys.toList())
        )
    }

    /** The creatives of the campaigns of [kitId] that [change] draws differently. */
    private suspend fun creativesOf(change: FontChange, kitId: String): KitImpact {
        val tokens = try {
            renderContexts.forBrand(kitId).tokens
        } catch (_: ApiException) {
            null
        }

        val roles = if (tokens != null) RoleFaces(tokens.display, tokens.text) else storedRoles(kitId)
        val before = change.before(kitId)
        val after = change.after(kitId)
        val campaignImpacts = campaigns.all().filter { it.brandId == kitId }.mapNotNull { campaign ->
            val count = documents.keys(campaign.id).count { key ->
                documents.fontRefs(campaign.id, key).any { ref -> drawnDifferently(before, after, ref, roles) }
            }

            if (count > 0) CampaignImpact(campaign.id, campaign.name, count) else null
        }

        return KitImpact(campaignImpacts, tokens != null)
    }

    /**
     * The roles of [kitId] as its stored brand.json gives them, for a kit that cannot be loaded: its typography, or no
     * face when it has none (the kit's own font file is no added font, so it never changes). A brand.json that cannot
     * be read as a brand names no face either.
     */
    private fun storedRoles(kitId: String): RoleFaces {
        val typography = try {
            brands.readBrand(kitId)?.typography
        } catch (_: IllegalArgumentException) {
            null
        }

        return RoleFaces(typography?.display, typography?.text)
    }

    /**
     * Whether [ref] resolves to another face (or another fallback flag) in [after] than in [before], a role of the kit
     * being resolved to the face [roles] gives it, as the registry does with the tokens of a kit that is loaded.
     */
    private fun drawnDifferently(before: FontRegistry, after: FontRegistry, ref: FontRef, roles: RoleFaces): Boolean {
        val named = when (ref.family) {
            DISPLAY_ROLE -> roles.display
            TEXT_ROLE -> roles.text
            else -> ref
        } ?: return false

        val italic = ref.italic || named.italic
        val was = before.resolveNamed(named.family, ref.weight, italic)
        val now = after.resolveNamed(named.family, ref.weight, italic)

        return was.font !== now.font || was.fallback != now.fallback
    }
}
