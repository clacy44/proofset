package io.github.clacy44.creative.studio.document.model

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.github.clacy44.creative.studio.campaign.model.NotShownSlot
import kotlinx.serialization.Serializable

/**
 * What a Restore did for one slot: whether the layer is in the saved creative now, and when it is not, why (absent when
 * the campaign has no text for the slot).
 */
@Serializable
data class RestoreOutcome(
    val slot: String,
    val shown: Boolean,
    val kind: DropKind? = null
)

/**
 * [notShown] lists every slot missing from the creative; [restored] is present only on the answer to a rebuild that
 * restored slots.
 */
@Serializable
data class DocumentView(
    val key: String,
    val document: CreativeDocument,
    val metrics: Map<String, LayerMetrics>,
    val brandRevision: Long,
    val brandInstance: String = "",
    val notShown: List<NotShownSlot> = emptyList(),
    val restored: List<RestoreOutcome>? = null
)
