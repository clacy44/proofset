package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.layout.FinishCase
import io.github.clacy44.creative.pipeline.template.layout.finishCases
import io.github.clacy44.creative.pipeline.template.layout.finishContent
import io.github.clacy44.creative.pipeline.template.layout.finishTemplates
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.plateAcrossWindow
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The finish asks the judges about a document in two parts: what the proof finds in a document alone, and what the picture rules find
 * of it with the product of its content as the picture. Each part is shown here with a document made to carry one known finding, whose
 * sentence is written out by hand, and with the picture the finish gives the rules in each place a product can be.
 */
class FinishFaultsTest {
    private val live = finishCases(finishTemplates().take(3))
        .filter { layoutClassOf(it.template, it.format) in measuredShapes(it.template) }

    private fun foundIn(case: FinishCase, document: CreativeDocument): Set<String> =
        judgedFaults(case.template, case.format, case.content, document, case.context) -
            judgedFaults(case.template, case.format, case.content, case.judged, case.context)

    private fun CreativeDocument.with(slot: String, change: (Layer.Text) -> Layer.Text): CreativeDocument =
        copy(layers = layers.map { if (it is Layer.Text && it.slot == slot) change(it) else it })

    @Test
    fun `a document with a text that does not fit its box, one that is not valid, two lines too close and a plate across the window has each finding, and the judges add only those`() {
        var cases = 0
        var overflowed = 0
        var invalid = 0
        var close = 0
        var across = 0

        for (case in live) {
            val headline = case.judged.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: continue
            val sub = case.judged.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" } ?: continue
            val plate = plateAcrossWindow(case) ?: continue
            cases++

            val overflow = foundIn(case, case.judged.with("headline") { it.copy(height = 1.0) })
            assertEquals(
                setOf("${headline.id}: the text does not fit its box"),
                overflow,
                "${case.where}: a headline in a box one pixel tall"
            )
            overflowed++

            val bad = foundIn(case, case.judged.copy(artboard = case.judged.artboard.copy(safeArea = Insets(-1.0, 0.0, 0.0, 0.0))))
            assertEquals(
                setOf("the layout is not a valid document: artboard safeArea insets must be zero or more, but are -1.0, 0.0, 0.0, 0.0"),
                bad,
                "${case.where}: a safe area with a negative inset"
            )
            invalid++

            val near = foundIn(case, case.judged.with("subheadline") { it.copy(x = headline.x, y = headline.y) })
            assertTrue(
                near.isNotEmpty() && near.all { it.startsWith("copy too close: ") },
                "${case.where}: the subheadline set on the headline: $near"
            )
            close++

            val lying = foundIn(case, plate)
            assertTrue(
                lying.size == 1 && "logo plate" in lying.single() && "lies across" in lying.single(),
                "${case.where}: the plate across the window: $lying"
            )
            across++

            assertEquals(emptySet(), foundIn(case, case.judged), "${case.where}: the document as it is adds nothing to itself")
        }

        println("FINISH FAULTS: $cases sizes, overflow=$overflowed invalid=$invalid close=$close across=$across")
        assertTrue(cases >= 5, "positive control: $cases sizes carry a headline, a subheadline and a plate that can be moved across the window")
    }

