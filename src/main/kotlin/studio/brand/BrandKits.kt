package io.github.clacy44.creative.studio.brand

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.format.selectFormats
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.revisionConflictOf
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.model.BrandInput
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.BrandSaveImpact
import io.github.clacy44.creative.studio.brand.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.brand.routes.BrandLook
import io.github.clacy44.creative.studio.brand.routes.key
import io.github.clacy44.creative.studio.brand.routes.toInput
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.routes.CatalogSources
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.font.AddedFonts
import io.github.clacy44.creative.studio.font.NoAddedFonts
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.nowIso
import java.nio.file.Files
import java.nio.file.Path

/**
 * The font every brand starts with: examples/fonts/Inter-SemiBold.ttf, copied to the brand's own folder as
 * fonts/brand.ttf.
 */
private const val DEFAULT_FONT = "Inter-SemiBold.ttf"

private const val NOT_VALID = "The brand kit is not valid."

/** The [input] and the [logoAssets] of a brand kit save that reviews and approvals are sealed to. */
private data class SealedPart(
    val input: BrandInput,
    val logoAssets: Map<LogoVariant, String>
)

internal fun lookOf(input: BrandInput) = BrandLook(
    textColor = input.textColor,
    accentColor = input.accentColor,
    colors = input.colors,
    typography = input.typography
)

/**
 * A save of a kit as the PUT sees it: the stored kit's meta and input (null when brand.json cannot be read), the meta
 * it would write, and whether it would move the seal.
 */
internal class PlannedSave(
    val current: BrandKitMeta,
    val stored: BrandInput?,
    val meta: BrandKitMeta,
    val resets: Boolean
)

/**
 * The checks and writes of a brand kit save, for the save and for the question "what would this save do": the studio's
 * own rules first, then the pipeline's own loader.
 */
