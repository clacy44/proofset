package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass

/** The key of the direction that decides where the photograph goes in the sizes of this class. */
internal fun AspectClass.photoKey(): String = when (this) {
    AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT -> "photo.upright"
    AspectClass.SQUARE -> "photo.square"
    AspectClass.LANDSCAPE, AspectClass.WIDE -> "photo.end"
    AspectClass.STRIP -> "photo.strip"
}

/** The keys of the direction that decide a fault in a class of size, the photograph's key first. */
private fun classKeys(shape: AspectClass): List<String> = listOf(
    shape.photoKey(),
    "photo.share",
    "arrangement",
    "seam",
    "riders",
    "type.size",
    "button.place",
    "logo.size"
)

/**
 * The keys of the direction that decide a fault in the plan as a whole: its name, its idea, its type, its ground and the
 * tone and mask of its photograph.
 */
private val wholeDesignKeys: List<String> = listOf(
    "name",
    "idea",
    "type.set",
    "type.accent",
    "type.accentFace",
    "ground",
    "photo.tone",
    "photo.mask"
)

/**
 * The keys of the direction that decide a fault of [shape], or of the whole design when [shape] is null. The story is a
 * size of the tall class, so a fault found at the story arrives here as tall.
 */
internal fun keysDeciding(shape: AspectClass?): List<String> = if (shape == null) wholeDesignKeys else classKeys(shape)
