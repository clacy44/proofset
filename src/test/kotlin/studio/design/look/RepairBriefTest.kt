package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The request that follows a refusal, built from a small fixed first request so that the prompt of the direction
 * cannot change it (src/test/resources/layout-prompts/repair-by-shape.txt), and the three rules that decide what it
 * says: which faults are told, which shapes are kept, and what an answer may not change in them.
 */
class RepairBriefTest {
    private fun golden(): String =
        (object {}.javaClass.getResourceAsStream("/layout-prompts/repair-by-shape.txt") ?: error("there is no recorded prompt repair-by-shape.txt")).use { String(it.readAllBytes(), Charsets.UTF_8) }

    private fun fault(shape: AspectClass?, sentence: String) = Fault(shape, sentence)

    /**
     * The fixed request of the golden file: two corrections, three kept shapes, five faults in tall (four are told) and
     * two in portrait, with the pieces the picture rules add.
     */
    private fun fixed() = RepairBrief(
        first = "FIRST REQUEST (fixed text for this test): make a layout plan for the campaign.",
        plan = "{\"name\":\"Fixed plan\",\"layouts\":\"the whole plan, as the studio corrected it\"}",
        mends = listOf(
            Mend(
                AspectClass.TALL,
                MendKind.DECOR_OVER_PICTURE,
                "panel 4 now lies behind the picture, so it no longer covers the product."
            ),
            Mend(null, MendKind.NAME, "The name was cut to 32 characters at a word.")
        ),
        kept = setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE),
        faults = listOf(
            fault(AspectClass.TALL, "tall text area: panel 3 crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"),
            fault(AspectClass.TALL, "tall picture (Vertical story 1080x1920): the product is drawn at 9 percent of the height; keep it at 12 or more"),
            fault(AspectClass.PORTRAIT, "portrait picture: opaque panels over it cover 60 percent of it; keep that to 50 or less"),
            fault(AspectClass.TALL, "Vertical story 1080\u00D71920 (tall, en and es-MX, campaign and limit copy): copy too close: cta and legal are 6.4 px apart"),
            fault(AspectClass.TALL, "tall legal area: it is 3 wide and 1 high; use at least 4 wide and 1 high"),
            fault(
                AspectClass.PORTRAIT,
                "Portrait social 1080\u00D71350 (portrait, en, campaign copy): headline: the text does not fit its box"
            ),
            fault(AspectClass.TALL, "tall button: its color, accent, is the color it sits on; use the other color")
        ),
        fitted = listOf("tall", "portrait"),
        windows = listOf(
            "tall: the smallest window that draws the product at the size floor in every size is 4 by 5 cells",
            "portrait: the smallest window that draws the product at the size floor in every size is 5 by 5 cells"
        ),
        ranges = listOf(
            "tall: width over height from 0.6 to 1.4 for every product",
            "portrait: width over height from 0.7 to 1.5 for every product"
        )
    )

    @Test
    fun `the request for the fixed answer is the recorded one, byte for byte`() {
        assertEquals(golden(), fixed().text())
    }

    @Test
    fun `a request tells at most four distinct faults for a shape and twelve in all, and still names every shape that failed`() {
        val faults = planShapes.flatMap { shape -> (1..6).map { fault(shape, "${shape.word} fault number $it") } } + fault(AspectClass.TALL, "tall fault number 1")
        val shown = shownFaults(faults)
        assertEquals(MAX_FAULTS_IN_BRIEF, shown.size)
        assertTrue(planShapes.all { shape -> shown.any { it.shape == shape } }, "every shape that failed is named")

        for (shape in planShapes)
            assertTrue(shown.count { it.shape == shape } <= MAX_FAULTS_PER_SHAPE, shape.word)

        assertEquals(
            shown.map { it.sentence }.distinct(),
            shown.map { it.sentence },
            "a sentence that came twice is told once"
        )
        // Under the cap of twelve the rounds give the first of every shape, then the second of every shape, then the
        // third for the first two.
        assertEquals(listOf(3, 3, 2, 2, 2), planShapes.map { shape -> shown.count { it.shape == shape } })
        val text = RepairBrief("first", "{}", emptyList(), emptySet(), faults).text()
        assertTrue("Faults beyond these are left out of the list" in text, text)
        assertEquals(MAX_FAULTS_IN_BRIEF, text.lines().count { Regex("""\d+\. .* fault number \d+""").matches(it) })
    }

    @Test
    fun `a request that keeps nothing says rewrite these shapes and asks for the whole corrected plan, and one that keeps shapes names them and what is kept besides`() {
        val none = RepairBrief(
            "first",
            "{}",
            emptyList(),
            emptySet(),
            listOf(fault(AspectClass.TALL, "tall text area: it is too small"))
        ).text()
        assertTrue("\nRewrite these shapes:\ntall\n1. tall text area: it is too small\n" in none, none)
        assertTrue(none.endsWith("Return the whole corrected plan as JSON only."), none)
        assertFalse("kept" in none, none)
        assertFalse("The studio made these corrections" in none, none)
        val some = RepairBrief("first", "{}", listOf(Mend(AspectClass.TALL, MendKind.WINDOW_SIZE, "tall window made larger.")), setOf(AspectClass.SQUARE, AspectClass.TALL), listOf(fault(AspectClass.PORTRAIT, "portrait x"))).text()
        assertTrue("- tall: tall window made larger." !in some && "- tall window made larger." in some, "a correction that begins with its shape is not given the shape twice: $some")
        assertTrue("a change you make to them is ignored: tall and square. The type, the type set and the headline accent are kept as they are too." in some, some)
        assertTrue("\nRewrite only these shapes:\nportrait\n1. portrait x\n" in some, some)
        assertTrue(some.endsWith("Return the whole plan as JSON only, with the kept shapes copied unchanged."), some)
    }

    @Test
    fun `the faults of the plan as a whole come first under their own heading, and the shapes follow in the order of the plan`() {
        val text = RepairBrief(
            "first",
            "{}",
            emptyList(),
            emptySet(),
            listOf(
                fault(AspectClass.SQUARE, "square a"),
                fault(null, "type: is arch"),
                fault(AspectClass.TALL, "tall b")
            )
        ).text()
        assertTrue("\nplan\n1. type: is arch\ntall\n1. tall b\nsquare\n1. square a\n" in text, text)
    }

    @Test
    fun `a reason longer than the limit is cut in the request`() {
        val text = RepairBrief("first", "{}", emptyList(), emptySet(), listOf(fault(AspectClass.TALL, "x".repeat(MAX_REASON_LENGTH + 100)))).text()
        assertTrue("1. " + "x".repeat(MAX_REASON_LENGTH) + "\n" in text, text)
    }

    @Test
    fun `an answer that is no plan is repeated with the reasons, as before, and the look repair keeps its form`() {
        val answer = answerRepairText("first", "not json", listOf("one", "two"))
        assertEquals("first\n\nYour previous answer:\nnot json\n\nIt was refused for these reasons:\n1. one\n2. two\n\nReturn the whole corrected plan as JSON only.", answer)
        val look = lookRepairText("first", "{}", listOf("tall picture: x"), listOf("tall"), listOf("tall"))
        assertEquals(
            "first\n\nYour previous answer:\n{}\n\nIt passed every check, and was then looked at as finished pictures; these faults were seen:\n1. " +
                "tall picture: x\nThe studio set zoom and focus of the photograph in tall; change the windows, not zoom or focus.\nMend each fault by keeping what you drew: slide a device along its edge, shrink it or lower its opacity before you move it elsewhere, and leave a device out only when nothing else mends the fault.\nMend only these faults, in the tall shape; write every other shape exactly as it is in your previous answer.\nReturn the whole corrected plan as JSON only.",
            look
        )
    }

    // The drawings of the answer that go with a request.

    private val oneDrawing = listOf("the tall shape at Half-page 300x600")
    private val twoDrawings = listOf("the tall shape at Half-page 300x600", "the square shape at Square social 1080x1080")

    @Test
    fun `a request after a refusal tells what its first pictures are only when drawings go with it, in the plural and the singular`() {
        val mend = Mend(null, MendKind.NAME, "The name was cut to 32 characters at a word.")
        val faults = listOf(fault(AspectClass.TALL, "tall x"))
        fun request(rendered: List<String>) = RepairBrief("first", "{}", listOf(mend), setOf(AspectClass.SQUARE), faults, rendered = rendered).text()

        assertFalse("pictures sent with this request" in request(emptyList()), "no drawing, no paragraph")
        assertFalse("picture sent with this request" in request(emptyList()))
        val plural =
            "The first 2 pictures sent with this request are your previous answer as the studio corrected and drew it: picture 1 is the tall shape at Half-page 300x600, picture 2 the square shape at Square social 1080x1080. " +
                "Gray boxes stand in for the logo and for words this request does not send; they are not faults. " +
                "The pictures after them are the campaign's photographs, as in the first request. " +
                "Look at the drawings before you mend: they show the faults named below."
        val singular =
            "The first picture sent with this request is your previous answer as the studio corrected and drew it: it is the tall shape at Half-page 300x600. " +
                "Gray boxes stand in for the logo and for words this request does not send; they are not faults. " +
                "The pictures after it are the campaign's photographs, as in the first request. " +
                "Look at the drawing before you mend: it shows the faults named below."
        val two = request(twoDrawings)
        val one = request(oneDrawing)
        assertTrue("\n- The name was cut to 32 characters at a word.\n$plural\nThese shapes passed every check" in two, two)
        assertTrue("\n- The name was cut to 32 characters at a word.\n$singular\nThese shapes passed every check" in one, one)
        assertEquals(request(emptyList()), two.replace("$plural\n", ""), "the paragraph is the only difference")
    }

    @Test
    fun `a look repair tells what its first pictures are after the faults it lists, only when drawings go with it`() {
        val sentences = listOf("tall picture: x")
        val without = lookRepairText("first", "{}", sentences, listOf("tall"), listOf("tall"))
        assertFalse("pictures sent with this request" in without || "picture sent with this request" in without, without)
        val plural =
            "The first 2 pictures sent with this request are your previous answer as the studio drew it: picture 1 is the tall shape at Half-page 300x600, picture 2 the square shape at Square social 1080x1080. " +
                "Gray boxes stand in for the logo and for words this request does not send; they are not faults. " +
                "The pictures after them are the campaign's photographs, as in the first request. " +
                "Look at the drawings before you mend: they show the faults named above."
        val singular =
            "The first picture sent with this request is your previous answer as the studio drew it: it is the tall shape at Half-page 300x600. " +
                "Gray boxes stand in for the logo and for words this request does not send; they are not faults. " +
                "The pictures after it are the campaign's photographs, as in the first request. " +
                "Look at the drawing before you mend: it shows the faults named above."
        val two = lookRepairText("first", "{}", sentences, listOf("tall"), listOf("tall"), twoDrawings)
        val one = lookRepairText("first", "{}", sentences, listOf("tall"), listOf("tall"), oneDrawing)
        assertTrue("\n1. tall picture: x\n$plural\nThe studio set zoom and focus" in two, two)
        assertTrue("\n1. tall picture: x\n$singular\nThe studio set zoom and focus" in one, one)
        assertEquals(without, two.replace("$plural\n", ""), "the paragraph is the only difference")
    }

    // The shapes that are kept.

    private val arch: LayoutPlan get() = checkNotNull(builtInPlan("arch"))
    private val diagonal: LayoutPlan get() = checkNotNull(builtInPlan("diagonal"))

    @Test
    fun `a shape is kept only when no fault is under it, the plan compiled, and no fault is about the plan as a whole other than its name or idea`() {
        val faults = listOf(fault(AspectClass.TALL, "tall x"), fault(AspectClass.PORTRAIT, "portrait y"))
        assertEquals(setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE), keptShapes(faults, compiled = true))
        assertEquals(emptySet(), keptShapes(faults, compiled = false), "the picture rules and the proof did not run on a plan that did not compile")
        assertEquals(emptySet(), keptShapes(faults + fault(null, "type: is arch; this candidate's family is orbit"), compiled = true), "every shape was judged against the wrong family")
        assertEquals(
            setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE),
            keptShapes(faults + fault(null, "name: has 2 characters; use 3 to 32 letters"), compiled = true), "a name is the model's to mend and changes no shape"
        )
        assertEquals(planShapes.toSet(), keptShapes(emptyList(), compiled = true))
    }

    @Test
    fun `a sentence is filed under the shape it begins with, and a sentence that begins with none is the plan's`() {
        assertEquals(AspectClass.TALL, shapeOfSentence("tall text area: panel 3 crosses it"))
        assertEquals(AspectClass.SQUARE, shapeOfSentence("square panel 1 (Square social 1080x1080): it covers 8% of product 1"))
        assertEquals(AspectClass.SKYSCRAPER, shapeOfSentence("skyscraper: x"))
        assertEquals(null, shapeOfSentence("type: is \"arch\""))
        assertEquals(null, shapeOfSentence("name: has 2 characters"))
        assertEquals(
            null,
            shapeOfSentence("Square social 1080\u00D71080 (square, en, campaign copy): legal: x"),
            "a proof sentence is filed by the proof, with its size"
        )
        assertEquals(null, shapeOfSentence("tallest: x"))
    }

    @Test
    fun `the rules are judged shape by shape, so that a wrong number in one shape does not hide the faults of the others`() {
        val tall = arch.layouts.tall
        val badNumber = tall.copy(text = tall.text.copy(area = tall.text.area.copy(x = 13)))
        val portrait = arch.layouts.portrait
        val tooSmall = portrait.copy(legal = portrait.legal.copy(area = portrait.legal.area.copy(w = 1, h = 1)))
        val plan = arch.copy(layouts = arch.layouts.copy(tall = badNumber, portrait = tooSmall))
        // checkPlan stops after the numbers when any is wrong: it names the tall shape's number and not the portrait's
        // area.
        assertTrue(checkPlan(plan).none { it.startsWith("portrait ") }, checkPlan(plan).toString())
        val faults = rulesFaults(plan)
        assertTrue(
            faults.any { it.shape == AspectClass.TALL && "text area" in it.sentence },
            faults.map { it.sentence }.toString()
        )
        assertTrue(
            faults.any { it.shape == AspectClass.PORTRAIT && "legal area" in it.sentence },
            faults.map { it.sentence }.toString()
        )
        assertTrue(faults.all { it.shape == shapeOfSentence(it.sentence) })
        assertEquals(
            checkPlan(plan).toSet() - faults.map { it.sentence }.toSet(),
            emptySet(),
            "nothing the whole plan's check says is lost"
        )
        assertEquals(emptyList(), rulesFaults(arch), "a plan that passes has no fault")
    }

    @Test
    fun `a name that is too short is a fault of the plan and not of a shape`() {
        val faults = rulesFaults(arch.copy(name = "ab"))
        assertEquals(listOf<AspectClass?>(null), faults.map { it.shape })
        assertTrue(faults.single().sentence.startsWith("name:"))
    }

    // The shapes that are kept stay as they were.

    @Test
    fun `the shapes that are kept are the previous plan's, byte for byte, and so are its family, its type set and its headline accent, whatever the answer changed`() {
        val previous = arch.copy(headlineAccent = HeadlineAccent.FIRST_LINE, typeSet = TypeSet.POSTER)
        // The next answer changes square and tall (the tall one is to be mended), the family, the type set, the accent
        // and the name.
        val answer = diagonal.copy(
            name = "Next Name",
            idea = "Next idea",
            headlineAccent = HeadlineAccent.NONE,
            typeSet = TypeSet.CAPS
        )
        val kept = setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE)
        val merged = keepShapes(previous, answer, kept)

        for (shape in kept)
            assertEquals(
                encodeShape(checkNotNull(previous.layouts[shape])),
                encodeShape(checkNotNull(merged.layouts[shape])),
                shape.word
            )

        for (shape in planShapes - kept)
            assertEquals(
                encodeShape(checkNotNull(answer.layouts[shape])),
                encodeShape(checkNotNull(merged.layouts[shape])),
                shape.word
            )

        assertEquals(PlanType.ARCH, merged.type)
        assertEquals(TypeSet.POSTER, merged.typeSet)
        assertEquals(HeadlineAccent.FIRST_LINE, merged.headlineAccent)
        assertEquals("Next Name", merged.name)
        assertEquals("Next idea", merged.idea)
        assertNotEquals(
            encodeShape(arch.layouts.tall),
            encodeShape(diagonal.layouts.tall),
            "the two plans differ, or this test shows nothing"
        )
    }
}
