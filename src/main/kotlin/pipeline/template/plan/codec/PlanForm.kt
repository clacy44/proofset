package io.github.clacy44.creative.pipeline.template.plan.codec

/**
 * The two forms in which a plan's text is read. A form withholds keys per class, at any depth: a key that a form
 * withholds from a class is refused as an unknown key where it stands, and the sentence that refuses it leaves it out of
 * the list of keys. A model's plain answer does not carry the art direction a plan was expanded from (the directed
 * answer has its own type and reader, DirectionDecode.kt), nor the rows of its story that the fit of the words sets, nor the wide and strip layouts of a plan, nor the seam and
 * riders of a shape; the studio stores them and reads them back.
 */
enum class PlanForm(internal val withheld: Map<String, Set<String>>) {
    /** What a model answers, or a person imports: the keys the prompt does not describe are refused as unknown keys. */
    ANSWER(
        mapOf(
            "LayoutPlan" to setOf("direction", "storyRows", "storyAtFoot", "storyAtTop", "storyCrop", "storyLogoScale", "pictureAnchors"),
            "PlanLayouts" to setOf("wide", "strip"),
            "ShapeLayout" to setOf("seam", "riders")
        )
    ),

    /** What the studio stores and reads back: every key of a plan is read. */
    STORED(emptyMap())
}
