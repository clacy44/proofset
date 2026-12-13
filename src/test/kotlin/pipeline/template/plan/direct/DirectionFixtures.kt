package io.github.clacy44.creative.pipeline.template.plan.direct

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import kotlin.test.assertIs

/** A reference design written as an art direction (src/main/resources/layouts/directions), with the style and density it is the example of. */
class ReferenceDirection(
    val file: String,
    val style: Style,
    val density: Density
) {

    /** The text of the file, as the direction's fixtures write it. */
    val text: String = (ReferenceDirection::class.java.getResourceAsStream("/layouts/directions/$file.json") ?: error("no direction $file"))
        .use { String(it.readAllBytes(), Charsets.UTF_8) }

    /** The answer the strict reader makes of [text]. */
    val answer: DirectedAnswer get() = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text), file).value
}

/**
 * The two loud references with the headline asked to be tilted (src/test/resources/layouts/directions): the red cut and the flash sale as they are
 * written, and type.tilt "tilted" in addition. Each one's twin is the reference of the same name without the suffix.
 */
val tiltedReferenceDirections: List<ReferenceDirection> = listOf(
    ReferenceDirection("ref-5-red-tilted", Style.GEOMETRIC, Density.RICH),
    ReferenceDirection("ref-3-flash-tilted", Style.BOLD, Density.RICH)
)

/** The four reference designs: red geometric, white curved, flash sale and navy. */
val referenceDirections: List<ReferenceDirection> = listOf(
    ReferenceDirection("ref-5-red", Style.GEOMETRIC, Density.RICH),
    ReferenceDirection("ref-4-curve", Style.ORGANIC, Density.BALANCED),
    ReferenceDirection("ref-3-flash", Style.BOLD, Density.RICH),
    ReferenceDirection("ref-2-navy", Style.PHOTO_LED, Density.QUIET)
)