    @Test
    fun `the picture the finish gives the rules is the located product of the photograph, else the cut-out the document draws, else none`() {
        val case = live.first()
        val content = finishContent(limit = false)
        val subject = checkNotNull(content.heroSubject)
        val cutOut = Layer.Image(
            id = "cut-1", name = "Product", slot = "product", x = 10.0, y = 20.0, width = 100.0, height = 200.0, asset = "asset/cut-1"
        )
        val second = cutOut.copy(id = "cut-2", asset = "asset/cut-2")
        val hidden = cutOut.copy(visible = false)
        val withLayers = { layers: List<Layer> ->
            case.judged.copy(layers = case.judged.layers.filter { it !is Layer.Image || it.slot != "product" } + layers)
        }

        val scene = finishPictures(content.copy(heroSubject = subject.copy(scene = true)), withLayers(emptyList())).single()
        assertEquals("product 1", scene.label)
        assertEquals(PictureKind.SCENE, scene.facts.kind)
        assertEquals(Frac(subject.x, subject.y, subject.w, subject.h), scene.facts.subject)
        assertEquals(content.hero ?: PROOF_HERO, scene.asset)

        val pack = finishPictures(content.copy(heroSubject = subject.copy(scene = false)), withLayers(emptyList())).single()
        assertEquals(PictureKind.PACK_SHOT, pack.facts.kind)

        val unnamed = finishPictures(content.copy(hero = null, heroSubject = subject), withLayers(emptyList())).single()
        assertEquals(PROOF_HERO, unnamed.asset)

        val cut = finishPictures(content.copy(heroSubject = null), withLayers(listOf(cutOut))).single()
        assertEquals(PictureKind.PRODUCT, cut.facts.kind)
        assertEquals("asset/cut-1", cut.asset)
        assertEquals(Frac(0.0, 0.0, 1.0, 1.0), cut.facts.subject)

        val two = finishPictures(content.copy(heroSubject = null), withLayers(listOf(second, cutOut)))
        assertEquals(listOf("asset/cut-2"), two.map { it.asset }, "two cut-outs: the picture rules are given the first")

        val both = finishPictures(content, withLayers(listOf(cutOut)))
        assertEquals(
            listOf(content.hero ?: PROOF_HERO),
            both.map { it.asset },
            "a located photograph and a cut-out: the photograph is the picture"
        )

        val noCutOut = finishPictures(content.copy(heroSubject = null), withLayers(listOf(hidden))).map { it.asset }
        assertEquals(emptyList(), noCutOut, "a cut-out that is not shown is no picture")
        val nothing = finishPictures(content.copy(heroSubject = null), withLayers(emptyList())).map { it.asset }
        assertEquals(emptyList(), nothing, "no located product and no cut-out: no picture")
    }

    @Test
    fun `the picture rules judge the located product at every size of the three designs that they measure`() {
        var sized = 0

        for (case in live) {
            val pictures = finishPictures(case.content, case.judged)
            assertEquals(1, pictures.size, "${case.where}: one picture")
            sized++
        }

        println("FINISH FAULTS: the located product is judged at $sized sizes")
        assertTrue(sized >= 5, "positive control: $sized sizes are measured")
    }

    @Test
    fun `a finding is the same finding when its sentence differs only in a measured amount`() {
        assertEquals("copy too close: a and b are # px apart", sameFinding("copy too close: a and b are 3.2 px apart"))
        val contrast = "headline: its words have contrast # to 1 where the logo plate lies under them"
        assertEquals(contrast, sameFinding("headline: its words have contrast 1.0 to 1 where the logo plate lies under them"))
        assertEquals(
            "headline: its words have contrast # to 1 and need # to 1",
            sameFinding("headline: its words have contrast 12.5 to 1 and need 4.5 to 1")
        )
        assertEquals("the plate lies # % of it on the picture", sameFinding("the plate lies 40 % of it on the picture"))
        assertEquals("the plate lies #% of it on the picture", sameFinding("the plate lies 40% of it on the picture"))
        assertEquals("rider-1: the words lie on the swath", sameFinding("rider-1: the words lie on the swath"))
        val across = "square logo plate (Social Square 1080x1080): it lies across"
        assertEquals(across, sameFinding(across))
    }

    @Test
    fun `a range of cells is no amount, so two findings that differ only in the cells they name are two findings`() {
        val rows3 = "the product lies in columns 7 to 10 and rows 3 to 10 (counted from 0)"
        val rows7 = "the product lies in columns 7 to 10 and rows 7 to 10 (counted from 0)"
        val low = "the product lies in columns 2 to 1 and rows 3 to 1 (counted from 0)"

        assertEquals(rows3, sameFinding(rows3), "a cell range stays as it is")
        assertTrue(sameFinding(rows3) != sameFinding(rows7), "rows 3 to 10 and rows 7 to 10 are two findings")
        assertEquals(low, sameFinding(low), "a range that ends on 1 stays as it is")
        assertEquals(
            "the product lies in columns 7 to 10 and its contrast is # to 1",
            sameFinding("the product lies in columns 7 to 10 and its contrast is 3.5 to 1")
        )
        assertEquals("columns 7 to 10: contrast # to 1 and rows 2 to 1", sameFinding("columns 7 to 10: contrast 1.0 to 1 and rows 2 to 1"))
    }
}
