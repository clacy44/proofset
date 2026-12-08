package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Badge
import io.github.clacy44.creative.pipeline.template.plan.Button
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.MAX_TILT
import io.github.clacy44.creative.pipeline.template.plan.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.MIN_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.minimumButtonArea
import io.github.clacy44.creative.pipeline.template.plan.minimumLegalArea
import io.github.clacy44.creative.pipeline.template.plan.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Check 9 and the rule that a plan which passed the checks never makes the compiler or the engine throw: plans drawn at
 * random, kept when the checks pass, are compiled and built at several sizes; each must compile to a template with no
 * problems and build to a valid document or fail with a sentence.
 */
class PlanRobustnessTest {
    private val random = Random(20261205)

    private fun area(minW: Int, minH: Int): Area {
        val w = random.nextInt(minW, GRID + 1)
        val h = random.nextInt(minH, GRID + 1)
        return Area(random.nextInt(0, GRID - w + 1), random.nextInt(0, GRID - h + 1), w, h)
    }

    private fun looseArea(): Area = Area(
        random.nextInt(-6, GRID),
        random.nextInt(-6, GRID),
        random.nextInt(1, 25),
        random.nextInt(1, 25)
    )

    private inline fun <reified T : Enum<T>> pick(): T = enumValues<T>().let { it[random.nextInt(it.size)] }

    private fun Area.touches(other: Area) = x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h

    /**
     * An area of at least [minW] by [minH] that touches none of [apart], after a few tries; null when none was found.
     */
    private fun areaApart(minW: Int, minH: Int, apart: List<Area>): Area? = (1..60).firstNotNullOfOrNull { area(
        minW,
        minH
    ).takeIf { a -> apart.none { a.touches(it) } } }

    private fun randomShape(shape: AspectClass): ShapeLayout? {
        val text = checkNotNull(minimumTextArea[shape])
        val legal = checkNotNull(minimumLegalArea[shape])
        val button = checkNotNull(minimumButtonArea[shape])
        val textArea = area(text.cols, text.rows)
        val legalArea = areaApart(legal.cols, legal.rows, listOf(textArea)) ?: return null
        val buttonArea = if (random.nextBoolean()) null else areaApart(button.cols, button.rows, listOf(textArea, legalArea)) ?: return null
        val copy = listOfNotNull(textArea, legalArea, buttonArea)
        val badgeArea = if (shape == AspectClass.SKYSCRAPER || random.nextBoolean()) null else areaApart(1, 1, copy)
        val picture = if (random.nextInt(5) == 0) null else {
            val window = (1..60).map { Area(random.nextInt(-3, GRID), random.nextInt(-3, GRID), random.nextInt(2, 19), random.nextInt(2, 19)) }.firstOrNull { w -> copy.none { w.touches(it) } }
            window?.let { Picture(it, pick(), pick(), random.nextInt(MIN_ZOOM, MAX_ZOOM + 1)) }
        }
        val panels = List(random.nextInt(0, MAX_PANELS + 1)) {
            val frame = (1..60).map { looseArea() }.firstOrNull { p -> copy.none { p.touches(it) } } ?: looseArea()
            Panel(pick(), frame, pick(), random.nextInt(MIN_OPACITY, MAX_OPACITY + 1), random.nextBoolean())
        }
        return ShapeLayout(
            background = pick(),
            panels = panels,
            picture = picture,
            text = TextBlock(textArea, pick(), pick(), pick(), pick()),
            button = Button(buttonArea, pick(), pick(), pick()),
            legal = LegalBlock(legalArea),
            logo = PlanLogo(pick(), pick()),
            badge = badgeArea?.let { Badge(it, pick(), pick(), random.nextInt(-MAX_TILT, MAX_TILT + 1)) }
        )
    }

    /** A shape layout that passes the checks, drawn at random: the first of up to a few thousand tries. */
    private fun passingShape(shape: AspectClass): ShapeLayout? {
        repeat(20_000) {
            val candidate = randomShape(shape) ?: return@repeat
            if (checkPlan(basePlan.withShape(shape) { candidate }).isEmpty()) return candidate
        }
        return null
    }

    private fun randomPlan(): LayoutPlan {
        val shapes = planShapes.associateWith { checkNotNull(passingShape(it)) { "no random layout for ${it.word} passed the checks" } }
        return LayoutPlan(
            "Random Plan",
            "",
            pick(),
            PlanLayouts(
                shapes.getValue(AspectClass.SKYSCRAPER),
                shapes.getValue(AspectClass.TALL),
                shapes.getValue(AspectClass.PORTRAIT),
                shapes.getValue(AspectClass.SQUARE),
                shapes.getValue(AspectClass.LANDSCAPE)
            )
        )
    }

    @Test
    fun `a plan drawn at random that passes the checks compiles to a template with no problems and builds to valid documents or fails with a sentence, and never throws`() {
        val formats = builtInFormats().filter { it.id in setOf("story", "medium-rectangle", "skyscraper", "social-landscape", "social-portrait", "leaderboard", "billboard") }
        var built = 0
        var failed = 0
        repeat(40) { n ->
            val plan = randomPlan()
            assertEquals(emptyList(), checkPlan(plan), "plan $n")
            val template = assertIs<PlanOk<*>>(compilePlan(plan, "made-random"), "plan $n").value as Template
            assertEquals(emptyList(), templateProblems(template), "plan $n")
            assertEquals(template, (compilePlan(plan, "made-random") as PlanOk<*>).value)
            for (format in formats) for (copy in listOf(false, true)) {
                val base = migasol.content(migasol.products.first(), "en")
                val content = if (copy) limitCopy(base) else base
                when (val result = buildDocument(template, format, content, migasol.tokens, exampleFonts)) {
                    is Built -> { built++; assertEquals(emptyList(), validateDocument(result.document), "plan $n ${format.id}") }
                    else -> failed++
                }
            }
        }
        assertTrue(built > 0, "no random plan built at all")
    }
}
