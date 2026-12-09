package io.github.clacy44.creative.pipeline.events

import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.hero.HeroSource
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class Stage {
    @SerialName("localize") LOCALIZE,
    @SerialName("legalCheck") LEGAL_CHECK,
    @SerialName("resolveHeroes") RESOLVE_HEROES,
    @SerialName("composeAndCheck") COMPOSE_AND_CHECK,
    @SerialName("report") REPORT,
}

/** What a run reports as it goes; the studio forwards these as job events. */
@Serializable
sealed interface PipelineEvent {
    @Serializable
    @SerialName("stageStarted")
    data class StageStarted(val stage: Stage) : PipelineEvent

    @Serializable
    @SerialName("stageFinished")
    data class StageFinished(
        val stage: Stage,
        val ms: Long
    ) : PipelineEvent

    /** Fires before the asset-library lookup, so the prompt is known whatever the source turns out to be. */
    @Serializable
    @SerialName("heroStarted")
    data class HeroStarted(
        val productId: String,
        val shape: String,
        val generator: String,
        val prompt: String,
        val withReference: Boolean
    ) : PipelineEvent

    @Serializable
    @SerialName("heroResolved")
    data class HeroResolved(
        val productId: String,
        val shape: String,
        val source: HeroSource,
        val fromReference: Boolean,
        val key: String?,
        val ms: Long
    ) : PipelineEvent

    @Serializable
    @SerialName("heroFailed")
    data class HeroFailed(
        val productId: String,
        val shape: String,
        val message: String
    ) : PipelineEvent

    /** [document] is handed over in memory and never serialized. */
    @Serializable
    @SerialName("creativeDone")
    data class CreativeDone(
        val productId: String,
        val formatId: String,
        val locale: String,
        val file: String,
        val worst: Status,
        @Transient val document: CreativeDocument? = null
    ) : PipelineEvent

    @Serializable
    @SerialName("creativeFailed")
    data class CreativeFailed(
        val productId: String,
        val formatId: String,
        val locale: String,
        val reason: String
    ) : PipelineEvent

    @Serializable
    @SerialName("warning")
    data class RunWarning(val message: String) : PipelineEvent

    @Serializable
    @SerialName("legalFlag")
    data class LegalFlagged(val flag: LegalFlag) : PipelineEvent
}
