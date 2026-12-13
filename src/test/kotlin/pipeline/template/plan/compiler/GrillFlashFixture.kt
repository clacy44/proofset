package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import kotlin.test.assertIs

/**
 * A saved model-written direction (called Grill Flash): the photograph at the bottom of the upright sizes, a diagonal seam with a
 * band, dots and a swath, poster type with a script accent, a square button and a burst badge. Its story used to fall back to the
 * square's virtual frame, because the story had no remap for a photograph at the foot.
 */
internal val grillFlashText: String = """
{"name": "Grill Flash", "idea": "A bold sale poster: the product at the foot of a slanted photograph, the words above it.",
 "direction": {"photo": {"strip": "end", "upright": "bottom"},
  "seam": {"shape": "diagonal", "rise": "end"},
  "riders": [{"kind": "band", "side": "photo", "color": "accent"},
             {"kind": "dots", "side": "ground", "color": "accent", "at": 32, "length": 45, "opacity": 70},
             {"kind": "swath", "side": "corner", "color": "accent", "weight": "wide", "at": 78, "length": 35}],
  "ground": "primary",
  "type": {"set": "poster", "accent": "lastWord", "accentFace": "script", "size": "large"},
  "button": {"shape": "square"},
  "badge": {"shape": "burst", "color": "accent"},
  "style": "bold"}}
""".trimIndent()

/** The answer the strict reader makes of [grillFlashText]. */
internal val grillFlash: DirectedAnswer get() = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(grillFlashText)).value
