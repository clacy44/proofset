package io.github.clacy44.creative.pipeline

import java.nio.file.Files
import java.nio.file.Path
import kotlin.streams.asSequence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val STUDIO_PACKAGE = "io.github.clacy44.creative.studio"

/**
 * The pipeline does not depend on the studio. The two used to be Gradle modules, and the compiler enforced that; they
 * are one Gradle project now, in two source folders, so this test does: no file under src/main/kotlin/pipeline may name
 * the studio's package.
 */
class PipelineBoundaryTest {
    private val main: Path = Path.of("src/main/kotlin")
    private val pipelineFolder: Path = main.resolve("pipeline")
    private val studioFolder: Path = main.resolve("studio")

    private fun kotlinFiles(under: Path): List<Path> =
        Files.walk(under).use { files -> files.asSequence().filter { it.toString().endsWith(".kt") }.toList() }

    private fun namesStudio(file: Path): Boolean = STUDIO_PACKAGE in Files.readString(file)

    @Test
    fun `no file of the pipeline refers to the studio`() {
        val pipeline = kotlinFiles(pipelineFolder)
        assertTrue(pipeline.size > 40, "the pipeline's sources should be found under src/main/kotlin/pipeline; found ${pipeline.size}, so the path may be wrong")
        assertEquals(emptyList(), pipeline.filter(::namesStudio).map { it.toString().replace('\\', '/') }, "pipeline files that refer to the studio")
    }

    @Test
    fun `the check can see a reference when there is one, and the studio's files are where it expects them`() {
        val studio = kotlinFiles(studioFolder)
        assertTrue(
            studio.size > 40,
            "the studio's sources should be found under src/main/kotlin/studio; found ${studio.size}"
        )
        assertTrue(
            studio.any(::namesStudio),
            "no studio file names ${STUDIO_PACKAGE}, so the text this test looks for is wrong"
        )
        assertTrue(
            studio.all { "package $STUDIO_PACKAGE" in Files.readString(it) },
            "every file under studio/ declares a studio package"
        )
    }
}
