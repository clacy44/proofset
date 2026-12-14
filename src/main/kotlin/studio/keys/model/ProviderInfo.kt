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
    val writesLayouts: Boolean = false,
    /**
     * The model this provider writes designs with when a request chooses it: present when its key can be sent and its
     * model name can go into a request, whether or not LAYOUT_PROVIDER names it.
     */
    val designModel: String? = null
)
