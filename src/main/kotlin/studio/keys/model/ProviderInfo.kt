package io.github.clacy44.creative.studio.keys.model

import kotlinx.serialization.Serializable

@Serializable
data class ProviderInfo(
    val id: String,
    val available: Boolean,
    val usesReference: Boolean,
    val model: String?,
    val isPlaceholder: Boolean,
    val note: String,
    /** The model that writes layouts, when this provider is available and can; absent otherwise. */
    val layoutModel: String? = null
)
