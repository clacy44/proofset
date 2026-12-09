package io.github.clacy44.creative.studio.document.store

import io.github.clacy44.creative.pipeline.document.CreativeDocument

/** A saved document and its [DocStamp], taken from one read of its file. */
data class StampedDocument(
    val document: CreativeDocument,
    val stamp: DocStamp
)
