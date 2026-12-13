package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.BadgeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoShare
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.StripSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densityProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleProblems
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.layout.seam.washBandCount
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.studio.design.layout.planDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val roomy = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)
private val banners = listOf(AspectClass.WIDE, AspectClass.STRIP)

private fun kindSideColor(rider: Rider): Triple<RiderKind, RiderSide, Role> = Triple(rider.kind, rider.side, rider.color)

private fun LayoutPlan.of(shape: AspectClass): ShapeLayout = checkNotNull(layouts[shape]) { "no layout for ${shape.name}" }

private fun Area.mirroredRows(): Area = Area(x, GRID - y - h, w, h)

private fun Area.mirroredColumns(): Area = Area(GRID - x - w, y, w, h)

/**
 * The laws that expand an art direction into a plan: every class written, the plan rules satisfied, the mirrors exact,
 * the type law, the systems.
 */
class LawExpansionTest {
    /**
     * The sentences the plan rules give for every shape the plan writes, and for the wide and the strip the bounds and
     * the separation, which the rules do not measure yet.
     */
    private fun problems(plan: LayoutPlan): List<String> = checkPlan(plan) + banners.flatMap { bannerProblems(it, plan.of(it)) }

    private fun bannerProblems(shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
        val named = listOfNotNull(
            "text" to layout.text.area,
            "legal" to layout.legal.area,
            layout.button.area?.let { "button" to it },
            layout.badge?.let { "badge" to it.area }
        )

        for ((name, area) in named)
            if (area.x < 0 || area.y < 0 || area.x + area.w > GRID || area.y + area.h > GRID)
                add("${shape.name.lowercase()} ${name}: ${area} is off the artboard")

        for (i in named.indices)
            for (j in i + 1 until named.size)
                if (named[i].second.shares(named[j].second))
                    add("${shape.name.lowercase()} ${named[i].first} and ${named[j].first} share cells")
    }

    private val directions: List<Pair<String, ArtDirection>> =
        referenceDirections.map { it.file to it.answer.direction } + styleDirections.map { it.style.name to it.direction }

    @Test
    fun `the style directions hold to their style and density, so each is a direction the studio would accept`() {
        for (entry in styleDirections) {
            assertEquals(emptyList(), styleProblems(entry.direction, entry.style), entry.style.name)
            assertEquals(emptyList(), densityProblems(entry.direction, entry.density), entry.style.name)
        }

        assertEquals(6, styleDirections.map { it.style }.toSet().size)
    }

    @Test
    fun `every reference direction and one direction per style expands into seven layouts that the plan rules accept, at every family`() {
        for ((name, direction) in directions)
            for (type in PlanType.entries) {
                val plan = expanded(direction, DirectionCampaign("Law Test", "An idea.", type)).plan

                assertEquals(writtenShapes(plan), AspectClass.entries, "${name} ${type}")
                assertEquals(emptyList(), problems(plan), "${name} ${type}")
            }
    }

    @Test
    fun `the plan carries the direction it was expanded from, and the studio's own words for the plan`() {
        for ((name, direction) in directions) {
            val plan = expanded(direction).plan

            assertEquals(direction, plan.direction, name)
            assertEquals("Law Test", plan.name)
            assertEquals(direction.type.set, plan.typeSet, name)
        }
    }

    private val band = RiderDirection(RiderKind.BAND, color = Role.ACCENT)

    private fun shapeOf(place: ButtonPlace): ButtonShape = if (place == ButtonPlace.SEAM) ButtonShape.CIRCLE else ButtonShape.PILL

