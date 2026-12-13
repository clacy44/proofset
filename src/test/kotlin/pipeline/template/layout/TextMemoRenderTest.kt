package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.studio.design.picture.MAX_PROMPT_PICTURE_SIDE
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A design to draw: its template and words, the pictures its documents use, and the sizes that are drawn. */
private class ProfileSample(
    val built: Built,
    val images: ImageSource,
    val ids: List<String>
)

private const val THREADS = 3
private const val ROUNDS = 6
private const val BARRIER_SECONDS = 120L
private const val CONTROL_ROUNDS = 50
private const val CONTROL_DRAWS = 20
private const val CONTROL_SIDE = 480
private const val CONTROL_SIZE = 70.0
private const val CONTROL_WIDTH = 440.0
private const val CONTROL_HEADLINE = "Good mornings start here"
private const val CONTROL_TURN = -6.0

/** The three transforms of the control: the scale of 1, a reduction, and the turn of a tilted headline about the middle of the picture. */
private fun controlTransforms(): List<AffineTransform> = listOf(
    AffineTransform(),
    AffineTransform.getScaleInstance(0.4, 0.4),
    AffineTransform.getRotateInstance(Math.toRadians(CONTROL_TURN), CONTROL_SIDE / 2.0, CONTROL_SIDE / 2.0)
)

/** The lines of [laid] drawn under [transform] on a clear picture, as numbers. */
private fun drawnAt(laid: LaidOutText, transform: AffineTransform): IntArray {
    val image = BufferedImage(CONTROL_SIDE, CONTROL_SIDE, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    graphics.transform = transform
    graphics.color = Color.BLACK
    laid.lines.forEachIndexed { index, line -> line.layout.draw(graphics, 20f, 90f + 80f * index) }
    graphics.dispose()

    return pixels(image)
}

/** The picture as numbers, so that two pictures are compared by every pixel. */
private fun pixels(image: BufferedImage): IntArray = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)

/**
 * The text memo and the drawer: the pictures of the documents of both designs at the story, the square, a leaderboard, the mobile
 * banner and the sizes where the headline is turned are the same, pixel for pixel, with no memo, a cold memo and a warm one; and three
 * threads that share one memo and draw at three scales, one of them the turned headlines, draw what each draws alone. The three threads
 * wait at a barrier before every step, so that they build and draw at the same moment.
 */
class TextMemoRenderTest {
    private val formats: List<Format> = builtInFormats()
    private val locale = Locale.forLanguageTag("en")

    private fun subjects(): List<ProfileSample> {
        val example = splitExamples.first { it.brand === exampleBrands.first() }
        val brand = galleryBrands.first { it.id == "strideon" }

        return listOf(
            ProfileSample(
                flashBuilt(),
                example.context("en").images,
                listOf("story", "social-square", "leaderboard", "mobile-banner", "half-page")
            ),
            ProfileSample(
                strideonBuilt(),
                brand.images,
                listOf("story", "social-square", "leaderboard", "mobile-banner", "social-portrait", "half-page", "web-hero")
            )
        )
    }

    private fun documentOf(drawn: ProfileSample, id: String, fonts: FontRegistry): CreativeDocument {
        val format = formats.first { it.id == id }

        val built = drawn.built

        return assertIs<BuildResult.Built>(buildDocument(built.template, format, built.contents.first(), built.tokens, fonts)).document
    }

    private fun pictureOf(drawn: ProfileSample, document: CreativeDocument, fonts: FontRegistry, scale: Double): IntArray =
        pixels(renderDocument(document, RenderContext(drawn.built.tokens, fonts, drawn.images, locale), scale).image)

    private fun turned(document: CreativeDocument): Boolean =
        document.layers.filterIsInstance<Layer.Text>().any { it.slot == "headline" && it.rotation != 0.0 }

    @Test
    fun `the pictures of both designs at the sample of sizes are the same pixel for pixel with no memo, a cold memo and a warm one, and some of them have a turned headline`() {
        var drawnCount = 0
        var turnedCount = 0

        for (drawn in subjects()) {
            val memoFonts = exampleFonts.withTextMemo(TextMemo())

            for (id in drawn.ids) {
                val alone = documentOf(drawn, id, exampleFonts)
                val expected = pictureOf(drawn, alone, exampleFonts, 1.0)
                val cold = pictureOf(drawn, documentOf(drawn, id, memoFonts), memoFonts, 1.0)
                val warm = pictureOf(drawn, documentOf(drawn, id, memoFonts), memoFonts, 1.0)

                assertTrue(expected.contentEquals(cold), drawn.built.name + " " + id + ": a cold memo")
                assertTrue(expected.contentEquals(warm), drawn.built.name + " " + id + ": a warm memo")
                drawnCount++

                if (turned(alone))
                    turnedCount++
            }
        }

        assertTrue(drawnCount >= 10, "positive control: $drawnCount pictures")
        assertTrue(turnedCount >= 1, "positive control: $turnedCount of them have a turned headline")
    }

