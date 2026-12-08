package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.fixtureImages
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolKit
import io.github.clacy44.creative.pipeline.render.textLayer
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the review measures under words is the picture as it is drawn: toned. */
class ToneReviewTest {
    // White words of 14 px over the red half of the picture: 4.0 to 1 against the red itself, which is under the 4.5
    // that small words need, and 8.6 to 1 against the gray that red turns to.
    private fun contrastOver(tone: ImageTone) = review(
        doc(
            480, 320,
            imageLayer("hero", "redblue", 0.0, 0.0, 480.0, 320.0, tone = tone).copy(slot = "hero"),
            textLayer("headline", "Good mornings", 20.0, 20.0, 160.0, 30.0, 14.0, color = "#FFFFFF").copy(
                slot = "headline"
            )
        ),
        migasolContext(fixtureImages), migasolKit
    ).of("text_contrast").single()

    @Test
    fun `words over a picture are judged against its grays when the picture is toned, and against its colors when it is not`() {
        assertEquals(
            Status.WARNING,
            contrastOver(ImageTone()).status,
            "the red under the words is too bright for white"
        )
        assertEquals(
            Status.PASS,
            contrastOver(ImageTone(ToneMode.MONO)).status,
            "the gray that red turns to is dark enough"
        )
    }
}
