package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.finishCases
import io.github.clacy44.creative.pipeline.template.layout.finishContext
import io.github.clacy44.creative.pipeline.template.layout.finishTemplates
import io.github.clacy44.creative.pipeline.template.layout.productBoxes
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val coffee = galleryBrands.single { it.id == "ember-hill-coffee" }

private const val TOP_BAND = 333.6
private const val FOOT_BAND = 448.8

/** A story, 1080 by 1920, with the bands the apps cover at the top and at the foot, and one photograph that fills it. */
private fun story(subject: HeroSubject?, vararg more: Layer): CreativeDocument {
    val photograph = imageLayer("hero", "hero/slow-mornings", 0.0, 0.0, 1080.0, 1920.0).copy(slot = "hero")
    val document = doc(1080, 1920, photograph, *more)

    return document.copy(
        artboard = document.artboard.copy(safeArea = Insets(TOP_BAND, 64.8, FOOT_BAND, 64.8)),
        origin = Origin(templateId = "t", formatId = "story", productId = "p", locale = "en", heroSubject = subject)
    )
}

private fun subjectAt(y: Double, h: Double) = HeroSubject(width = 1080, height = 1920, x = 0.3, y = y, w = 0.4, h = h, scene = true)

/**
 * Where the product stands against the bands the apps cover: said as a check of its own, from the document alone (its safe area, its product layers and the located subject its
 * origin carries).
 */
class ProductSafeAreaTest {
    private fun reviewed(document: CreativeDocument): List<CheckOutcome> = review(document, coffee.context("en"), coffee.kit).of("product_safe_area")

    @Test
    fun `a product that runs under the top band is a warning with the whole pixels it runs under, and one that stands between the bands passes`() {
        val under = reviewed(story(subjectAt(y = 0.10, h = 0.30))).single()

        assertEquals(Status.WARNING, under.status)
        assertEquals("The product runs ${(TOP_BAND - 0.10 * 1920).roundToInt()} px under the band the app covers at the top.", under.message)

        val between = reviewed(story(subjectAt(y = 0.25, h = 0.45))).single()

        assertEquals(Status.PASS, between.status, "control: the same photograph with the product between the bands")
        assertEquals("The product stands inside the safe area.", between.message)
    }

    @Test
    fun `a product that runs under the band at the foot is told at the foot, and one under both bands is told twice`() {
        val foot = reviewed(story(subjectAt(y = 0.60, h = 0.35))).single()

        assertEquals("The product runs ${(0.95 * 1920 - (1920 - FOOT_BAND)).roundToInt()} px under the band the app covers at the foot.", foot.message)

        val both = reviewed(story(subjectAt(y = 0.05, h = 0.90)))

        assertEquals(setOf("top", "foot"), both.map { it.message.substringAfterLast("covers at the ").removeSuffix(".") }.toSet())
    }

    @Test
    fun `a photograph whose product was not located is not checked against the bands, and a size with no band makes no claim`() {
        val unlocated = reviewed(story(subject = null)).single()

        assertEquals(Status.NOT_CHECKED, unlocated.status)
        assertEquals("The product was not located in this photograph, so its place against the bands is not checked.", unlocated.message)

        val plain = story(subjectAt(y = 0.10, h = 0.30))
        val usual = plain.copy(artboard = plain.artboard.copy(safeArea = defaultSafeArea(1080, 1920)))

        assertTrue(reviewed(usual).isEmpty(), "control: the same product at a size whose safe area is the usual margin")
    }

    @Test
    fun `a cut-out product is read at the box of its own layer`() {
        val cutOut = imageLayer("product", "hero/slow-mornings", 300.0, 100.0, 400.0, 600.0).copy(slot = "product")
        val outcome = reviewed(story(subject = null, cutOut)).single()

        assertEquals("The product runs ${(TOP_BAND - 100.0).roundToInt()} px under the band the app covers at the top.", outcome.message)
    }

    @Test
    fun `the story of a live design is told what its product box says, at every size with bands`() {
        val brand = galleryBrands.first { it.id == "strideon" }
        var under = 0
        var inside = 0
        val rows = mutableListOf<String>()

        for (case in finishCases(finishTemplates().take(3))) {
            val safe = case.first.document.artboard.safeArea
            val usual = defaultSafeArea(case.format.width, case.format.height)

            if (safe.top <= usual.top + 1.0 && safe.bottom <= usual.bottom + 1.0)
                continue

            val outcomes = review(case.first.document, finishContext(), brand.kit).of("product_safe_area")
            val boxes = productBoxes(case.first.document, case.content)
            val top = boxes.maxOfOrNull { safe.top - it.y } ?: 0.0
            val foot = boxes.maxOfOrNull { it.y + it.height - (case.format.height - safe.bottom) } ?: 0.0
            val expected = listOfNotNull(
                "The product runs ${top.roundToInt()} px under the band the app covers at the top.".takeIf { top > 1.0 && safe.top > usual.top + 1.0 },
                "The product runs ${foot.roundToInt()} px under the band the app covers at the foot.".takeIf { foot > 1.0 && safe.bottom > usual.bottom + 1.0 }
            ).ifEmpty { listOf("The product stands inside the safe area.") }

            assertEquals(expected.toSet(), outcomes.map { it.message }.toSet(), case.where)

            if (expected.first().contains("runs"))
                under++
            else
                inside++

            rows += "${case.where}: ${outcomes.map { it.message }}"
        }

        File("build/probe").also { it.mkdirs() }.resolve("product-safe-area.txt").writeText("under=$under inside=$inside\n" + rows.joinToString("\n"))
        assertTrue(under + inside > 0, "positive control: $under under a band, $inside inside, at sizes with bands")
    }
}
