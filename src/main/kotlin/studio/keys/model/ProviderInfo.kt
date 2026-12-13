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
    /** The model that writes layouts, when this provider is the one that writes them and is available; absent otherwise. */
    val layoutModel: String? = null,
    /** True on the entry of the provider that the setting LAYOUT_PROVIDER names for layouts, whether or not it is available. */
    val writesLayouts: Boolean = false
)
