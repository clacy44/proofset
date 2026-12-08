package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.events.HeroFailed
import io.github.clacy44.creative.pipeline.events.HeroResolved
import io.github.clacy44.creative.pipeline.events.HeroStarted
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.events.Stage
import io.github.clacy44.creative.pipeline.events.StageFinished
import io.github.clacy44.creative.pipeline.events.StageStarted
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.realApp
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.io.TempDir

/**
 * The steps of a production say "picture", as the screen does; the pipeline's own events keep the command line's words,
 * so the studio words them here.
 */
class PipelineEventMappingTest {
    @TempDir
    lateinit var dir: Path

    private val product = "citrus-sparkling-water"

    private fun said(event: PipelineEvent, origin: AssetOrigin? = null): String {
        val c = realApp(dir).campaigns.require("summer-refresh")
        return forwardPipelineEvent(event, c, { origin }) { it }.message
    }

    @Test
    fun `the step that finds the heroes and each hero's step say picture, not image`() {
        assertEquals(
        "Finding or generating the hero pictures.",
        said(StageStarted(Stage.RESOLVE_HEROES))
    )
        assertEquals("The hero pictures are ready (12 ms).", said(StageFinished(Stage.RESOLVE_HEROES, 12)))
        assertEquals(
            "Looking for the hero picture of Citrus Sparkling Water (1:1).",
            said(HeroStarted(product, "1:1", "placeholder", "a prompt", false))
        )
        assertEquals(
            "The hero picture of Citrus Sparkling Water (1:1) is uploaded by you (5 ms).",
            said(HeroResolved(product, "1:1", HeroSource.SUPPLIED, false, "citrus-sparkling-water/hero.jpg", 5), AssetOrigin.UPLOADED)
        )
        assertEquals("No hero picture for Citrus Sparkling Water (1:1): it could not be made.", said(HeroFailed(product, "1:1", "it could not be made.")))
    }

    @Test
    fun `no step of the hero stage still says hero image`() {
        val all = listOf(
            said(StageStarted(Stage.RESOLVE_HEROES)),
            said(StageFinished(Stage.RESOLVE_HEROES, 1)),
            said(HeroStarted(product, "9:16", "gemini", "p", true)),
            said(HeroResolved(product, "9:16", HeroSource.GENERATED_NOW, true, null, 1)),
            said(HeroFailed(product, "9:16", "x"))
        )
        all.forEach { assertFalse("hero image" in it, it) }
    }
}