class BrandKits(
    private val assets: AssetStore,
    private val catalog: CatalogSources,
    private val config: StudioConfig,
    private val formats: FormatStore,
    private val brands: BrandStore,
    private val workspace: Workspace,
    private val campaigns: CampaignStore,
    private val campaignViews: CampaignViews,
    private val addedFonts: AddedFonts = NoAddedFonts,
    private val hooks: StudioHooks = StudioHooks()
) {

    /**
     * The one check of a brand kit save, for the save and for the question "what would this save do": the studio's own
     * rules (assets, template, formats), then the pipeline's own loader on the text of the candidate brand.json, so the
     * problems a person sees are the pipeline's. Throws 422 with every problem, each with its field and kind. With
     * [write] it gives a kit that has no font of its own the default one first, as a save must; without it nothing is
     * written, and a kit without a font is judged as it would be after that.
     */
    internal fun checkedBrand(id: String, input: BrandInput, meta: BrandKitMeta, write: Boolean): Brand {
        val issues = mutableListOf<InputProblem>()
        val brand = buildBrand(input, meta, issues)

        if (brand != null) {
            try {
                selectFormats(flag = null, brand = brand, all = formats.all())
            } catch (e: InvalidInputException) {
                issues += if (e.issues.size == e.problems.size) {
                    e.issues
                } else {
                    e.problems.map { problem -> InputProblem("formats", ProblemKind.UNKNOWN, problem) }
                }
            }
        }

        if (brand == null || issues.isNotEmpty())
            throw invalid(NOT_VALID, issues)

        val ownFont = Files.isRegularFile(brands.fontFile(id))

        if (write) {
            if (!ownFont) {
                if (!Files.isRegularFile(defaultFontFile()))
                    throw missingDefaultFont()

                brands.installFont(id, defaultFontFile())
            }
        } else if (!ownFont && !Files.isRegularFile(defaultFontFile()))
            throw missingDefaultFont()

        try {
            loadBrandKit(brands.brandText(brand), brands.dir(id), addedFonts.brandFamilies(id))
        } catch (e: InvalidInputException) {
            // The loader refused the kit: when its issues do not line up with its problems the issues cannot be trusted
            // to be the whole story, so the refusal goes out with the problems rather than letting the save through on
            // an empty or short list.
            if (e.issues.size != e.problems.size)
                throw invalid(NOT_VALID, e.problems)

            // A check that writes nothing has no font of the kit's own to load when the save would have given it the
            // default one: only that one problem (the loader's "font") is left out then.
            val found = e.issues.filter { write || ownFont || it.field != "font" }

            if (found.isNotEmpty())
                throw invalid(NOT_VALID, studioIssuesOf(found))
        }

        return brand
    }

    /**
     * Validates and saves a brand kit: only a candidate that loads is written. A kit that is new and refused leaves no
     * folder behind.
     *
     * The check names the fonts the kit may use, and the added fonts can change while it runs (a removal of one is not
     * held back by the save lock of the kit). So the generation of the added fonts is read before the check and again
     * after the write: when it has moved the check is made again against the fonts there are now, and a kit that no
     * longer passes is put back as it was stored (or, for a kit that is new, left to the cleanup below), with the refusal
     * the first check would have given. This asks the font library for no lock: the order of the locks is described at
     * [io.github.clacy44.creative.studio.font.FontLibrary].
     */
    internal fun saveBrand(id: String, input: BrandInput, meta: BrandKitMeta, create: Boolean) {
        try {
            val generation = addedFonts.generation
            val previous = if (create) null else brands.readPair(id)
            val brand = checkedBrand(
                id = id,
                input = input,
                meta = meta,
                write = true
            )

            hooks.brandKitChecked()
            brands.write(id, brand, meta)

            if (addedFonts.generation != generation)
                checkedAgain(id, input, meta, previous)
        } catch (e: Exception) {
            if (create && Files.exists(brands.dir(id)))
                try {
                    workspace.deleteTree(brands.dir(id))
                } catch (cleanup: Exception) {
                    e.addSuppressed(cleanup)
                }

            throw e
        }
    }

    /** The check of a save that is written, made again after the added fonts changed; a refusal puts [previous] back. */
    private fun checkedAgain(id: String, input: BrandInput, meta: BrandKitMeta, previous: BrandStore.StoredKit?) {
        try {
            checkedBrand(
                id = id,
                input = input,
                meta = meta,
                write = true
            )
        } catch (e: Exception) {
            if (previous != null)
                try {
                    brands.restore(id, previous)
                } catch (restoring: Exception) {
                    e.addSuppressed(restoring)
                }

            throw e
        }
    }

    /**
     * True when [input] and [meta] say what is stored already: everything but the revision, the seal and the two dates
     * is compared.
     */
    internal fun unchanged(
        id: String,
        input: BrandInput,
        meta: BrandKitMeta,
        current: BrandKitMeta
    ): Boolean {
        val stored = brands.readBrand(id)?.toInput() ?: return false

        if (stored != input)
            return false

        val synced = meta.copy(
            revision = current.revision,
            sealRevision = current.sealRevision,
            updatedAt = current.updatedAt
        )

        return synced == current
    }

    /**
     * The part of a save that the PUT and the check share, under the kit's lock: the kit must exist (404), the request
     * must be based on its current revision (409), and the meta that would be written is worked out, with the seal
     * moved only for a change to a sealed field.
     */
    internal fun planSave(id: String, request: UpdateBrandRequest): PlannedSave {
        val current = brands.readMeta(id) ?: throw notFound("There is no brand kit $id.")

        if (request.baseRevision != current.revision)
            throw revisionConflictOf("brand kit", current.revision)

        val stored = brands.readBrand(id)?.toInput()
        val resets = stored == null || sealedPart(request.brand, request.meta.logoAssets) != sealedPart(stored, current.logoAssets)
        val meta = request.meta.copy(
            id = id,
            name = request.meta.name.ifBlank { request.brand.name },
            revision = current.revision + 1,
            instance = current.instance,
            createdAt = current.createdAt,
            updatedAt = nowIso(),
            sealRevision = if (resets) current.seal + 1 else current.seal
        )

        return PlannedSave(current, stored, meta, resets)
    }

    /**
     * For each campaign of the kit that has a review or an approval that counts now: how many. Campaigns with neither
     * are left out.
     */
    internal fun impactOf(brandId: String): List<BrandSaveImpact> =
        campaigns.all()
            .filter { it.brandId == brandId }
            .mapNotNull { campaign ->
                val counts = campaignViews.counts(campaign)

                if (counts.reviewed + counts.approved > 0)
                    BrandSaveImpact(
                        campaignId = campaign.id,
                        campaignName = campaign.name,
                        reviewed = counts.reviewed,
                        approved = counts.approved
                    )
                else
                    null
            }

    /**
     * The pipeline's Brand for [input]: the server owns the file paths. The logo is the primary logo asset's original,
     * found from brands/<id>/ as ../../assets/<assetId>/original.<ext>; the font is the brand's own fonts/brand.ttf.
     */
    private fun buildBrand(
        input: BrandInput,
        meta: BrandKitMeta,
        issues: MutableList<InputProblem>
    ): Brand? {
        val logoPaths = LogoVariant.entries.mapNotNull { variant ->
            val assetId = meta.logoAssets[variant] ?: return@mapNotNull null
            val asset = assets.get(assetId)

            if (asset == null) {
                issues += InputProblem(
                    field = "logoAssets",
                    kind = ProblemKind.UNKNOWN,
                    message = "the ${variant.key()} logo is asset $assetId, which does not exist",
                    key = variant.key()
                )
                null
            } else {
                variant to assets.brandRelativePath(asset)
            }
        }.toMap()
        val primary = logoPaths[LogoVariant.PRIMARY]

        if (meta.logoAssets[LogoVariant.PRIMARY] == null)
            issues += InputProblem(
                field = "logoAssets",
                kind = ProblemKind.BLANK,
                message = "the brand kit needs a primary logo",
                key = LogoVariant.PRIMARY.key()
            )

        val references = listOf("packagingReferences" to meta.packagingReferences, "referenceImagery" to meta.referenceImagery)
        references.forEach { (field, assetIds) ->
            val missing = assetIds.filter { assets.get(it) == null }
            missing.forEach { assetId ->
                issues += InputProblem(
                    field = field,
                    kind = ProblemKind.UNKNOWN,
                    message = "reference asset $assetId does not exist",
                    key = assetId
                )
            }
        }

        val templates = catalog.templates().map { it.id }

        if (templates.isNotEmpty() && input.template !in templates)
            issues += InputProblem(
                "template",
                ProblemKind.UNKNOWN,
                "template \"${input.template}\" is not one of: ${templates.joinToString()}"
            )

        if (primary == null)
            return null

        return Brand(
            name = input.name,
            logo = primary,
            font = "fonts/brand.ttf",
            textColor = input.textColor,
            accentColor = input.accentColor,
            imageStyle = input.imageStyle,
            promptTemplate = input.promptTemplate,
            prohibitedWords = input.prohibitedWords,
            prohibitedWordsByLocale = input.prohibitedWordsByLocale,
            colors = input.colors,
            typography = input.typography,
            logos = logoPaths
                .filterKeys { it != LogoVariant.PRIMARY }
                .mapKeys { it.key.name.lowercase() }
                .mapValues { it.value },
            template = input.template,
            formats = input.formats,
            adCopy = input.adCopy
        )
    }

    private fun defaultFontFile(): Path = config.examples.resolve("fonts").resolve(DEFAULT_FONT)
}