    @Test
    fun `three threads that share one memo and draw at the scale of 1, at the scale of the look and the turned headlines draw what each draws alone, round after round`() {
        val designs = subjects()
        val jobs = mutableListOf<Pair<ProfileSample, String>>()

        for (drawn in designs)
            for (id in drawn.ids)
                jobs.add(Pair(drawn, id))

        val alone = jobs.map { (drawn, id) -> documentOf(drawn, id, exampleFonts) }
        val turnedJobs = jobs.indices.filter { turned(alone[it]) }

        fun scaleOf(index: Int): Double {
            val format = formats.first { it.id == jobs[index].second }

            return MAX_PROMPT_PICTURE_SIDE.toDouble() / max(format.width, format.height)
        }

        val expectedOne = jobs.indices.map { pictureOf(jobs[it].first, alone[it], exampleFonts, 1.0) }
        val expectedLook = jobs.indices.map { pictureOf(jobs[it].first, alone[it], exampleFonts, scaleOf(it)) }
        val shared = exampleFonts.withTextMemo(TextMemo())
        val pool = Executors.newFixedThreadPool(THREADS)
        val barrier = CyclicBarrier(THREADS)

        assertTrue(turnedJobs.isNotEmpty(), "positive control: turned headlines are drawn")

        // Every step starts at the same moment in all three threads: each waits at the barrier before it builds and draws.
        fun step(i: Int, scale: Double, expected: IntArray): String? {
            barrier.await(BARRIER_SECONDS, TimeUnit.SECONDS)

            val document = documentOf(jobs[i].first, jobs[i].second, shared)
            val picture = pictureOf(jobs[i].first, document, shared, scale)

            return if (picture.contentEquals(expected)) null else jobs[i].first.built.name + " " + jobs[i].second + " at " + scale
        }

        // The turned headlines are fewer than the jobs, so the third thread goes around them to take as many steps.
        val turnedSteps = jobs.indices.map { turnedJobs[it % turnedJobs.size] }

        try {
            val answers = listOf(
                pool.submit(Callable { (1..ROUNDS).flatMap { jobs.indices.mapNotNull { i -> step(i, 1.0, expectedOne[i]) } } }),
                pool.submit(Callable { (1..ROUNDS).flatMap { jobs.indices.mapNotNull { i -> step(i, scaleOf(i), expectedLook[i]) } } }),
                pool.submit(Callable { (1..ROUNDS).flatMap { turnedSteps.mapNotNull { i -> step(i, 1.0, expectedOne[i]) } } })
            ).map { it.get() }

            val message = "the pictures that differ from the ones drawn alone"

            assertEquals(listOf(emptyList<String>(), emptyList(), emptyList()), answers, message)
        } finally {
            pool.shutdown()
        }
    }

    private fun alonePictures(laid: () -> LaidOutText): List<IntArray> = controlTransforms().map { drawnAt(laid(), it) }

    /**
     * The rounds, of [CONTROL_ROUNDS], in which a picture of [headline] drawn in one of three threads at one of three transforms differed
     * from the one drawn alone. With [sharing] the three threads get the SAME laid-out text object from a test-only stand-in for a memo;
     * without it each gets its own, as the real memo hands them out. Each round starts at a barrier and draws [CONTROL_DRAWS] times.
     */
    private fun differingRounds(sharing: Boolean, font: Font, headline: () -> LaidOutText?): Int {
        val transforms = controlTransforms()
        val alone = alonePictures { checkNotNull(headline()) }
        val sharedByRound = ConcurrentHashMap<Int, LaidOutText>()
        val memos = (1..CONTROL_ROUNDS).map { TextMemo() }
        val barrier = CyclicBarrier(THREADS)
        val pool = Executors.newFixedThreadPool(THREADS)

        fun laidFor(round: Int): LaidOutText =
            if (sharing)
                sharedByRound.computeIfAbsent(round) { checkNotNull(headline()) }
            else
                checkNotNull(layoutText(CONTROL_HEADLINE, font, CONTROL_SIZE, CONTROL_WIDTH, memo = memos[round - 1]))

        try {
            val answers = transforms.indices.map { index ->
                pool.submit(Callable {
                    (1..CONTROL_ROUNDS).filter { round ->
                        barrier.await(BARRIER_SECONDS, TimeUnit.SECONDS)

                        val laid = laidFor(round)

                        (1..CONTROL_DRAWS).any { !drawnAt(laid, transforms[index]).contentEquals(alone[index]) }
                    }
                })
            }.map { it.get() }

            return answers.flatten().distinct().size
        } finally {
            pool.shutdown()
        }
    }

    /**
     * The control of the test above, and a test of the memo's texts themselves. A test-only stand-in hands ONE laid-out text to three
     * threads that draw it at the scale of 1, a reduction and a turn; the real memo hands each thread its own. The stand-in's count is
     * printed and not asserted, because whether a draw at one transform changes a layout another thread is drawing depends on the
     * machine and on timing. What is asserted is that the three transforms draw different pictures (so a difference could be seen) and
     * that the texts the memo hands out never differ from the ones drawn alone: a memo that handed out one shared object would fail
     * this.
     */
    @Test
    fun `the control, one laid-out text handed to three threads that draw it at three transforms, is counted against the texts the memo hands out`() {
        val font = exampleFonts.resolve(FontRef("brand:display", 700), exampleBrands.first().tokens).font
        val headline = { layoutText(CONTROL_HEADLINE, font, CONTROL_SIZE, CONTROL_WIDTH) }
        val alone = alonePictures { checkNotNull(headline()) }

        val different = alone.indices.all { one -> alone.indices.all { other -> one == other || !alone[one].contentEquals(alone[other]) } }

        assertTrue(different, "positive control: three different pictures")

        val own = differingRounds(false, font, headline)
        val oneObject = differingRounds(true, font, headline)

        val shared = "one shared laid-out text differs from the ones drawn alone in $oneObject of $CONTROL_ROUNDS rounds"

        println("control: $shared; the memo's own texts in $own of $CONTROL_ROUNDS rounds")
        assertEquals(0, own, "the texts the memo hands out, each its own")
    }
}
