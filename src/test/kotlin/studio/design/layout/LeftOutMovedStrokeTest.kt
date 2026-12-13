package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.layout.seam.leftOut
import io.github.clacy44.creative.pipeline.template.plan.fit.wordsCases
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The lines a template leaves out ([leftOutOf]): a stroke that stands in another corner is drawn, so it is no line left out. */
@Tag("slow")
class LeftOutMovedStrokeTest {
    @TempDir
    lateinit var dir: Path

    private val case = wordsCases().first { it.name == "ref-3-flash migasol photograph" }

    @Test
    fun `a stroke that stands in another corner is not told as left out, and a line that is left out still is`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val format = case.formats.first { it.id == "large-rectangle" }
        // The control needs a line that is left out next to a stroke that moved; with the legal line's room the line is kept at this size, so the fixture is built without it.
        val built = assertIs<BuildResult.Built>(
            buildDocumentWith(case.given.template, format, judging.plan.context.marketContent, case.brand.tokens, exampleFonts, BuildOptions().withoutLegalRoom())
        )
        val dropped = built.document.origin?.dropped.orEmpty()

        assertTrue(
            dropped.any { it.slot == "rider-1" && it.reason.startsWith(STROKE_MOVED) },
            "positive control: the build lists the first rider's stroke as moved: ${dropped.map { it.slot to it.reason }}"
        )
        assertTrue(dropped.any { it.slot == "legal" }, "positive control: the build leaves the legal line out")
        assertEquals(setOf("legal"), built.document.origin?.leftOut()?.toSet(), "the moved stroke is not told as left out, the legal line is")
        assertEquals(emptySet(), leftOutOf(case.given.template, listOf(format), judging.plan), "with the legal line's room the line is kept at this size, so nothing is told")
    }
}
