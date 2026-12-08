package io.github.clacy44.creative.pipeline.template.plan.model

/** What a product photograph is, as the studio measures it: a product standing on a plain ground, or anything else. */
enum class PictureKind {
    PACK_SHOT,
    SCENE,

    /**
     * A product cut out and placed on its own backdrop: its place is exact (the cut-out's rectangle); the rules and the
     * fit treat it as a pack shot, and it has no plain ground.
     */
    PRODUCT,
}