    /** Every direction of the table: each share, seam, button place and side word, so that each cell of the table is expanded. */
    private fun tableDirections(): List<ArtDirection> {
        val seams = listOf(
            null,
            SeamDirection(SeamShape.STRAIGHT),
            SeamDirection(SeamShape.DIAGONAL, lean = 30),
            SeamDirection(SeamShape.ARC)
        )
        val places = listOf(ButtonPlace.COLUMN, ButtonPlace.OWN, ButtonPlace.SEAM)
        val stripSides = listOf(null, StripSide.START, StripSide.END, StripSide.MIDDLE)

        return PhotoShare.entries.flatMap { share ->
            seams.flatMap { seam ->
                places.flatMap { place ->
                    UprightSide.entries.flatMap { upright ->
                        SquareSide.entries.flatMap { square ->
                            LineEnd.entries.flatMap { end ->
                                stripSides.map { strip ->
                                    ArtDirection(
                                        photo = PhotoDirection(end = end, square = square, strip = strip, upright = upright, share = share),
                                        seam = seam,
                                        riders = if (seam == null) emptyList() else listOf(band),
                                        button = ButtonDirection(place = place, shape = shapeOf(place))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `every cell of the table, at every share, seam, button place and side, passes the plan rules and keeps the text minimum`() {
        val failures = mutableListOf<String>()
        var cells = 0

        for (direction in tableDirections()) {
            val plan = expanded(direction).plan
            cells++

            for (sentence in problems(plan))
                failures += "${direction.photo} ${direction.seam} ${direction.button.place}: ${sentence}"

            for (shape in roomy) {
                val least = checkNotNull(minimumTextArea[shape])
                val text = plan.of(shape).text.area

                if (text.w < least.cols || text.h < least.rows)
                    failures += "${shape} ${direction.photo.share} ${direction.button.place}: the text is ${text.w} by ${text.h}, under ${least}"
            }
        }

        assertTrue(cells > 1000, "the table was walked: ${cells} cells")
        assertEquals(emptyList(), failures.distinct().take(12), "of ${failures.size} refusals")
    }

    @Test
    fun `full and inset directions pass the plan rules in every class, with every tone and mask, and the scrim holds its words`() {
        val failures = mutableListOf<String>()
        val full = listOf(PictureTone.NONE, PictureTone.MONO, PictureTone.DEEP, PictureTone.TINTED).flatMap { tone ->
            listOf(Role.PRIMARY, Role.INK, Role.SURFACE, Role.ACCENT).flatMap { ground ->
                ButtonPlace.entries.map { place ->
                    ArtDirection(
                        arrangement = Arrangement.FULL,
                        photo = PhotoDirection(tone = tone),
                        ground = ground,
                        button = ButtonDirection(place = place)
                    )
                }
            }
        }
        val inset = PictureMask.entries.filter { it != PictureMask.NONE }.flatMap { mask ->
            ButtonPlace.entries.flatMap { place ->
                PhotoShare.entries.map { share ->
                    ArtDirection(
                        arrangement = Arrangement.INSET,
                        photo = PhotoDirection(mask = mask, share = share),
                        button = ButtonDirection(place = place, shape = ButtonShape.PILL)
                    )
                }
            }
        }

        for (direction in full + inset)
            for (sentence in problems(expanded(direction).plan))
                failures += "${direction.arrangement} ${direction.photo.tone} ${direction.photo.mask} ${direction.ground} ${direction.button.place}: ${sentence}"

        assertEquals(emptyList(), failures.distinct().take(12), "of ${failures.size} refusals")
    }

    @Test
    fun `the photograph takes its share of cells, one more beside a diagonal seam and never over the class maximum`() {
        fun cellsOf(shape: AspectClass, share: PhotoShare, seam: SeamDirection?, direction: ArtDirection = ArtDirection()): Int {
            val layout = expanded(direction.copy(photo = direction.photo.copy(share = share), seam = seam)).plan.of(shape)
            val area = checkNotNull(layout.picture).area

            return if (area.w == GRID) area.h else area.w
        }

        val diagonal = SeamDirection(SeamShape.DIAGONAL)
        val table = mapOf(
            AspectClass.SKYSCRAPER to listOf(4, 5, 6, 7),
            AspectClass.TALL to listOf(5, 6, 7, 7),
            AspectClass.PORTRAIT to listOf(5, 6, 7, 7),
            AspectClass.LANDSCAPE to listOf(5, 6, 7, 7),
            AspectClass.WIDE to listOf(3, 4, 4, 4),
            AspectClass.STRIP to listOf(2, 2, 2, 2)
        )

        for ((shape, cells) in table) {
            assertEquals(cells[0], cellsOf(shape, PhotoShare.COMPACT, null), "${shape} compact")
            assertEquals(cells[1], cellsOf(shape, PhotoShare.REGULAR, null), "${shape} regular")
            assertEquals(cells[2], cellsOf(shape, PhotoShare.GENEROUS, null), "${shape} generous")
            assertEquals(minOf(cells[0] + 1, cells[3]), cellsOf(shape, PhotoShare.COMPACT, diagonal), "${shape} compact diagonal")
            assertEquals(minOf(cells[1] + 1, cells[3]), cellsOf(shape, PhotoShare.REGULAR, diagonal), "${shape} regular diagonal")
            assertEquals(cells[3], cellsOf(shape, PhotoShare.GENEROUS, diagonal), "${shape} generous diagonal stays at the maximum")
        }

        val top = ArtDirection(photo = PhotoDirection(square = SquareSide.TOP))
        assertEquals(4, cellsOf(AspectClass.SQUARE, PhotoShare.COMPACT, null, top))
        assertEquals(5, cellsOf(AspectClass.SQUARE, PhotoShare.REGULAR, null, top))
        assertEquals(5, cellsOf(AspectClass.SQUARE, PhotoShare.GENEROUS, null, top))
        assertEquals(5, cellsOf(AspectClass.SQUARE, PhotoShare.COMPACT, diagonal, top))
        assertEquals(5, cellsOf(AspectClass.SQUARE, PhotoShare.GENEROUS, diagonal, top))
        assertEquals(5, cellsOf(AspectClass.SQUARE, PhotoShare.COMPACT, null))
        assertEquals(7, cellsOf(AspectClass.SQUARE, PhotoShare.GENEROUS, null))

        val middle = ArtDirection(photo = PhotoDirection(strip = StripSide.MIDDLE))
        assertEquals(2, cellsOf(AspectClass.STRIP, PhotoShare.GENEROUS, diagonal, middle))
    }

    @Test
    fun `the cells of each class are the expected table, written out for the regular share and a straight edge`() {
        val plan = expanded(ArtDirection(badge = BadgeDirection(BadgeStyle.PILL, FillRole.ACCENT))).plan
        val p = 6

        assertEquals(Area(0, 0, 12, 5), checkNotNull(plan.skyscraper().picture).area)
        assertEquals(Area(0, 5, 12, 6), plan.skyscraper().text.area)
        assertEquals(Area(0, 11, 12, 1), plan.skyscraper().legal.area)
        assertNull(plan.skyscraper().badge)

        for (shape in listOf(AspectClass.TALL, AspectClass.PORTRAIT)) {
            val layout = plan.of(shape)

            assertEquals(Area(0, 0, 12, p), checkNotNull(layout.picture).area, shape.name)
            assertEquals(Area(1, p, 10, 11 - p), layout.text.area, shape.name)
            assertEquals(Area(1, 11, 10, 1), layout.legal.area, shape.name)
            assertEquals(if (shape == AspectClass.TALL) Area(10, 0, 2, 2) else Area(9, 0, 3, 1), layout.badge?.area, shape.name)
        }

        for (shape in listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE)) {
            val layout = plan.of(shape)

            assertEquals(Area(12 - p, 0, p, 12), checkNotNull(layout.picture).area, shape.name)
            assertEquals(Area(0, 1, 12 - p, 9), layout.text.area, shape.name)
            assertEquals(Area(0, 11, 12 - p, 1), layout.legal.area, shape.name)
            assertNull(layout.button.area, shape.name)
            assertEquals(LogoCorner.TOP_LEFT, layout.logo.place, shape.name)
            assertEquals(Area(9, 0, 3, 2), layout.badge?.area, shape.name)
        }

        val wide = plan.of(AspectClass.WIDE)
        assertEquals(Area(8, 0, 4, 12), checkNotNull(wide.picture).area)
        assertEquals(Area(3, 0, 5, 10), wide.text.area)
        assertEquals(Area(3, 10, 5, 2), wide.legal.area)
        assertNull(wide.button.area, "the button of the wide banner rides under the words, in the text's own stack")

        val strip = plan.of(AspectClass.STRIP)
        assertEquals(Area(10, 0, 2, 12), checkNotNull(strip.picture).area)
        assertEquals(Area(2, 0, 4, 11), strip.text.area)
        assertEquals(Area(2, 11, 4, 1), strip.legal.area)
        assertEquals(Area(6, 1, 4, 10), strip.button.area, "the strip's button takes four columns")

        // A strip's window lies at an end of the frame, so a middle is laid at the end, and the words and the button are neighbors
        val middle = expanded(ArtDirection(photo = PhotoDirection(strip = StripSide.MIDDLE))).plan.of(AspectClass.STRIP)
        assertEquals(Area(10, 0, 2, 12), checkNotNull(middle.picture).area)
        assertEquals(Area(2, 0, 4, 11), middle.text.area)
        assertEquals(Area(2, 11, 4, 1), middle.legal.area)
        assertEquals(Area(6, 1, 4, 10), middle.button.area)

        val atStart = PhotoDirection(strip = StripSide.MIDDLE, end = LineEnd.START)
        assertEquals(Area(0, 0, 2, 12), checkNotNull(expanded(ArtDirection(photo = atStart)).plan.of(AspectClass.STRIP).picture).area)

        val top = expanded(ArtDirection(photo = PhotoDirection(square = SquareSide.TOP))).plan.of(AspectClass.SQUARE)
        assertEquals(Area(0, 0, 12, 5), checkNotNull(top.picture).area)
        assertEquals(Area(1, 5, 10, 6), top.text.area)
        assertEquals(Area(1, 11, 10, 1), top.legal.area)
    }

    private fun LayoutPlan.skyscraper(): ShapeLayout = of(AspectClass.SKYSCRAPER)

    private fun notCorner(rider: Rider): Boolean = rider.side != RiderSide.CORNER

    private fun sidesOf(direction: ArtDirection): ArtDirection = direction.copy(
        photo = direction.photo.copy(upright = UprightSide.TOP, square = SquareSide.END, end = LineEnd.END, strip = StripSide.END)
    )

    /**
     * The words, the button's own area and the legal line of [bottom] are those of [top] mirrored in rows, with one law added: where
     * the legal line is the head of the frame and the words stand above the photograph, the words and an own button above it move up
     * by the legal line's height and the legal line takes the rows at their foot, so that it is the last line of the words, under the
     * words and the button, with its columns and height kept. Everything else is the mirror, to the row.
     */
    private fun assertWordsMirrored(top: ShapeLayout, bottom: ShapeLayout, where: String) {
        val legal = top.legal.area.mirroredRows()
        val text = top.text.area.mirroredRows()
        val button = top.button.area?.mirroredRows()
        val window = bottom.picture?.area
        fun above(area: Area): Boolean = window != null && legal.y == 0 && area.y >= legal.h && area.y + area.h <= window.y
        fun raised(area: Area): Area = if (above(area)) area.copy(y = area.y - legal.h) else area

        val lifted = listOfNotNull(text, button).filter(::above)
        val foot = lifted.maxOfOrNull { it.y + it.h }

        assertEquals(raised(text), bottom.text.area, "$where words, raised by the legal line's height when above the photograph")
        assertEquals(button?.let(::raised), bottom.button.area, "$where own button, raised likewise")
        assertEquals(foot?.let { legal.copy(y = it - legal.h) } ?: legal, bottom.legal.area, "$where legal line ends where the words' rows ended")

        val words = listOfNotNull(bottom.text.area.takeIf { above(text) }, bottom.button.area.takeIf { button != null && above(button) })

        assertTrue(words.all { bottom.legal.area.y >= it.y + it.h }, "$where the legal line is under the words and the button")
        assertTrue(foot == null || bottom.legal.area.y + bottom.legal.area.h <= checkNotNull(window).y, "$where the legal line lies above the photograph")
    }

    @Test
    fun `with the photograph at the bottom the legal line is the last line of the words, under the button, in an inset, a split and the references`() {
        val bottom = PhotoDirection(upright = UprightSide.BOTTOM)
        val written = listOf(
            "inset arch" to ArtDirection(arrangement = Arrangement.INSET, photo = bottom.copy(mask = PictureMask.ARCH)),
            "inset framed" to ArtDirection(arrangement = Arrangement.INSET, photo = bottom.copy(mask = PictureMask.FRAMED)),
            "split" to ArtDirection(photo = bottom)
        ) + directions.map { (name, direction) -> name to direction.copy(photo = direction.photo.copy(upright = UprightSide.BOTTOM)) }
        var checked = 0

        for ((name, direction) in written) {
            val top = expanded(direction.copy(photo = direction.photo.copy(upright = UprightSide.TOP))).plan

            for (shape in listOf(AspectClass.PORTRAIT, AspectClass.TALL, AspectClass.SKYSCRAPER)) {
                val layout = expanded(direction).plan.of(shape)
                val window = layout.picture?.area ?: continue

                if (window.y == 0)
                    continue

                // the words and a button of its own that stand above the photograph: the legal line begins where the last of them ends
                val words = listOfNotNull(layout.text.area, layout.button.area).filter { it.y + it.h <= window.y }
                val legal = layout.legal.area

                checked++
                assertTrue(words.isNotEmpty(), "$name ${shape.name}: the words stand above the photograph")
                assertEquals(words.maxOf { it.y + it.h }, legal.y, "$name ${shape.name}: the legal line is under the words and the button")
                assertTrue(legal.y + legal.h <= window.y, "$name ${shape.name}: the legal line lies above the photograph")
                assertEquals(top.of(shape).legal.area.copy(y = legal.y), legal, "$name ${shape.name}: the legal line keeps its columns and height")
                assertTrue(layout.text.area.y < legal.y, "$name ${shape.name}: the words are not under the legal line")
            }
        }

        assertTrue(checked >= 3 * 3, "positive control: the inset, the split and the references are measured ($checked)")
    }

    @Test
    fun `a photograph at the bottom is the top layout mirrored in rows with the legal line at the foot of the words, and one at the start is the end layout mirrored in columns`() {
        for ((name, source) in directions) {
            val base = sidesOf(source.copy(system = null))
            val top = expanded(base).plan
            val bottom = expanded(base.copy(photo = base.photo.copy(upright = UprightSide.BOTTOM))).plan

            for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT)) {
                val a = top.of(shape)
                val b = bottom.of(shape)

                assertEquals(a.picture?.area?.mirroredRows(), b.picture?.area, "${name} ${shape} picture")
                assertWordsMirrored(a, b, "${name} ${shape}")
                assertEquals(a.badge?.area?.mirroredRows(), b.badge?.area, "${name} ${shape} badge")
                assertEquals(a.text.align, b.text.align, "${name} ${shape} align")
                assertEquals(a.seam, b.seam, "${name} ${shape} seam")
                // a corner mark lies at the corner that keeps clear of the words as laid out, which a mirror need not keep
                assertEquals(a.riders.filter(::notCorner), b.riders.filter(::notCorner), "${name} ${shape} riders")
                assertEquals(a.panels.map { it.area.mirroredRows() }, b.panels.map { it.area }, "${name} ${shape} panels")
                assertEquals(LogoCorner.TOP_LEFT, a.logo.place)
                assertEquals(LogoCorner.BOTTOM_LEFT, b.logo.place)
            }

            val atStart = base.photo.copy(square = SquareSide.START, end = LineEnd.START, strip = StripSide.START)
            val start = expanded(base.copy(photo = atStart)).plan

            // a full photograph's strip has three zones that do not turn: the photograph is under all of them
            val strips = listOf(AspectClass.STRIP).filter { base.arrangement != Arrangement.FULL }
            val turned = listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE, AspectClass.WIDE) + strips

            for (shape in turned) {
                val a = top.of(shape)
                val b = start.of(shape)

                assertEquals(a.picture?.area?.mirroredColumns(), b.picture?.area, "${name} ${shape} picture")

                // A strip's words, legal line and button are not turned, so that the button follows the words in reading order
                if (shape == AspectClass.STRIP) {
                    assertEquals(a.text.area, b.text.area, "${name} ${shape} text")
                    assertEquals(a.legal.area, b.legal.area, "${name} ${shape} legal")
                    assertEquals(a.button.area, b.button.area, "${name} ${shape} button")
                    assertTrue(b.picture!!.area.x + b.picture!!.area.w <= b.text.area.x, "${name} ${shape} the picture comes first")
                    assertTrue(b.text.area.x + b.text.area.w <= b.button.area!!.x, "${name} ${shape} the button follows the words")
                } else {
                    assertEquals(a.text.area.mirroredColumns(), b.text.area, "${name} ${shape} text")
                    assertEquals(a.legal.area.mirroredColumns(), b.legal.area, "${name} ${shape} legal")
                    assertEquals(a.button.area?.mirroredColumns(), b.button.area, "${name} ${shape} button")
                }

                assertEquals(a.badge?.area?.mirroredColumns(), b.badge?.area, "${name} ${shape} badge")
                assertEquals(a.text.align, b.text.align, "${name} ${shape} align")
                assertEquals(a.seam, b.seam, "${name} ${shape} seam")
                assertEquals(a.riders.filter(::notCorner), b.riders.filter(::notCorner), "${name} ${shape} riders")
                assertEquals(LogoCorner.TOP_LEFT, a.logo.place)
                assertEquals(LogoCorner.TOP_RIGHT, b.logo.place)
            }
        }
    }

    @Test
    fun `a full arrangement with a swath keeps it as a corner mark in every class, in the color it asks for`() {
        val full = expanded(
            ArtDirection(
                arrangement = Arrangement.FULL,
                photo = PhotoDirection(tone = PictureTone.NONE),
                ground = Role.INK,
                riders = listOf(RiderDirection(RiderKind.SWATH, color = Role.ACCENT))
            )
        )

        for (shape in AspectClass.entries) {
            assertNull(full.plan.of(shape).seam, shape.name)
            val swath = full.plan.of(shape).riders.single()

            assertEquals(listOf(RiderKind.SWATH, RiderSide.CORNER, Role.ACCENT), listOf(swath.kind, swath.side, swath.color), shape.name)
        }

        // a note says where a swath is drawn at another corner or size than the one written (the tall's top right is the written one)
        assertTrue(full.notes.any { it.shape == AspectClass.SQUARE && "draws the swath at the" in it.sentence })
        assertEquals(emptyList(), problems(full.plan))
        assertTrue(full.notes.none { "only a split has an edge" in it.sentence }, "a swath is not left out of a full photograph")
    }

    @Test
    fun `a swath carries a wash in the roomy classes, one band in the wide and none in the strip and the skyscraper`() {
        val flash = referenceDirections.first { it.file == "ref-3-flash" }.answer.direction
        val plan = expanded(flash).plan

        for (shape in AspectClass.entries) {
            val swathed = plan.of(shape).riders.any { it.kind == RiderKind.SWATH }
            val bands = if (swathed) washBandCount(shape) else 0

            val expected = when (shape) {
                AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE -> 2
                AspectClass.WIDE -> 1
                AspectClass.SKYSCRAPER, AspectClass.STRIP -> 0
            }

            assertEquals(expected, washBandCount(shape), shape.name)

            if (shape != AspectClass.STRIP)
                assertTrue(swathed, "Flash Paint keeps its swath in the ${shape.name}, which the wash belongs to")

            assertEquals(if (swathed) expected else 0, bands, shape.name)
        }
    }

    @Test
    fun `the type law, row by row`() {
        fun alignOf(word: AlignWord, shape: AspectClass, photo: PhotoDirection = PhotoDirection()): TextAlign =
            expanded(ArtDirection(photo = photo, type = TypeDirection(align = word))).plan.of(shape).text.align

        val upright = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT)
        val squareTop = PhotoDirection(square = SquareSide.TOP)
        val squareStart = PhotoDirection(square = SquareSide.START)
        val stripStart = PhotoDirection(strip = StripSide.START)
        val stripMiddle = PhotoDirection(strip = StripSide.MIDDLE)

        // start is left everywhere
        for (shape in AspectClass.entries)
            assertEquals(TextAlign.LEFT, alignOf(AlignWord.START, shape), "start ${shape}")

        assertEquals(TextAlign.LEFT, alignOf(AlignWord.START, AspectClass.SQUARE, squareTop))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.START, AspectClass.STRIP, stripMiddle))

        // end: right beside a photograph in a square, a landscape and a wide banner; left in a strip; centered under or over a photograph
        for (shape in upright)
            assertEquals(TextAlign.CENTER, alignOf(AlignWord.END, shape), "end ${shape}")

        assertEquals(TextAlign.CENTER, alignOf(AlignWord.END, AspectClass.SQUARE, squareTop))
        assertEquals(TextAlign.RIGHT, alignOf(AlignWord.END, AspectClass.SQUARE))
        assertEquals(TextAlign.RIGHT, alignOf(AlignWord.END, AspectClass.SQUARE, squareStart))
        assertEquals(TextAlign.RIGHT, alignOf(AlignWord.END, AspectClass.LANDSCAPE))
        assertEquals(TextAlign.RIGHT, alignOf(AlignWord.END, AspectClass.WIDE))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.END, AspectClass.STRIP))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.END, AspectClass.STRIP, stripStart))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.END, AspectClass.STRIP, stripMiddle))

        // center: centered in the upright classes and a square with the photograph on top; left elsewhere (a strip has no middle window any more)
        for (shape in upright)
            assertEquals(TextAlign.CENTER, alignOf(AlignWord.CENTER, shape), "center ${shape}")

        assertEquals(TextAlign.CENTER, alignOf(AlignWord.CENTER, AspectClass.SQUARE, squareTop))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.SQUARE))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.LANDSCAPE))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.WIDE))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.STRIP))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.STRIP, stripStart))
        assertEquals(TextAlign.LEFT, alignOf(AlignWord.CENTER, AspectClass.STRIP, stripMiddle))

        // the words are centered in the rows their lines leave over, under or over a photograph of a split and beside it; an
        // upright full photograph anchors them to the bottom instead (LawBandTest)
        val plan = expanded(ArtDirection()).plan

        for (shape in upright + listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE, AspectClass.WIDE, AspectClass.STRIP))
            assertEquals(TextValign.MIDDLE, plan.of(shape).text.valign, shape.name)
    }

    @Test
    fun `the type set, the headline size and the eyebrow case are the direction's in every class, and the accent is the plan's own`() {
        val plan = expanded(ArtDirection(type = TypeDirection(accent = AccentTarget.MIDDLE_LINE))).plan

        assertEquals(HeadlineAccent.MIDDLE_LINE, plan.headlineAccent)
        val word = expanded(ArtDirection(type = TypeDirection(accent = AccentTarget.FIRST_WORD)))

        assertEquals(HeadlineAccent.FIRST_WORD, word.plan.headlineAccent)
        val last = expanded(ArtDirection(type = TypeDirection(accent = AccentTarget.LAST_WORD)))

        assertEquals(HeadlineAccent.LAST_WORD, last.plan.headlineAccent)
        assertTrue(word.notes.none { "accent" in it.sentence })

        val faced = expanded(ArtDirection(type = TypeDirection(accent = AccentTarget.FIRST_LINE, accentFace = AccentFace.SCRIPT)))

        assertEquals(HeadlineAccent.LAST_WORD, faced.plan.headlineAccent, "a second face belongs to one word")
        assertTrue(faced.notes.any { "belongs to one word" in it.sentence })
        assertTrue(expanded(ArtDirection(type = TypeDirection(accent = AccentTarget.NONE))).notes.none { "accent" in it.sentence })
    }

    @Test
    fun `the riders of the roomy classes are the direction's, the outline across the seam in a color that shows, and the dots and paint are on the photograph in the ground's role or at a corner`() {
        val paint = setOf(RiderKind.SWATH, RiderKind.DOTS)

        for (reference in referenceDirections) {
            val direction = reference.answer.direction
            val named = direction.riders.filter { it.kind !in paint }
            val expansion = expanded(direction)
            val written = named.map {
                it.kind to when (it.kind) {
                    RiderKind.ECHO -> direction.ground
                    RiderKind.OUTLINE -> outlineColor(it.color, direction.ground, direction.photo.tone)
                    else -> it.color
                }
            }

            for (shape in roomy) {
                val riders = expansion.plan.of(shape).riders

                assertEquals(written, riders.filter { it.kind !in paint }.map { it.kind to it.color }, reference.file)
                val paintRiders = riders.filter { it.kind in paint }

                // a corner mark is in its own role, or the accent where that is the color it lies on
                val placed = paintRiders.all { it.side == RiderSide.CORNER || (it.side == RiderSide.PHOTO && it.color == direction.ground) }

                assertTrue(placed, "${reference.file} ${shape}")
            }

            for (shape in roomy)
                assertTrue(
                    expansion.plan.of(shape).riders.filter { it.kind == RiderKind.OUTLINE }.all { it.side == RiderSide.ACROSS && it.length >= OUTLINE_LEAST_LENGTH },
                    "${reference.file} ${shape}: an outline lies across the seam and is at least $OUTLINE_LEAST_LENGTH percent long"
                )

            assertTrue(expansion.notes.none { "the laws do not write one" in it.sentence }, reference.file)
        }
    }

    @Test
    fun `an echo is written on the photograph's side in the color of the ground at 60 to 85 percent, in every class`() {
        for ((written, expected) in listOf(null to 60, 10 to 60, 40 to 60, 70 to 70, 90 to 85)) {
            val echo = RiderDirection(RiderKind.ECHO, RiderSide.GROUND, Role.SECONDARY, opacity = written)
            val plan = expanded(ArtDirection(seam = SeamDirection(SeamShape.ARC), riders = listOf(echo), ground = Role.INK)).plan

            for (shape in AspectClass.entries) {
                val rider = plan.of(shape).riders.single()

                assertEquals(RiderSide.PHOTO, rider.side, "${shape} ${written}")
                assertEquals(Role.INK, rider.color, "${shape} ${written}")
                assertEquals(expected, rider.opacity, "${shape} ${written}")
            }

            assertEquals(emptyList(), problems(plan), "${written}")
        }
    }

    @Test
    fun `dots and paint in the surface color are written in the accent, bold, with a note, and dots on the photograph stay clear of the words`() {
        val dots = RiderDirection(RiderKind.DOTS, RiderSide.PHOTO, Role.SURFACE, at = 50)
        val expansion = expanded(ArtDirection(riders = listOf(dots)))
        val kept = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.SQUARE, AspectClass.LANDSCAPE, AspectClass.WIDE)

        for (shape in kept) {
            val rider = expansion.plan.of(shape).riders.single()

            assertEquals(Role.ACCENT, rider.color, shape.name)
            assertEquals(RiderWeight.WIDE, rider.weight, shape.name)
            assertTrue(expansion.notes.any { it.shape == shape && "in the accent, bold" in it.sentence }, shape.name)
        }

        // the portrait has no place on the photograph's seam, so the dots lie at a corner of the frame instead
        val portrait = expansion.plan.of(AspectClass.PORTRAIT).riders.single()

        assertEquals(listOf(RiderKind.DOTS, RiderSide.CORNER, Role.ACCENT), listOf(portrait.kind, portrait.side, portrait.color))
        assertTrue(expansion.notes.any { it.shape == AspectClass.PORTRAIT && "draws the dots at the" in it.sentence })
        assertEquals(emptyList(), expansion.plan.of(AspectClass.STRIP).riders, "no corner of the strip keeps the dots clear")
        assertTrue(expansion.notes.any { it.shape == AspectClass.STRIP && "leaves out the dots" in it.sentence })

        val written = ArtDirection(riders = listOf(RiderDirection(RiderKind.DOTS, RiderSide.GROUND, Role.PRIMARY, at = 15)))
        val ground = expanded(written)

        // the order is the written side, a corner, the photograph's side: the ground's side has no place, so the dots are at a corner
        for (shape in AspectClass.entries) {
            val riders = ground.plan.of(shape).riders

            if (shape == AspectClass.STRIP) {
                assertEquals(emptyList(), riders, "no corner of the strip keeps the dots off the words: ${shape}")
                assertTrue(ground.notes.any { it.shape == shape && "leaves out the dots" in it.sentence }, shape.name)
            } else {
                assertEquals(listOf(Triple(RiderKind.DOTS, RiderSide.CORNER, written.riders.single().color)), riders.map(::kindSideColor), shape.name)
                assertTrue(ground.notes.any { it.shape == shape && "draws the dots at the" in it.sentence }, shape.name)
            }
        }

        // a swath written across the seam has no clear place there, and a corner comes before the photograph's side
        val swath = expanded(ArtDirection(riders = listOf(RiderDirection(RiderKind.SWATH, null, Role.PRIMARY))))

        for (shape in AspectClass.entries) {
            assertEquals(listOf(Triple(RiderKind.SWATH, RiderSide.CORNER, Role.PRIMARY)), swath.plan.of(shape).riders.map(::kindSideColor), shape.name)
            assertTrue(swath.notes.any { it.shape == shape && "draws the swath at the" in it.sentence }, shape.name)
        }
    }

    @Test
    fun `a ghost is a second tone of its band, 60 percent opaque and 65 percent of the seam long, set toward one end`() {
        val red = referenceDirections.first { it.file == "ref-5-red" }.answer.direction
        val plan = expanded(red).plan

        for (shape in listOf(AspectClass.SQUARE, AspectClass.LANDSCAPE, AspectClass.WIDE)) {
            val ghost = plan.of(shape).riders.single { it.kind == RiderKind.GHOST }
            val band = plan.of(shape).riders.single { it.kind == RiderKind.BAND }

            assertEquals(60, ghost.opacity, shape.name)
            assertEquals(65, ghost.length, shape.name)
            assertTrue(ghost.at > 50 && ghost.at - ghost.length / 2.0 >= 0 && ghost.at + ghost.length / 2.0 <= 100, "${shape.name} at ${ghost.at}")
            assertEquals(100, band.opacity, shape.name)
        }
    }

    @Test
    fun `a wide banner carries at most two riders and a strip one, the first the class admits, and never a disc, and a note names what was left out`() {
        val red = referenceDirections.first { it.file == "ref-5-red" }.answer.direction
        val expansion = expanded(red)

        for (shape in banners) {
            val layout = expansion.plan.of(shape)

            assertTrue(layout.riders.size <= if (shape == AspectClass.WIDE) 2 else 1, shape.name)
            assertEquals(false, layout.button.straddle, shape.name)
            assertEquals(shape == AspectClass.STRIP, layout.button.area != null, shape.name)
        }

        assertEquals(listOf(RiderKind.BAND, RiderKind.GHOST), expansion.plan.of(AspectClass.WIDE).riders.map { it.kind })
        val leftOut = expansion.notes.filter { it.shape == AspectClass.WIDE && "leaves out the" in it.sentence && "rider" in it.sentence }

        assertEquals(1, leftOut.size, "the wide carries the band and the ghost, and a note names the one it left out: ${leftOut.map { it.sentence }}")
        assertTrue("outline" in leftOut.single().sentence && "carries two riders" in leftOut.single().sentence, leftOut.single().sentence)
        assertEquals(listOf(RiderKind.BAND), expansion.plan.of(AspectClass.STRIP).riders.map { it.kind }, "the band spans the whole seam of the strip")
        assertTrue(expansion.notes.any { it.shape == AspectClass.STRIP && "ghost" in it.sentence && "pixels" in it.sentence }, "the strip's ghost spans too little")

        val long = expanded(ArtDirection(seam = SeamDirection(SeamShape.STRAIGHT), riders = listOf(band))).plan
        assertEquals(listOf(RiderKind.BAND), long.of(AspectClass.STRIP).riders.map { it.kind })
    }

    @Test
    fun `a disc is asked only in the classes whose smallest size has a shorter side of 480 pixels, and the button stays in the column elsewhere with a note`() {
        val curve = referenceDirections.first { it.file == "ref-4-curve" }.answer.direction
        val expansion = expanded(curve)

        val landscape = expansion.plan.of(AspectClass.LANDSCAPE)

        assertTrue(landscape.button.straddle)
        assertEquals(ButtonShape.CIRCLE, landscape.button.shape)
        assertEquals(Area(4, 5, 3, 2), landscape.button.area, "a disc of 3 by 2 cells on the window's edge: the photograph has the first six cells, so the disc takes cells 4 to 6")
        assertNotNull(landscape.seam)

        val portrait = expansion.plan.of(AspectClass.PORTRAIT)

        assertTrue(portrait.button.straddle, "two rows of the portrait are 225 pixels, within DISC_MAX_SIZE of its 1080")
        assertEquals(Area(4, 5, 3, 2), portrait.button.area)

        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.SQUARE)) {
            val button = expansion.plan.of(shape).button

            assertEquals(false, button.straddle, shape.name)
            assertNull(button.area, shape.name)
            assertEquals(ButtonShape.PILL, button.shape, shape.name)
            assertTrue(expansion.notes.any { it.shape == shape && "keeps the button in the column" in it.sentence }, shape.name)
        }

        for (shape in banners)
            assertTrue(expansion.notes.any { it.shape == shape && "area of its own" in it.sentence }, shape.name)
    }

    @Test
    fun `a direction names a seam only for a split, and a straight one is written where a rider that is drawn or a disc needs it`() {
        assertNull(expanded(ArtDirection()).plan.of(AspectClass.TALL).seam)
        val echo = expanded(ArtDirection(riders = listOf(RiderDirection(RiderKind.ECHO, color = Role.SECONDARY)))).plan
        val band = expanded(ArtDirection(riders = listOf(RiderDirection(RiderKind.BAND, color = Role.SECONDARY)))).plan

        assertNull(echo.of(AspectClass.TALL).seam, "an echo alone is left out on a straight seam, so it needs none")
        assertEquals(SeamShape.STRAIGHT, band.of(AspectClass.TALL).seam?.shape)
        assertEquals(30, expanded(ArtDirection(seam = SeamDirection(SeamShape.DIAGONAL, lean = 30))).plan.of(AspectClass.TALL).seam?.lean)
        val full = expanded(ArtDirection(arrangement = Arrangement.FULL, seam = SeamDirection(SeamShape.DIAGONAL))).plan

        assertNull(full.of(AspectClass.TALL).seam)
    }

    @Test
    fun `the red-geometric system supplies its defaults and sets the sides of the square and the strip`() {
        val plan = expanded(ArtDirection(system = "red-geometric")).plan

        assertEquals(SeamShape.DIAGONAL, plan.of(AspectClass.TALL).seam?.shape)
        assertEquals(30, plan.of(AspectClass.TALL).seam?.lean)
        assertEquals(listOf(RiderKind.BAND, RiderKind.GHOST), plan.of(AspectClass.TALL).riders.map { it.kind })
        assertEquals(PictureTone.DEEP, plan.of(AspectClass.TALL).picture?.tone)
        assertEquals(TypeSet.POSTER, plan.typeSet)
        assertEquals(HeadlineAccent.FIRST_WORD, plan.headlineAccent)
        assertEquals(AccentTarget.FIRST_WORD, plan.direction?.type?.accent, "the plan carries the direction with the system's words filled in")
        assertEquals(Role.SURFACE, plan.of(AspectClass.TALL).background)
        assertEquals(0, plan.of(AspectClass.SQUARE).picture?.area?.x, "the square: the photograph at the start")
        assertEquals(GRID, plan.of(AspectClass.LANDSCAPE).picture?.area?.let { it.x + it.w }, "the landscape: the photograph at the end")
        assertEquals(GRID, plan.of(AspectClass.STRIP).picture?.area?.let { it.x + it.w }, "the strip: the photograph at the end, as in the landscape")
        assertEquals(GRID, plan.of(AspectClass.WIDE).picture?.area?.let { it.x + it.w })
        assertEquals(emptyList(), problems(plan))
    }

    @Test
    fun `the calm-round system supplies an arc, an echo, a disc, centered caps and the middle line, and sets the landscape, the wide banner and the strip`() {
        val plan = expanded(ArtDirection(system = "calm-round")).plan

        assertEquals(SeamShape.ARC, plan.of(AspectClass.PORTRAIT).seam?.shape)
        assertEquals(listOf(RiderKind.ECHO), plan.of(AspectClass.PORTRAIT).riders.map { it.kind })
        assertTrue(plan.of(AspectClass.LANDSCAPE).button.straddle)
        assertEquals(TypeSet.CAPS, plan.typeSet)
        assertEquals(HeadlineAccent.MIDDLE_LINE, plan.headlineAccent)
        assertEquals(TextAlign.CENTER, plan.of(AspectClass.PORTRAIT).text.align)
        assertEquals(0, plan.of(AspectClass.LANDSCAPE).picture?.area?.x, "the landscape: the photograph at the start")
        assertEquals(GRID, plan.of(AspectClass.WIDE).picture?.area?.let { it.x + it.w }, "the wide banner: the photograph at the end")
        assertEquals(Area(0, 0, 2, 12), plan.of(AspectClass.STRIP).picture?.area, "the strip: the photograph at an end, as in the landscape")
        assertEquals(emptyList(), problems(plan))
    }

    @Test
    fun `the flash-script system supplies a straight edge, a swath and dots, poster type, a pill badge, and sets the landscape, the wide banner and the square at the end`() {
        val atStart = PhotoDirection(square = SquareSide.START, end = LineEnd.START)
        val expansion = expanded(ArtDirection(system = "flash-script", photo = atStart))
        val plan = expansion.plan

        assertEquals(SeamShape.STRAIGHT, plan.of(AspectClass.TALL).seam?.shape)
        // the swath and the dots would lie under the words along the seam, so they lie at the corners of the frame
        assertEquals(listOf(RiderKind.SWATH, RiderKind.DOTS), plan.of(AspectClass.TALL).riders.map { it.kind })
        assertEquals(listOf(RiderSide.CORNER, RiderSide.CORNER), plan.of(AspectClass.TALL).riders.map { it.side })
        assertTrue(expansion.notes.any { it.shape == AspectClass.TALL && "draws the swath at" in it.sentence })
        assertTrue(expansion.notes.any { it.shape == AspectClass.TALL && "draws the dots at" in it.sentence })
        assertEquals(TypeSet.POSTER, plan.typeSet)
        assertEquals(BadgeStyle.PILL, plan.of(AspectClass.LANDSCAPE).badge?.shape)
        assertEquals(GRID, plan.of(AspectClass.SQUARE).picture?.area?.let { it.x + it.w }, "the system sets the square at the end")
        assertEquals(GRID, plan.of(AspectClass.LANDSCAPE).picture?.area?.let { it.x + it.w })
        assertEquals(GRID, plan.of(AspectClass.WIDE).picture?.area?.let { it.x + it.w })
        assertTrue(expansion.notes.any { it.shape == AspectClass.SQUARE && "flash-script" in it.sentence && "at the end" in it.sentence })
        assertEquals(emptyList(), problems(plan))
    }

    /** The photograph of a full layout: the whole artboard, but in the banners a window at the end, so that the product never stands on the words. */
    private fun windowOf(shape: AspectClass): Area = when (shape) {
        AspectClass.WIDE -> Area(8, 0, 4, 12)
        AspectClass.STRIP -> Area(10, 0, 2, 12)
        else -> Area(0, 0, GRID, GRID)
    }

    @Test
    fun `the tinted-field system supplies a full photograph in a tint, the primary ground, kicker type and a button of its own, with three zones in the strip`() {
        val plan = expanded(ArtDirection(system = "tinted-field")).plan

        for (shape in AspectClass.entries) {
            val layout = plan.of(shape)

            assertEquals(windowOf(shape), layout.picture?.area, shape.name)
            assertEquals(PictureTone.TINTED, layout.picture?.tone, shape.name)
            assertEquals(Role.PRIMARY, layout.background, shape.name)
            assertEquals(emptyList(), layout.panels, shape.name)
            assertEquals(shape != AspectClass.WIDE, layout.button.area != null, "${shape.name}: only the wide banner sets the button in its stack")
        }

        assertEquals(TypeSet.KICKER, plan.typeSet)

        val strip = plan.of(AspectClass.STRIP)
        assertEquals(Area(2, 0, 4, 11), strip.text.area)
        assertEquals(TextAlign.CENTER, strip.text.align)
        assertEquals(Area(6, 1, 4, 10), strip.button.area)
        assertEquals(LogoCorner.TOP_LEFT, strip.logo.place)
        assertEquals(emptyList(), problems(plan))
    }

    @Test
    fun `a system overrides the direction's own side word in the classes it names, with a note, and an unknown system changes nothing`() {
        val own = ArtDirection(system = "calm-round", photo = PhotoDirection(end = LineEnd.END))
        val expansion = expanded(own)

        assertEquals(0, expansion.plan.of(AspectClass.LANDSCAPE).picture?.area?.x)
        val said = expansion.notes.filter { it.shape == AspectClass.LANDSCAPE }

        assertTrue(said.any { "at the start" in it.sentence && "at the end" in it.sentence })

        val unknown = expanded(ArtDirection(system = "no-such-system"))
        assertTrue(unknown.notes.any { it.shape == null && "no-such-system" in it.sentence })
        assertEquals(expanded(ArtDirection()).plan.copy(direction = unknown.plan.direction), unknown.plan)
    }

    @Test
    fun `a button that has the color of its ground takes the other one, and a circle in the column is a pill`() {
        val plan = expanded(ArtDirection(ground = Role.PRIMARY, button = ButtonDirection(color = FillRole.PRIMARY))).plan

        assertEquals(FillRole.ACCENT, plan.of(AspectClass.TALL).button.color)
        assertEquals(emptyList(), problems(plan))

        val circle = expanded(ArtDirection(button = ButtonDirection(shape = ButtonShape.CIRCLE))).plan
        assertEquals(ButtonShape.PILL, circle.of(AspectClass.TALL).button.shape)
        assertEquals(emptyList(), problems(circle))
    }

    @Test
    fun `the same direction gives an equal plan, equal notes and an equal digest, and a direction written twice the same`() {
        for ((name, direction) in directions) {
            val first = expanded(direction)
            val second = expanded(direction.copy())

            assertEquals(first, second, name)
            assertEquals(encodePlan(first.plan), encodePlan(second.plan), name)
            assertEquals(planDigest(first.plan), planDigest(second.plan), name)
        }

        val digests = directions.map { planDigest(expanded(it.second).plan) }
        assertEquals(digests.size, digests.toSet().size, "different directions give different plans")
    }

    @Test
    fun `the cells of an inset's window keep a seam and riders out, and a full photograph's scrim holds the words`() {
        val inset = expanded(
            ArtDirection(
                arrangement = Arrangement.INSET,
                photo = PhotoDirection(mask = PictureMask.ARCH),
                riders = listOf(RiderDirection(RiderKind.DOTS, color = Role.ACCENT), RiderDirection(RiderKind.BAND, color = Role.ACCENT))
            )
        )

        for (shape in AspectClass.entries) {
            assertNull(inset.plan.of(shape).seam, shape.name)
            // the band needs the edge a split has; the dots need none and stay as a corner mark where one is clear
            assertTrue(inset.plan.of(shape).riders.all { it.kind == RiderKind.DOTS && it.side == RiderSide.CORNER }, shape.name)
            assertEquals(PictureMask.ARCH, inset.plan.of(shape).picture?.mask, shape.name)
        }

        assertTrue(inset.notes.any { "only a split has an edge" in it.sentence })
        // the split's window has 6 cells, shrunk by one on the side that faces the ground
        assertEquals(Area(0, 0, 12, 5), inset.plan.of(AspectClass.TALL).picture?.area)

        val plain = PhotoDirection(tone = PictureTone.NONE)
        val dark = expanded(ArtDirection(arrangement = Arrangement.FULL, photo = plain, ground = Role.INK)).plan

        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)) {
            val scrim = dark.of(shape).panels.single()

            assertEquals(Role.INK, scrim.color, shape.name)
            assertEquals(100, scrim.opacity, shape.name)
            assertTrue(scrim.overPicture, shape.name)
            assertTrue(scrim.shape in listOf(PanelShape.FADE_FROM_BOTTOM, PanelShape.FADE_FROM_LEFT), shape.name)
        }

        assertEquals(emptyList(), problems(dark))
    }

    @Test
    fun `the window of a full photograph's banner keeps the direction's tone, and a window that is not a banner's is tinted where a scrim would cover too much`() {
        val mono = PhotoDirection(tone = PictureTone.MONO)
        val expansion = expanded(ArtDirection(arrangement = Arrangement.FULL, photo = mono, ground = Role.INK))

        // This said TINTED, with a note, for the strip: the words stand on the ground beside the window, which is not dimmed
        assertEquals(PictureTone.MONO, expansion.plan.of(AspectClass.STRIP).picture?.tone)
        assertEquals(PictureTone.MONO, expansion.plan.of(AspectClass.WIDE).picture?.tone)
        assertTrue(expansion.notes.none { it.shape == AspectClass.STRIP && "tints the photograph" in it.sentence })
        assertEquals(emptyList(), problems(expansion.plan))
    }

    private fun packShotOf(direction: ArtDirection): Expansion = expanded(direction, lawCampaign.copy(pictureKind = PictureKind.PACK_SHOT))

    private val toned = PictureTone.entries.map { tone -> ArtDirection(photo = PhotoDirection(tone = tone)) } +
        PictureTone.entries.map { tone -> ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(tone = tone, mask = PictureMask.ARCH)) } +
        PictureTone.entries.map { tone -> ArtDirection(arrangement = Arrangement.FULL, photo = PhotoDirection(tone = tone), ground = Role.PRIMARY) }

    @Test
    fun `a campaign of another kind of picture, and one that does not say, expands byte for byte as it always did`() {
        assertNull(lawCampaign.pictureKind, "the kind is null unless the studio says it")

        for ((name, direction) in directions + toned.map { "toned" to it })
            for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT)) {
                val plain = expanded(direction)
                val other = expanded(direction, lawCampaign.copy(pictureKind = kind))

                assertEquals(plain, other, "${name} ${kind}")
                assertEquals(encodePlan(plain.plan), encodePlan(other.plan), "${name} ${kind}")
                assertEquals(planDigest(plain.plan), planDigest(other.plan), "${name} ${kind}")
            }
    }

    @Test
    fun `for a pack shot the tone of the photograph is none in every class whatever the direction says, with a note where the direction asked for a tone`() {
        for (direction in toned + directions.map { it.second }) {
            val expansion = packShotOf(direction)
            val resolved = expanded(direction).plan.direction
            val asked = checkNotNull(resolved).photo.tone

            for (shape in AspectClass.entries)
                assertEquals(PictureTone.NONE, expansion.plan.of(shape).picture?.tone, "${shape.name} ${direction.arrangement} asked ${asked}")

            assertEquals(asked != PictureTone.NONE, expansion.notes.any { it.shape == null && "recolor the product" in it.sentence }, "${direction.arrangement} asked ${asked}")
            assertEquals(resolved, expansion.plan.direction, "the plan carries the direction as the system resolved it")
            assertEquals(emptyList(), problems(expansion.plan), "${direction.arrangement} asked ${asked}")
        }
    }

    @Test
    fun `a pack shot of a split, an inset or a tone that is none is expanded as it always was, except for the tone`() {
        for (direction in toned.filter { it.arrangement != Arrangement.FULL } + directions.map { it.second }.filter { it.arrangement != Arrangement.FULL }) {
            val plain = expanded(direction).plan
            val expansion = packShotOf(direction)
            val pack = expansion.plan
            // The upright classes keep the button of a disc direction in the column for a pack shot, which stands where the disc would lie
            val columned = expansion.notes.filter { "the pack shot stands where a disc" in it.sentence }.mapNotNull { it.shape }

            for (shape in AspectClass.entries - squareSetBeside(direction) - columned.toSet()) {
                val wrote = plain.of(shape)

                // An outline in the ground's role is written in the contrasting one where the photograph keeps its colors (outlineColor), so its color moves with the tone.
                val alike = { layout: ShapeLayout -> layout.copy(riders = layout.riders.map { if (it.kind == RiderKind.OUTLINE) it.copy(color = Role.INK) else it }) }

                assertEquals(alike(wrote.copy(picture = wrote.picture?.copy(tone = PictureTone.NONE))), alike(pack.of(shape)), "${shape.name} ${direction.arrangement}")
            }

            for (shape in columned) {
                assertEquals(false, pack.of(shape).button.straddle, shape.name)
                assertNull(pack.of(shape).button.area, shape.name)
            }
        }

        val none = ArtDirection()

        assertEquals(expanded(none), packShotOf(none), "a direction whose tone is none and whose photograph is in a window needs no change, and no note")
    }

    /** The square, in a list, when the laws set a pack shot of [direction] beside the words there (an upright split), else nothing. */
    private fun squareSetBeside(direction: ArtDirection): List<AspectClass> =
        if (packShotOf(direction).notes.any { it.shape == AspectClass.SQUARE && "cannot hold an upright pack" in it.sentence }) listOf(AspectClass.SQUARE) else emptyList()

    @Test
    fun `for a pack shot an upright split in the square is written as a side split with a note, and no other square changes`() {
        var set = 0

        for (direction in toned + directions.map { it.second }) {
            val plain = expanded(direction).plan.of(AspectClass.SQUARE)
            val pack = packShotOf(direction)
            val window = checkNotNull(pack.plan.of(AspectClass.SQUARE).picture).area
            val wasWide = checkNotNull(plain.picture).area.let { it.w > it.h }
            val besides = squareSetBeside(direction).isNotEmpty()

            assertEquals(direction.arrangement == Arrangement.SPLIT && wasWide, besides, "${direction.arrangement} ${plain.picture?.area}")

            if (besides) {
                set++
                assertTrue(window.w < window.h, "the window is upright, a side of the artboard: ${window}")
                assertEquals(emptyList(), problems(pack.plan), "${direction.arrangement}")
            }
        }

        assertTrue(set > 0, "positive control: some direction in the list has an upright split in the square")
    }

    @Test
    fun `for a pack shot a full photograph is a window beside the words, in the ground's role, in every class, with a note for each class that was a whole artboard`() {
        val fulls = toned.filter { it.arrangement == Arrangement.FULL } +
            referenceDirections.map { it.answer.direction }.filter { it.arrangement == Arrangement.FULL } +
            ArtDirection(system = "tinted-field")

        assertTrue(fulls.size > 4)

        for (direction in fulls) {
            val expansion = packShotOf(direction)
            val resolved = checkNotNull(expansion.plan.direction)

            for (shape in AspectClass.entries) {
                val layout = expansion.plan.of(shape)
                val window = checkNotNull(layout.picture).area
                val label = "${shape.name} ${resolved.ground}"

                assertEquals(resolved.ground, layout.background, label)
                assertEquals(emptyList(), layout.panels, label)
                assertEquals(PictureTone.NONE, layout.picture?.tone, label)
                assertTrue(window.w < GRID || window.h < GRID, "${label}: the photograph is not the whole artboard")
                assertTrue(!window.shares(layout.text.area) && !window.shares(layout.legal.area), "${label}: the words do not lie on the photograph")
                assertTrue(layout.button.area?.let { !window.shares(it) } ?: true, "${label}: the button does not lie on the photograph")
                assertEquals(roomy.contains(shape), expansion.notes.any { it.shape == shape && "the words never lie on it" in it.sentence }, label)
            }

            assertEquals(Area(8, 0, 4, 12), expansion.plan.of(AspectClass.WIDE).picture?.area, "the wide banner's window is what it always was")
            assertEquals(Area(10, 0, 2, 12), expansion.plan.of(AspectClass.STRIP).picture?.area, "the strip's window is what it always was")
            assertEquals(TextAlign.CENTER, expansion.plan.of(AspectClass.STRIP).text.align)
            assertEquals(emptyList(), problems(expansion.plan), "${resolved.ground}")
        }

        val tinted = expanded(ArtDirection(system = "tinted-field")).plan

        assertEquals(PictureTone.TINTED, tinted.of(AspectClass.STRIP).picture?.tone, "positive control: the plain laws still tint a full photograph")
        assertEquals(Area(0, 0, GRID, GRID), tinted.of(AspectClass.TALL).picture?.area, "positive control: and still lay it over the whole artboard")
    }

    @Test
    fun `a pack shot keeps the button of a disc direction in the column of an upright class, and the other kinds keep the disc`() {
        val soft = referenceDirections.first { it.file == "ref-4-curve" }.answer
        val campaign = DirectionCampaign(soft.name, soft.idea, PlanType.ORBIT)
        val scene = expandDirection(soft.direction, campaign).plan
        val pack = expandDirection(soft.direction, campaign.copy(pictureKind = PictureKind.PACK_SHOT)).plan

        assertTrue(scene.of(AspectClass.PORTRAIT).button.straddle, "positive control: the scene's portrait has a disc on the seam")
        assertTrue(pack.of(AspectClass.LANDSCAPE).button.straddle, "a side class keeps the disc of a pack shot")

        for (shape in listOf(AspectClass.TALL, AspectClass.PORTRAIT)) {
            assertEquals(false, pack.of(shape).button.straddle, shape.name)
            assertNull(pack.of(shape).button.area, shape.name)
        }
    }
}
