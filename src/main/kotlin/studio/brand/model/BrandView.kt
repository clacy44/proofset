package io.github.clacy44.creative.studio.brand.model

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.DEFAULT_PROMPT_TEMPLATE
import io.github.clacy44.creative.pipeline.model.Typography
import kotlinx.serialization.Serializable

/** The pipeline's Brand without the file paths, which the server owns. */
@Serializable
data class BrandInput(
    val name: String,
    val textColor: String,
    val accentColor: String,
    val imageStyle: String,
    val promptTemplate: String = DEFAULT_PROMPT_TEMPLATE,
    val prohibitedWords: List<String> = emptyList(),
    val prohibitedWordsByLocale: Map<String, List<String>> = emptyMap(),
    val colors: BrandColors? = null,
    val typography: Typography? = null,
    val template: String = "diagonal",
    val formats: List<String> = emptyList(),
    val adCopy: Map<String, AdCopy> = emptyMap()
)

@Serializable
data class BrandView(
    val id: String,
    val brand: BrandInput,
    val meta: BrandKitMeta,
    val tokens: Map<String, String>, // token -> "#RRGGBB", after derivation (D.2)
    val display: FontRef,
    val text: FontRef
)

/** What a brand-kit save would do to one campaign's reviews and approvals. */
@Serializable
data class BrandSaveImpact(
    val campaignId: String,
    val campaignName: String,
    val reviewed: Int,
    val approved: Int
)

/** The answer to "what would this save do": whether it takes approvals away, and from which campaigns. */
@Serializable
data class BrandSaveCheck(
    val resets: Boolean,
    val campaigns: List<BrandSaveImpact>
)
