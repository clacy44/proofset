package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.FOLLOW_GAP_FLOOR_PX
import io.github.clacy44.creative.pipeline.template.layout.PLATE_GAP_NOTE
import io.github.clacy44.creative.pipeline.template.layout.PLATE_ROOM_NOTE
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinished
import io.github.clacy44.creative.pipeline.template.layout.closerCarried
import io.github.clacy44.creative.pipeline.template.layout.closerDrawn
import io.github.clacy44.creative.pipeline.template.layout.finishDecided
import io.github.clacy44.creative.pipeline.template.layout.tiltDecided
import io.github.clacy44.creative.pipeline.template.layout.endsOnOneWord
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.production.withSplit
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The environment variable that names a recorded workspace; the test is skipped without it. */
private const val WORKSPACE_VARIABLE = "FINISH_WORKSPACE"

/** The environment variable that names the file, under build/finish-kept, that holds the table. */
private const val LABEL_VARIABLE = "FINISH_LABEL"

/** The recorded job of each campaign of the live run, and the saved designs of each. */
private val recordedDesigns = mapOf(
    "job_h46dnblmplqv" to listOf("made-ie9eseh6", "made-mufp1fmj", "made-qb1btoga"),
    "job_rj9g4dr68t26" to listOf("made-afxmllpj", "made-fyqcgpsp", "made-t3eqwngr")
)

/**
 * Which of the finishing trials the studio keeps at every size of the saved designs of a recorded live run: the plate's room, the
 * words' gap from the plate, and the polish of the words. The table (build/finish-kept/<label>.txt) has one row for each design and
 * size, so that the same run on two trees says which finish a change lost.
 */
@Tag("slow")
class FinishKeptTest {
    @TempDir
    lateinit var dir: Path

    private fun copyOf(source: Path, target: Path): Path {
        Files.walk(source).use { paths ->
            paths.forEach { path ->
                val to = target.resolve(source.relativize(path).toString().replace('\\', '/'))

                if (Files.isDirectory(path)) Files.createDirectories(to) else Files.copy(path, to)
            }
        }

        return target
    }

    /**
     * Whether the legal line of [document] stands under its button nearer than the floor, or its subheadline ends on one word: what the polish of
     * the words mends.
     */
    private fun polishLeft(document: CreativeDocument, context: RenderContext): Boolean {
        val button = document.layers.firstOrNull { it is Layer.Cta }
        val legal = document.layers.firstOrNull { it.slot == "legal" }
        val gap = if (button != null && legal != null) legal.y - (button.y + button.height) else null

        val near =
            gap != null &&
            gap >= -0.5 &&
            gap < FOLLOW_GAP_FLOOR_PX - 0.5 &&
            legal!!.x < button!!.x + button.width &&
            button.x < legal.x + legal.width

        val sub = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" }
        val one = sub != null && endsOnOneWord(sub, measureLayer(sub, context).text?.lineWidths.orEmpty(), context)

        return near || one
    }

    @Test
    fun `the finishes kept at every size of the saved designs of a live run are tabled`() {
        val named = System.getenv(WORKSPACE_VARIABLE)
        assumeTrue(named != null, "Set $WORKSPACE_VARIABLE to a recorded workspace.")
        val label = System.getenv(LABEL_VARIABLE) ?: "kept"
        val copy = copyOf(Path.of(checkNotNull(named)), dir.resolve("workspace"))
        val app = StudioApp(StudioConfig(copy, DEFAULT_PORT, null, examplesFolder), emptyMap())
        val jobs = recordedJobs(Path.of(named)).associateBy { it.id }
        val rows = mutableListOf<String>()
        var sizes = 0
        var room = 0
        var gap = 0
        var polished = 0
        var polishStill = 0

        for ((jobId, designs) in recordedDesigns) {
            val recorded = checkNotNull(jobs[jobId]) { "the workspace has no recorded job $jobId" }
            val campaign = app.campaigns.all().first { it.brief.message == recorded.message }
            val product = campaign.brief.products.first()
            val locale = campaign.copy.keys.firstOrNull() ?: "en"
            val formats = builtInFormats().filter { it.id in campaign.formatIds }
            val brand = runBlocking { app.renderContexts.forBrand(campaign.brandId) }
            val context = brand.context(locale)
            val message = checkNotNull(localizedMessages(toBrief(campaign))[locale])
            val split = app.assets.splitPictures(campaign, product.id)
            val hero = campaign.media[product.id]?.heroAssetId ?: split?.backdropId
            val subject = if (split == null) app.heroSubjects.of(brand.images, hero) else null
            val content = campaignContent(campaign, product, locale, message, brand.kit.brand.adCopy)
                .copy(hero = hero, heroSubject = subject)
                .withSplit(split)

            for (design in designs) {
                val template = app.layoutChoice.templateFor(design, campaign.brandId, true)

                for (format in formats) {
                    val key = app.docKeys.canonicalKey(campaign.id, DocKey(product.id, format.id, locale))
                    val fresh = runBlocking { app.documentBuilder.freshDocument(campaign, key, design, allowCandidate = true) }
                    val finished = buildDocumentFinished(template, format, content, brand.tokens, brand.fonts)

                    assertEquals(fresh, finished, "$design ${format.id}: the studio's build and the finish read here are one")
                    val document = (finished as? BuildResult.Built)?.document

                    if (document == null) {
                        rows += "$jobId $design ${format.id}: cannot be built"
                        continue
                    }

                    val refusals = mutableListOf<String>()
                    val options = BuildOptions()
                    val start = tiltDecided(template, format, content, brand.tokens, brand.fonts, options)
                    val crop = (start as? BuildResult.Built)?.document?.let(::closerDrawn)
                    val build = { asked: BuildOptions ->
                        val trial = tiltDecided(template, format, content, brand.tokens, brand.fonts, asked.withoutCloser())

                        if (crop == null) trial else closerCarried(template, format, content, trial, crop, asked.counts)
                    }
                    val kept = finishDecided(template, start, options, content, format, context, build) { kind, word ->
                        refusals += "$kind: $word"
                    }
                    assertEquals(finished, kept)
                    val plateNote = document.origin?.plateNote.orEmpty()
                    val roomed = PLATE_ROOM_NOTE in plateNote
                    val gapped = PLATE_GAP_NOTE in plateNote
                    val note = document.origin?.polishNote
                    val left = polishLeft(document, context)
                    sizes++

                    if (roomed)
                        room++

                    if (gapped)
                        gap++

                    if (note != null)
                        polished++

                    if (left)
                        polishStill++

                    rows += "$jobId $design ${format.id}: room=$roomed gap=$gapped polishNote=${note != null} polishLeft=$left plateNote=$plateNote polishText=${note.orEmpty()} refused=$refusals"
                }
            }
        }

        val out = Files.createDirectories(Path.of("build/finish-kept"))
        Files.writeString(out.resolve("$label.txt"), rows.joinToString("\n") + "\n")
        println("FINISH-KEPT $label sizes=$sizes room=$room gap=$gap polishNote=$polished polishLeft=$polishStill")
        assertTrue(sizes >= 100, "the table has $sizes sizes")
    }
}
