package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.seam.heroFacts
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.layout.seam.sheetSeam
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The proof builds each document with the located subject of the picture it measures, so that the document is the one
 * the studio draws: a mark over the product of a single photograph is not drawn, and with no subject every document is
 * what it was.
 */
class PictureSubjectProofTest {
    private val product = migasol.products.first()
    private val content = migasol.content(product, "en")
    private val squares = builtInFormats().filter { layoutClassOf(it) == AspectClass.SQUARE }
    private val located = LabeledFacts("product 1", "hero/located", heroFacts)
    private val cutOut = LabeledFacts("product 1", "hero/cutout", heroFacts.copy(kind = PictureKind.PRODUCT))

    private val marks = listOf(PanelShape.DOTS, PanelShape.HATCH, PanelShape.RAYS)

    /** The example plan with dots, a hatch and rays over the whole picture of its square shape, drawn after the picture. */
    private val marked: Template = compiled(
        basePlan.withShape(AspectClass.SQUARE) { layout ->
            val area = checkNotNull(layout.picture).area
            val own = marks.map { Panel(it, area, Role.ACCENT, 100, true) }

            layout.copy(panels = layout.panels.filter { !it.shape.isMark }.take(MAX_PANELS - own.size) + own)
        }
    )

    @Test
    fun `the facts of a photograph give its subject to the builder, and a cut-out pair gives none`() {
        val subject = assertNotNull(located.facts.heroSubject())
        val frac = checkNotNull(located.facts.subject)

        assertEquals(listOf(heroFacts.width, heroFacts.height), listOf(subject.width, subject.height))
        assertEquals(listOf(frac.x, frac.y, frac.w, frac.h), listOf(subject.x, subject.y, subject.w, subject.h))
        assertNull(cutOut.facts.heroSubject(), "a cut-out pair")
        assertNull(heroFacts.copy(subject = null, kind = PictureKind.SCENE).heroSubject(), "a scene where nothing was located")
    }

    @Test
    fun `a mark over the located product of a single photograph is not drawn in the proof's document, so it covers nothing`() {
        val proof = measurePictureRules(marked, squares, content, migasol.tokens, exampleFonts, listOf(located))

        assertTrue(proof.heroes.isNotEmpty(), "the squares were measured")
        assertTrue(proof.heroes.all { it.covered <= PICTURE_MAX_COVERED }, proof.heroes.map { it.covered }.toString())
        assertEquals(emptyList(), pictureFindings(marked, squares, content, migasol.tokens, exampleFonts, listOf(located)).filter { it.kind == Kind.COVER })

        // The control is the document the proof built before: the same size built with the hero and no subject.
        val before = squares.flatMap { format ->
            val document = checkNotNull(builtFor(marked, format, content.copy(hero = located.asset), migasol.tokens, exampleFonts))
            val window = heroWindowOf(document, AspectClass.SQUARE, format.name, layoutArtboardOf(marked, format))

            heroMeasures(window, listOf(located))
        }

        assertTrue(before.any { it.covered > PICTURE_MAX_COVERED }, "positive control: without the subject a mark covers the product: ${before.map { it.covered }}")
    }

    @Test
    fun `with no subject every document is the document it was`() {
        val pictures = listOf(cutOut)
        val seamed = seamTemplate(sheetSeam(SeamKind.DIAGONAL))

        assertEquals(content.copy(hero = cutOut.asset), content.heroedBy(pictures))
        assertEquals(content, content.heroedBy(emptyList()), "no picture: the content's own hero stays")
        assertEquals(content.copy(hero = PROOF_HERO), content.copy(hero = null).heroedBy(emptyList()), "no picture, no hero: the proof's")
        assertEquals(emptyList(), ownDocuments(pictures))

        for (template in listOf(marked, seamed)) {
            var built = 0

            for (format in squares) {
                val was = builtFor(template, format, content.copy(hero = cutOut.asset), migasol.tokens, exampleFonts)
                val now = builtFor(template, format, content.heroedBy(pictures), migasol.tokens, exampleFonts)

                assertEquals(was, now, "${template.id} ${format.id}")

                if (was != null)
                    built++
            }

            assertTrue(built > 0, "positive control: ${template.id} builds at some size")
        }
    }

    @Test
    fun `a campaign with several located subjects is built, and measured, once per picture`() {
        val second = LabeledFacts("product 2", "hero/second", heroFacts.copy(subject = checkNotNull(heroFacts.subject).copy(x = 0.1)))
        val pictures = listOf(located, second)
        val seamed = seamTemplate(sheetSeam(SeamKind.DIAGONAL))

        assertEquals(pictures, ownDocuments(pictures))
        assertEquals(listOf("product 1", "product 2"), heroWindowsOf(seamed, AspectClass.SQUARE, squares.take(1), content, migasol.tokens, exampleFonts, pictures).map { it.picture })

        val heroes = measurePictureRules(seamed, squares.take(1), content, migasol.tokens, exampleFonts, pictures).heroes

        assertEquals(listOf("product 1", "product 2"), heroes.map { it.label })
    }
}
