package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ModelListing

/** What [ModelLists.listing] came to: the [listing], and whether the provider was [asked] for it now (not a list kept). */
class ProviderListing(
    val listing: ModelListing,
    val asked: Boolean
)