/**
 * The problems of the pipeline's loader as the studio words their fields. The loader says "logo" and "logos"
 * (brand.json's names) and "font"; in the studio the logos are assets under logoAssets, and the font is the server's
 * own, so a problem with it is one of the request as a whole. This is a mapping of the field the loader attached, never
 * a reading of its sentence.
 */
private fun studioIssuesOf(issues: List<InputProblem>): List<InputProblem> = issues.map { issue ->
    when (issue.field) {
        "logo" -> issue.copy(field = "logoAssets", key = LogoVariant.PRIMARY.key())
        "logos" -> issue.copy(field = "logoAssets")
        "font" -> issue.copy(field = "")
        else -> issue
    }
}

private fun missingDefaultFont() = invalid(
    NOT_VALID,
    listOf(
        InputProblem(
            field = "",
            kind = ProblemKind.UNKNOWN,
            message = "the default brand font $DEFAULT_FONT is missing from the studio's examples folder (fonts), so a kit with no font of its own cannot be made"
        )
    )
)

/**
 * What reviews and approvals are sealed to, of a brand kit save: the part of the kit that drawing, layout or review
 * reads. The seal moves exactly when this differs between the request and what is stored. The name, the image style,
 * the prompt template and the brand's own template and format list are left out because nothing draws or reviews an
 * existing creative from them (the image style and the prompt shape future pictures; the template and formats are only
 * the defaults of a new campaign), and so are the kit's words and references. This is the one place that knows which
 * fields those are.
 */
private fun sealedPart(input: BrandInput, logoAssets: Map<LogoVariant, String>): SealedPart {
    val sealed = input.copy(
        name = "",
        imageStyle = "",
        promptTemplate = "",
        template = "",
        formats = emptyList()
    )

    return SealedPart(sealed, logoAssets)
}
