package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.cellFacts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The kinds of mend a list of steps makes, in order. */
private fun List<Rung>.kinds(): List<MendKind> = map { it.kind }

/** A rider of the seam, in the color that makes it ordinary: the tests change what they test. */
private fun rider(kind: RiderKind, side: RiderSide, at: Int = 50, length: Int = 100, opacity: Int = 100) =
    Rider(kind, side, Role.INK, RiderWeight.WIDE, at, length, opacity)

private fun band(at: Int = 50, length: Int = 100, opacity: Int = 100) = rider(RiderKind.BAND, RiderSide.PHOTO, at, length, opacity)

private fun layoutOf(vararg riders: Rider, seam: Seam? = diagonal): ShapeLayout = basePlan.layouts.square.copy(seam = seam, riders = riders.toList())

private fun finding(kind: Kind, vararg named: String): Finding =
    Finding(kind, SQUARE, null, "square headline (Square social 1080x1080): " + named.joinToString(" and ") + " lies under the words")

private fun Rung.rider(): Rider = layout.riders.single()

/**
 * The device ladder (plan/mend/ladder): the order of the steps for each device and each fault, how a step is
 * judged (the first that mends the fault without a new kind of fault is kept), and the ladder on the seeded pack shot.
 */
class DeviceLadderTest {
    private val pictures = listOf(
        LabeledFacts("product 1", "hero/hot-cake-mix", measurePicture(ImageIO.read(Path.of("examples/migasol/assets/hot-cake-mix/reference.png").toFile())))
    )
    private val copy = proofCampaignOf(migasol).copy.getValue("en")
    private val formats = builtInFormats()

    /**
     * The same photograph as the studio measures a cut-out product placed on its own backdrop ([PictureKind.PRODUCT]). The
     * builder is not told where the product is in a cut-out (the layout places it itself), so the seam is drawn as the plan
     * writes it and a rider or the wedge can cover the product. For a pack shot the builder knows where the product is and
     * moves the photograph clear of the seam, and the seam yields to the product, so nothing of the seam covers it there.
     */
    private val cutOutPictures = pictures.map { LabeledFacts(it.label, it.asset, it.facts.copy(kind = PictureKind.PRODUCT)) }

    // The steps of a band, a ghost and an outline.

    @Test
    fun `a band that spoils the ground under the words is slid nearest first, then drawn thinner, then shortened, then faded, then taken out`() {
        val rungs = riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.WORDS, null)
        val thinner = RiderWeight.entries.filter { it < RiderWeight.WIDE }.reversed()

        assertEquals(
            List(thinner.size) { listOf(MendKind.RIDER_THINNED, MendKind.RIDER_SLID) }.flatten() + List(2) { MendKind.RIDER_SHRUNK } +
                MendKind.RIDER_FADED + MendKind.RIDER_REMOVED,
            rungs.kinds()
        )
        assertTrue(rungs.size <= MAX_RIDER_RUNGS, "no list holds more than ${MAX_RIDER_RUNGS} steps: ${rungs.size}")
        assertEquals(thinner, rungs.filter { it.kind == MendKind.RIDER_THINNED }.map { it.rider().weight }, "thin at full length comes before any shortening")
        assertEquals(List(thinner.size) { 35 }, rungs.filter { it.kind == MendKind.RIDER_SLID }.map { it.rider().at }, "one slide, to the nearest place, at each weight")
        assertEquals(listOf(70, 45), rungs.filter { it.kind == MendKind.RIDER_SHRUNK }.map { it.rider().length })
        assertEquals(thinner.last(), rungs.first { it.kind == MendKind.RIDER_SHRUNK }.rider().weight, "a band is shortened only once it is as thin as it goes")
        assertEquals(listOf(60), rungs.filter { it.kind == MendKind.RIDER_FADED }.map { it.rider().opacity })
        assertEquals(emptyList(), rungs.last().layout.riders)
    }

    @Test
    fun `a band written thin is slid and faded but never shortened, and a wide one still is`() {
        val rule = riderRungs(SQUARE, layoutOf(band().copy(weight = RiderWeight.THIN)), 0, LadderFault.WORDS, null)
        val block = riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.WORDS, null)

        assertTrue(MendKind.RIDER_SHRUNK !in rule.kinds(), "a rule line is whole or absent: ${rule.kinds()}")
        assertTrue(MendKind.RIDER_SLID in rule.kinds() && MendKind.RIDER_REMOVED in rule.kinds(), "it is slid and at last taken out: ${rule.kinds()}")
        assertTrue(MendKind.RIDER_SHRUNK in block.kinds(), "positive control: a wide band is shortened")
    }

    @Test
    fun `a slide goes away from the words first, and a ghost and an outline have the steps of a band`() {
        val awayFromTop = riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.WORDS, 0.3).first { it.kind == MendKind.RIDER_SLID }
        val awayFromBottom = riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.WORDS, 0.7).first { it.kind == MendKind.RIDER_SLID }

        assertEquals(65, awayFromTop.rider().at)
        assertEquals(35, awayFromBottom.rider().at)

        for (kind in listOf(RiderKind.GHOST, RiderKind.OUTLINE)) {
            val side = if (kind == RiderKind.OUTLINE) RiderSide.ACROSS else RiderSide.PHOTO
            val own = riderRungs(SQUARE, layoutOf(rider(kind, side)), 0, LadderFault.WORDS, null)

            val expected = if (kind == RiderKind.OUTLINE) {
                List(3) { MendKind.RIDER_SLID } + List(2) { MendKind.RIDER_SHRUNK } + List(2) { MendKind.RIDER_FADED } + MendKind.RIDER_REMOVED
            } else {
                riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.WORDS, null).kinds()
            }

            assertEquals(expected, own.kinds(), kind.name)
        }
    }

    @Test
    fun `a band that covers the product is faded to 60 and an outline never is, and a line that crosses it is never faded`() {
        val cover = riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.COVER, null)
        val outline = layoutOf(rider(RiderKind.OUTLINE, RiderSide.ACROSS))

        val thinner = RiderWeight.entries.filter { it < RiderWeight.WIDE }.size

        assertEquals(emptyList(), cover.filter { it.kind == MendKind.RIDER_FADED }.map { it.rider().opacity }, "a band is thinned and shortened for the product, never faded")
        assertEquals(
            List(thinner) { listOf(MendKind.RIDER_THINNED, MendKind.RIDER_SLID) }.flatten() + List(2) { MendKind.RIDER_SHRUNK } + MendKind.RIDER_REMOVED,
            cover.kinds()
        )
        assertTrue(cover.size <= MAX_RIDER_RUNGS, "no list holds more than ${MAX_RIDER_RUNGS} steps: ${cover.size}")
        assertTrue(riderRungs(SQUARE, outline, 0, LadderFault.COVER, null).none { it.kind == MendKind.RIDER_FADED || it.kind == MendKind.RIDER_THINNED })
        assertTrue(riderRungs(SQUARE, layoutOf(band()), 0, LadderFault.LINE, null).none { it.kind == MendKind.RIDER_FADED })
        assertEquals(MendKind.RIDER_REMOVED, riderRungs(SQUARE, outline, 0, LadderFault.LINE, null).last().kind)
    }

    @Test
    fun `a slide that changes nothing of what the rider covers, and a shortening below the least length, are not steps`() {
        val whole = riderRungs(SQUARE, layoutOf(band(at = 50, length = 100)), 0, LadderFault.COVER, null)
        val short = riderRungs(SQUARE, layoutOf(band(at = 50, length = MIN_RIDER_LENGTH)), 0, LadderFault.COVER, null)

        assertTrue(whole.none { it.kind == MendKind.RIDER_SLID && it.rider().at == 50 })
        assertTrue(short.none { it.kind == MendKind.RIDER_SHRUNK }, short.kinds().toString())
    }

    // The steps of an echo and of dots.

    @Test
    fun `an echo that spoils the ground under the words is faded to the floor, cut back to the half away from the words, then taken out`() {
        val echo = rider(RiderKind.ECHO, RiderSide.GROUND)
        val rungs = riderRungs(SQUARE, layoutOf(echo), 0, LadderFault.WORDS, 0.3)

        assertEquals(listOf(MendKind.RIDER_FADED, MendKind.RIDER_SHRUNK, MendKind.RIDER_REMOVED), rungs.kinds())
        assertEquals(listOf(MIN_OPACITY), rungs.filter { it.kind == MendKind.RIDER_FADED }.map { it.rider().opacity })
        assertEquals(50 to 75, rungs[1].rider().let { it.length to it.at }, "the half away from words that lie in the upper part")
        assertEquals(25, riderRungs(SQUARE, layoutOf(echo), 0, LadderFault.WORDS, 0.8)[1].rider().at)
    }

    @Test
    fun `no step takes a rider's opacity below the floor or its length below the least, and an echo that is at the floor is not faded`() {
        for (kind in RiderKind.entries) {
            val side = if (kind == RiderKind.ECHO) RiderSide.GROUND else RiderSide.PHOTO

            for (opacity in listOf(100, 60, 30, MIN_OPACITY)) {
                for (fault in LadderFault.entries) {
                    val layout = layoutOf(rider(kind, side, length = 30, opacity = opacity))

                    for (rung in riderRungs(SQUARE, layout, 0, fault, null).filter { it.kind != MendKind.RIDER_REMOVED }) {
                        assertTrue(rung.rider().opacity in MIN_OPACITY..opacity, "$kind $fault: ${rung.kind} ${rung.rider().opacity}")
                        assertTrue(rung.rider().length >= MIN_RIDER_LENGTH, "$kind $fault: ${rung.kind} ${rung.rider().length}")
                    }
                }
            }
        }

        val atFloor = riderRungs(SQUARE, layoutOf(rider(RiderKind.ECHO, RiderSide.GROUND, opacity = MIN_OPACITY)), 0, LadderFault.WORDS, null)

        assertEquals(listOf(MendKind.RIDER_SHRUNK, MendKind.RIDER_REMOVED), atFloor.kinds())
    }

    @Test
    fun `an echo or dots that cover the product, or leave a strip, are taken out at once`() {
        for (kind in listOf(RiderKind.ECHO, RiderKind.DOTS)) {
            val layout = layoutOf(rider(kind, RiderSide.GROUND))

            for (fault in listOf(LadderFault.COVER, LadderFault.LINE, LadderFault.LEFTOVER))
                assertEquals(listOf(MendKind.RIDER_REMOVED), riderRungs(SQUARE, layout, 0, fault, null).kinds(), "$kind $fault")
        }

        val dots = riderRungs(SQUARE, layoutOf(rider(RiderKind.DOTS, RiderSide.GROUND)), 0, LadderFault.WORDS, null)

        assertEquals(listOf(MendKind.RIDER_FADED, MendKind.RIDER_SHRUNK, MendKind.RIDER_REMOVED), dots.kinds())
    }

    // The steps of a swath.

    @Test
    fun `a swath is faded and taken out, and slid or shortened never, because it has its own place at the two ends of the edge`() {
        val layout = layoutOf(rider(RiderKind.SWATH, RiderSide.ACROSS))

        assertEquals(
            listOf(MendKind.RIDER_FADED, MendKind.RIDER_FADED, MendKind.RIDER_REMOVED),
            riderRungs(SQUARE, layout, 0, LadderFault.WORDS, null).kinds()
        )
        assertEquals(listOf(MendKind.RIDER_REMOVED), riderRungs(SQUARE, layout, 0, LadderFault.COVER, null).kinds())
        assertEquals(listOf(MendKind.RIDER_REMOVED), riderRungs(SQUARE, layout, 0, LadderFault.LEFTOVER, null).kinds())
    }

    @Test
    fun `a rider that leaves a strip showing is taken out and nothing else, the other riders staying as they are`() {
        val layout = layoutOf(band(), rider(RiderKind.ECHO, RiderSide.GROUND), band(at = 20))
        val rungs = riderRungs(SQUARE, layout, 1, LadderFault.LEFTOVER, null)

        assertEquals(listOf(MendKind.RIDER_REMOVED), rungs.kinds())
        assertEquals(listOf(band(), band(at = 20)), rungs.single().layout.riders)
        assertEquals("square: rider 2, the echo, was taken out because it left a thin strip showing.", rungs.single().sentence)
    }

    @Test
    fun `the riders the layout draws nothing of are taken out one after the other, the last first, each with its sentence`() {
        val layout = layoutOf(band(), rider(RiderKind.ECHO, RiderSide.GROUND), band(at = 20))
        val rungs = absentRiderRungs(SQUARE, layout, listOf(0, 2))

        assertEquals(listOf(MendKind.RIDER_REMOVED, MendKind.RIDER_REMOVED), rungs.kinds())
        assertEquals(listOf(layout.riders[1]), rungs.last().layout.riders)
        assertTrue("rider 3, the band, was taken out of the plan because the layout draws nothing of it" in rungs[0].sentence, rungs[0].sentence)
        assertTrue("rider 1, the band," in rungs[1].sentence, rungs[1].sentence)
        assertEquals(emptyList(), absentRiderRungs(SQUARE, layout, emptyList()))
    }

    // The steps of the wedge.

    @Test
    fun `a diagonal wedge is flipped, made flatter one step of 6 degrees at a time, and made straight`() {
        for (fault in listOf(LadderFault.WORDS, LadderFault.COVER, LadderFault.LINE)) {
            val rungs = wedgeRungs(SQUARE, layoutOf(seam = diagonal), fault)

            assertEquals(listOf(MendKind.SEAM_FLIPPED) + List(3) { MendKind.SEAM_FLATTER } + MendKind.SEAM_STRAIGHT, rungs.kinds(), fault.name)
            assertEquals(SeamRise.END, rungs[0].layout.seam?.rise)
            assertEquals(listOf(18, 12, 6), rungs.filter { it.kind == MendKind.SEAM_FLATTER }.map { it.layout.seam?.lean })
            assertEquals(Seam(SeamShape.STRAIGHT), rungs.last().layout.seam)
        }

        assertEquals(listOf(MendKind.SEAM_STRAIGHT), wedgeRungs(SQUARE, layoutOf(seam = diagonal), LadderFault.LEFTOVER).kinds())
        assertEquals(
            listOf(MendKind.SEAM_FLIPPED, MendKind.SEAM_FLATTER, MendKind.SEAM_FLATTER, MendKind.SEAM_STRAIGHT),
            wedgeRungs(SQUARE, layoutOf(seam = diagonal.copy(lean = 18)), LadderFault.WORDS).kinds()
        )
    }

    @Test
    fun `an arc wedge is made one step shallower at a time and then straight, and a straight seam has no step`() {
        val deep = Seam(SeamShape.ARC, depth = SeamDepth.DEEP)
        val rungs = wedgeRungs(SQUARE, layoutOf(seam = deep), LadderFault.WORDS)

        assertEquals(listOf(MendKind.SEAM_FLATTER, MendKind.SEAM_FLATTER, MendKind.SEAM_STRAIGHT), rungs.kinds())
        assertEquals(listOf(SeamDepth.REGULAR, SeamDepth.SHALLOW), rungs.take(2).map { it.layout.seam?.depth })
        assertEquals(listOf(MendKind.SEAM_STRAIGHT), wedgeRungs(SQUARE, layoutOf(seam = deep.copy(depth = SeamDepth.SHALLOW)), LadderFault.COVER).kinds())
        assertEquals(emptyList(), wedgeRungs(SQUARE, layoutOf(seam = Seam(SeamShape.STRAIGHT)), LadderFault.COVER))
        assertEquals(emptyList(), wedgeRungs(SQUARE, layoutOf(seam = null), LadderFault.COVER))
    }

    @Test
    fun `a straight seam keeps its riders, and the plan with it passes the written rules`() {
        val layout = layoutOf(band(), seam = diagonal)
        val straight = wedgeRungs(SQUARE, layout, LadderFault.COVER).last()

        assertEquals(layout.riders, straight.layout.riders)
        assertEquals(emptyList(), checkPlan(basePlan.withShape(SQUARE) { straight.layout }))
    }

    // What the finding names.

    @Test
    fun `a finding names a rider, the wedge or a panel by the words the picture rules use, and a mark, the ground and the picture are no device`() {
        val layout = basePlan.layouts.square.copy(riders = listOf(band(), band(at = 30)), seam = diagonal)

        assertEquals(LadderDevice.RiderAt(1), deviceOf("square headline (Square social 1080x1080): its words have contrast 1.1 to 1 where rider 2 band lies under them", layout))
        assertEquals(LadderDevice.RiderAt(0), deviceOf("square rider 1 echo 2 (Square social 1080x1080): it covers 12% of the product", layout))
        assertEquals(LadderDevice.Wedge, deviceOf("square seam wedge left (Square social 1080x1080): its line crosses the product", layout))
        assertEquals(LadderDevice.PanelAt(1), deviceOf("square panel 2 (Square social 1080x1080): it covers 12% of the product", layout))
        assertNull(deviceOf("square headline (Square social 1080x1080): its words have contrast 1.1 to 1 on the ground and need 4.5 to 1", layout))
        assertNull(deviceOf("square headline (Square social 1080x1080): its words have contrast 1.1 to 1 where the picture lies under them", layout))
        assertNull(deviceOf("square headline (Square social 1080x1080): where rider 3 band lies under them", layout), "no third rider")
        val marked = layout.copy(panels = layout.panels + Panel(PanelShape.DOTS, Area(0, 0, 2, 2), Role.INK, 100, false))
        assertNull(deviceOf("square panel ${marked.panels.size} (Square social 1080x1080): it covers 12% of the product", marked))
    }

    @Test
    fun `only the faults of a device are the ladder's`() {
        assertEquals(
            mapOf(
                Kind.WORDS_GROUND to LadderFault.WORDS,
                Kind.WORDS_GROUND_CALM to LadderFault.WORDS,
                Kind.COVER to LadderFault.COVER,
                Kind.LINE to LadderFault.LINE,
                Kind.SLIVER to LadderFault.LEFTOVER,
                Kind.STUB to LadderFault.LEFTOVER,
                Kind.PLATE to LadderFault.EDGE,
                Kind.WORDS_RIDER to LadderFault.NEAR_WORDS
            ),
            Kind.entries.mapNotNull { kind -> kind.ladderFault?.let { kind to it } }.toMap()
        )
    }

    // How a step is judged: the first that mends the fault and brings no new kind of fault is kept.

    private fun planOf(layout: ShapeLayout): AcceptedPlan {
        val plan = basePlan.withShape(SQUARE) { layout }

        return AcceptedPlan(plan, compiled(plan))
    }

    /** A judge whose measure says what [faulty] says of the rider of the plan it is asked about: the findings it still has. */
    private fun judging(kinds: Set<Kind>, faulty: (Rider?) -> List<Finding>) = Judge(
        shape = SQUARE,
        kinds = kinds,
        fit = { FittedPlan(it, emptyList()) },
        measure = { faulty(it.plan.layouts.square.riders.firstOrNull()) }
    )

    private val wordsFault = LadderFault.WORDS to LadderDevice.RiderAt(0)

    @Test
    fun `the first step that mends the fault is kept, and the steps after it are not looked at`() {
        val tried = mutableListOf<Int>()
        val judge = judging(setOf(Kind.WORDS_GROUND)) { rider ->
            tried += checkNotNull(rider).at + if (rider.weight == RiderWeight.THIN) 1000 else 0

            if (rider.weight == RiderWeight.THIN && rider.at == 50) emptyList() else listOf(finding(Kind.WORDS_GROUND, "rider 1 band"))
        }
        val plan = planOf(layoutOf(band()))
        val rungs = riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.WORDS, null)

        val kept = assertNotNull(judge.firstKept(plan, rungs, wordsFault))

        assertEquals(MendKind.RIDER_THINNED, kept.rung.kind)
        assertEquals(RiderWeight.THIN, kept.accepted.plan.layouts.square.riders.single().weight)
        assertEquals(listOf(50, 35, 1050), tried, "the steps before are tried and fail, the ones after are not tried")
    }

    @Test
    fun `when a step is not enough the next is taken, down to the one that clears, and the rider is taken out when none does`() {
        val plan = planOf(layoutOf(band()))
        val rungs = riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.COVER, null)
        val kinds = setOf(Kind.COVER)
        val faded = judging(kinds) { if (checkNotNull(it).weight == RiderWeight.REGULAR) emptyList() else listOf(finding(Kind.COVER, "rider 1 band")) }
        val never = judging(kinds) { if (it == null) emptyList() else listOf(finding(Kind.COVER, "rider 1 band")) }

        assertEquals(MendKind.RIDER_THINNED, faded.firstKept(plan, rungs, LadderFault.COVER to LadderDevice.RiderAt(0))?.rung?.kind)
        val last = assertNotNull(never.firstKept(plan, rungs, LadderFault.COVER to LadderDevice.RiderAt(0)))
        assertEquals(MendKind.RIDER_REMOVED, last.rung.kind)
        assertEquals(emptyList(), last.accepted.plan.layouts.square.riders)
    }

    @Test
    fun `a step that brings a new kind of fault is not kept, though it mends the fault it was taken for`() {
        val plan = planOf(layoutOf(band()))
        val rungs = riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.WORDS, null)
        val judge = judging(setOf(Kind.WORDS_GROUND)) { rider ->
            val own = checkNotNull(rider)

            when {
                own.at == 35 && own.weight == RiderWeight.REGULAR -> listOf(finding(Kind.SLIVER, "rider 1 band"))
                own.weight == RiderWeight.WIDE || own.at == 50 -> listOf(finding(Kind.WORDS_GROUND, "rider 1 band"))
                else -> emptyList()
            }
        }

        val kept = assertNotNull(judge.firstKept(plan, rungs, wordsFault))

        assertEquals(35, kept.accepted.plan.layouts.square.riders.single().at, "the slide at 35 brings a sliver, the next weight is slid to 35 and is kept")
    }

    @Test
    fun `a kind of fault the shape had before is not new, and a fault that names another device does not keep the step from being taken`() {
        val plan = planOf(layoutOf(band(), band(at = 20)))
        val rungs = riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.WORDS, null)
        val judge = judging(setOf(Kind.WORDS_GROUND, Kind.COVER)) {
            listOf(finding(Kind.COVER, "rider 1 band"), finding(Kind.WORDS_GROUND, "rider 2 band"))
        }

        assertEquals(MendKind.RIDER_THINNED, judge.firstKept(plan, rungs, wordsFault)?.rung?.kind)
    }

    @Test
    fun `taking a rider out is kept even when the finding still names its old number, which now belongs to the next rider`() {
        val plan = planOf(layoutOf(band(), band(at = 20)))
        val removal = riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.WORDS, null).last()
        val judge = judging(setOf(Kind.WORDS_GROUND)) { listOf(finding(Kind.WORDS_GROUND, "rider 1 band")) }

        assertEquals(MendKind.RIDER_REMOVED, judge.keep(plan, removal, wordsFault)?.rung?.kind)
        assertNull(judge.keep(plan, riderRungs(SQUARE, plan.plan.layouts.square, 0, LadderFault.WORDS, null).first(), wordsFault))
    }

    @Test
    fun `a wedge that covers the product is flipped when that mends it, and made flatter when only that does`() {
        val plan = planOf(layoutOf(seam = diagonal))
        val rungs = wedgeRungs(SQUARE, plan.plan.layouts.square, LadderFault.COVER)
        val named = LadderFault.COVER to LadderDevice.Wedge
        val covering = listOf(finding(Kind.COVER, "seam wedge left"))
        val flips = Judge(SQUARE, setOf(Kind.COVER), { FittedPlan(it, emptyList()) }, { if (it.plan.layouts.square.seam?.rise == SeamRise.END) emptyList() else covering })
        val flatter = Judge(SQUARE, setOf(Kind.COVER), { FittedPlan(it, emptyList()) }, { if (checkNotNull(it.plan.layouts.square.seam).lean <= 12 && it.plan.layouts.square.seam.rise == SeamRise.START) emptyList() else covering })

        assertEquals(MendKind.SEAM_FLIPPED, flips.firstKept(plan, rungs, named)?.rung?.kind)
        val kept = assertNotNull(flatter.firstKept(plan, rungs, named))
        assertEquals(MendKind.SEAM_FLATTER, kept.rung.kind)
        assertEquals(12, kept.accepted.plan.layouts.square.seam?.lean, "18 was not enough, 12 is")
    }

    @Test
    fun `a step that changes the window is refused when its judging fit lays the window anew, and the next rung is tried`() {
        val plan = planOf(layoutOf(seam = diagonal))
        val layout = plan.plan.layouts.square
        val picture = checkNotNull(layout.picture)
        val narrower = { columns: Int -> Rung(MendKind.WINDOW_SIZE, layout.copy(picture = picture.copy(area = picture.area.copy(w = picture.area.w - columns))), "narrowed by $columns") }
        val rungs = listOf(narrower(1), narrower(2))
        val relay = { shape: AspectClass -> Mend(shape, MendKind.WINDOW_CUT, "The window is laid anew so that the whole product shows.") }
        val judging = { shape: AspectClass, relaid: (AcceptedPlan) -> Boolean ->
            Judge(SQUARE, setOf(Kind.COVER), { FittedPlan(it, emptyList(), if (relaid(it)) listOf(relay(shape)) else emptyList()) }, { emptyList() })
        }
        val narrowedByOne = { it: AcceptedPlan -> checkNotNull(it.plan.layouts.square.picture).area.w == picture.area.w - 1 }

        assertEquals("narrowed by 1", judging(SQUARE) { false }.firstKept(plan, rungs)?.rung?.sentence)
        assertEquals("narrowed by 2", judging(SQUARE, narrowedByOne).firstKept(plan, rungs)?.rung?.sentence, "the first is refused: its fit lays the window anew")
        assertEquals("narrowed by 1", judging(AspectClass.TALL, narrowedByOne).firstKept(plan, rungs)?.rung?.sentence, "another class's relay does not count")

        val logo = Rung(MendKind.LOGO_MOVED, layout.copy(logo = layout.logo.copy(place = LogoCorner.BOTTOM)), "moved")
        assertEquals("moved", judging(SQUARE) { true }.keep(plan, logo)?.rung?.sentence, "a step that leaves the window says nothing of it")
    }

    // The ladder on the seeded photograph: the class is built and measured again after each step. A cover by the seam arises
    // only for a cut-out product ([cutOutPictures]); a pack shot is drawn clear of the seam.

    private fun fitted(plan: LayoutPlan, shown: List<LabeledFacts> = pictures): AcceptedPlan =
        fitPlan(AcceptedPlan(plan, compiled(plan)), formats, copy, migasol.tokens, exampleFonts, shown).accepted

    private fun findings(of: AcceptedPlan, shape: AspectClass = SQUARE, shown: List<LabeledFacts> = pictures) =
        pictureFindings(of.template, formats, copy, migasol.tokens, exampleFonts, shown).filter { it.shape == shape }

    private fun mended(plan: LayoutPlan, shown: List<LabeledFacts> = pictures) =
        assertNotNull(mendPictures(fitted(plan, shown), formats, copy, migasol.tokens, exampleFonts, shown))

    /** The photograph with the product located, as the sheets draw it: the disc's standing is read from what is built there. */
    private val photo = cellContent(PictureSet.PHOTO)

    private val photoPictures = listOf(LabeledFacts("product 1", photo.hero ?: PROOF_HERO, cellFacts(PictureSet.PHOTO)))

    private fun fittedOnPhoto(plan: LayoutPlan): AcceptedPlan =
        fitPlan(AcceptedPlan(plan, compiled(plan)), formats, photo, migasol.tokens, exampleFonts, photoPictures).accepted

    private fun mendedOnPhoto(plan: LayoutPlan) =
        assertNotNull(mendPictures(fittedOnPhoto(plan), formats, photo, migasol.tokens, exampleFonts, photoPictures))

    private fun squareMends(made: MendedPlan) = made.mends.filter { it.shape == SQUARE }

    @Test
    fun `a band written for the ground's side is clipped at the window's edge, and is slid when it lies too near the words`() {
        // The band no longer lies on the ground under the words (it is clipped at the picture window's edge), so there is no
        // WORDS_GROUND finding of it; it lies over the wedge, within the gap the picture rules keep from a line of words, and it is slid.
        val plan = squarePlan(diagonal, listOf(Rider(RiderKind.BAND, RiderSide.GROUND, Role.ACCENT, RiderWeight.THIN)))
        val before = findings(fitted(plan)).filter { "rider 1 band" in it.sentence }

        assertEquals(emptyList(), before.filter { it.kind == Kind.WORDS_GROUND }, before.toString())
        assertTrue(before.any { it.kind == Kind.WORDS_RIDER }, before.toString())

        val made = mended(plan)

        assertTrue(squareMends(made).isNotEmpty() && squareMends(made).all { it.kind == MendKind.RIDER_SLID }, squareMends(made).toString())
        assertTrue(made.accepted.plan.layouts.square.riders.single().at != 50, "the band left its place")
        assertEquals(emptyList(), findings(made.accepted).filter { it.kind == Kind.WORDS_GROUND || it.kind == Kind.WORDS_GROUND_CALM })
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
    }

    @Test
    fun `a wide band over a product is drawn thinner, the nearest weight first, until it clears the product, and stays`() {
        val plan = squarePlan(diagonal, listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.INK, RiderWeight.WIDE)))
        assertTrue(findings(fitted(plan, cutOutPictures), shown = cutOutPictures).any { it.kind == Kind.COVER && "rider 1 band" in it.sentence })

        val made = mended(plan, cutOutPictures)

        val mends = squareMends(made).map { it.kind }
        val kept = made.accepted.plan.layouts.square.riders.single()

        // Thin at full length is tried before anything else: the first mend thins, and a later one may slide the thinner band.
        assertEquals(MendKind.RIDER_THINNED, mends.first())
        assertTrue(mends.all { it == MendKind.RIDER_THINNED || it == MendKind.RIDER_SLID }, mends.toString())
        assertTrue(kept.weight < RiderWeight.WIDE && kept.length == 100 && kept.opacity == 100, kept.toString())
        assertEquals(plan.layouts.square.riders.single().copy(weight = kept.weight, at = kept.at), kept, "nothing else of the rider changes")
        assertEquals(emptyList(), findings(made.accepted, shown = cutOutPictures).filter { it.kind == Kind.COVER })
        assertEquals(plan.layouts.square.seam, made.accepted.plan.layouts.square.seam, "the seam is as it was")
        assertEquals(plan.layouts.landscape.copy(picture = null), made.accepted.plan.layouts.landscape.copy(picture = null), "another shape is as it was")
        assertEquals(plan.direction, made.accepted.plan.direction)
    }

    @Test
    fun `an echo that fading to the floor would only hide is taken out, so the plan does not say an echo is drawn that is not`() {
        // The build leaves out a line that does not reach the contrast a line needs, and an echo at the floor's opacity never does: the fault would be gone with the echo,
        // which a fade would leave in the plan as drawn. The ladder keeps no step that hides a device; the step that takes it out says so.
        val plan = squarePlan(diagonal, listOf(Rider(RiderKind.ECHO, RiderSide.GROUND, Role.ACCENT, RiderWeight.THIN)))
        assertTrue(findings(fitted(plan)).any { it.kind == Kind.WORDS_GROUND && "rider 1 echo" in it.sentence })

        val made = mended(plan)

        assertEquals(listOf(MendKind.RIDER_REMOVED), squareMends(made).map { it.kind })
        assertEquals(emptyList(), made.accepted.plan.layouts.square.riders, "the stored plan says what is drawn")
        assertEquals(emptyList(), findings(made.accepted).filter { it.kind == Kind.WORDS_GROUND || it.kind == Kind.WORDS_GROUND_CALM })
    }

    @Test
    fun `an opaque echo no fading clears is taken out as a mend, and the plan is not refused for it`() {
        val plan = squarePlan(diagonal, listOf(Rider(RiderKind.ECHO, RiderSide.GROUND, Role.SURFACE, RiderWeight.THIN)))
        assertTrue(findings(fitted(plan)).any { it.kind == Kind.WORDS_GROUND })

        val made = mended(plan)
        val mend = squareMends(made).single()

        assertEquals(MendKind.RIDER_REMOVED, mend.kind)
        assertTrue("rider 1, the echo," in mend.sentence, mend.sentence)
        assertEquals(emptyList(), made.accepted.plan.layouts.square.riders, "the stored plan says what is drawn")
        assertEquals(emptyList(), findings(made.accepted), "nothing of the square is left to refuse")
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
    }

    @Test
    fun `a panel of a stored plan that covers the product is moved or faded before it is put behind the picture`() {
        val made = mended(basePlan)

        assertEquals(setOf(MendKind.PANEL_FADED), made.mends.filter { it.shape == AspectClass.TALL || it.shape == AspectClass.PORTRAIT }.map { it.kind }.toSet())
        assertEquals(60, made.accepted.plan.layouts.tall.panels[1].opacity)
        assertEquals(basePlan.layouts.tall.panels[1].area, made.accepted.plan.layouts.tall.panels[1].area, "no slide of one cell or two clears it")
    }

    @Test
    fun `a plan with no device is left as it was`() {
        assertEquals(emptyList(), shapesWithDevices(basePlan))
        assertEquals(listOf(SQUARE), shapesWithDevices(squarePlan(diagonal, listOf(band()))))
    }

    @Test
    fun `dots over a photograph whose colors the build does not know are left out of the build, and are taken out of the plan as a mend, with the wedge as it was`() {
        // The dots are no longer drawn where the photograph's colors are not known, so they no longer add to what the wedge covers of the product: the wedge alone clears it.
        val plan = squarePlan(diagonal, listOf(Rider(RiderKind.DOTS, RiderSide.PHOTO, Role.INK, RiderWeight.WIDE)))
        assertEquals(emptyList(), findings(fitted(plan, cutOutPictures), shown = cutOutPictures).filter { it.kind == Kind.COVER })

        val made = mended(plan, cutOutPictures)
        val mend = squareMends(made).single()

        assertEquals(MendKind.RIDER_REMOVED, mend.kind)
        assertTrue("rider 1, the dots," in mend.sentence, mend.sentence)
        assertEquals(plan.layouts.square.seam, made.accepted.plan.layouts.square.seam, "the wedge is as it was")
        assertEquals(emptyList(), made.accepted.plan.layouts.square.riders)
        assertEquals(emptyList(), findings(made.accepted, shown = cutOutPictures))
    }

    @Test
    fun `a rider the layout draws nothing of is taken out of the plan as a mend, and the riders that are drawn keep their steps`() {
        val ghost = squarePlan(diagonal, listOf(Rider(RiderKind.GHOST, RiderSide.PHOTO, Role.INK, RiderWeight.WIDE)))
        val alone = mended(ghost, cutOutPictures)

        // A wide ghost is no longer left out of the build: it is drawn thinner, so it is mended, not taken out as absent.
        assertEquals(MendKind.SEAM_FLATTER, squareMends(alone).first().kind)
        assertTrue(squareMends(alone).drop(1).all { it.kind == MendKind.RIDER_SLID || it.kind == MendKind.RIDER_THINNED }, squareMends(alone).toString())
        assertTrue(alone.accepted.plan.layouts.square.riders.isNotEmpty(), "the ghost stays")

        val three = squarePlan(
            diagonal,
            listOf(
                Rider(RiderKind.BAND, RiderSide.PHOTO, Role.INK, RiderWeight.WIDE),
                Rider(RiderKind.BAND, RiderSide.GROUND, Role.ACCENT, RiderWeight.WIDE),
                Rider(RiderKind.GHOST, RiderSide.PHOTO, Role.SURFACE, RiderWeight.WIDE)
            )
        )
        val capped = squareMends(mended(three, cutOutPictures))

        // The ghost is no longer left out of the build for the band's cap: it is drawn thinner. The ladder mends what the sheet then
        // faults (a fade, a flatter wedge, a slide) and takes a rider out only where no step clears.
        // Slides, thinnings and shortenings are the steps before a removal; the wedge is made flatter once.
        assertEquals(1, capped.count { it.kind == MendKind.SEAM_FLATTER }, capped.toString())
        assertTrue(capped.all { it.kind != MendKind.RIDER_REMOVED || "taken out" in it.sentence }, capped.toString())
        assertTrue(capped.any { it.kind == MendKind.RIDER_SLID || it.kind == MendKind.RIDER_SHRUNK }, capped.toString())
    }

    @Test
    fun `a disc the built document does not stand on the seam returns to the text column`() {
        val noRoom = discPlan(Area(5, 9, 3, 2), PlanLogo(LogoCorner.TOP, LogoSize.LARGE))
        val tooSmall = discPlan(Area(5, 1, 3, 1))

        for ((name, plan) in listOf("no room" to noRoom, "too small" to tooSmall)) {
            assertEquals(emptyList(), checkPlan(plan))

            val made = mendedOnPhoto(plan)
            val button = made.accepted.plan.layouts.square.button

            assertEquals(listOf(MendKind.DISC_TO_COLUMN), squareMends(made).map { it.kind }, name)
            assertNull(button.area, name)
            assertEquals(false, button.straddle, name)
            assertEquals(ButtonShape.PILL, button.shape, name)
            assertEquals(emptyList(), checkPlan(made.accepted.plan), name)
            assertEquals(plan.layouts.square.copy(button = button), made.accepted.plan.layouts.square.copy(picture = plan.layouts.square.picture))
        }
    }

    @Test
    fun `a disc that stands on the seam is left where it is`() {
        val plan = discPlan(Area(5, 0, 3, 2))
        assertEquals(emptyList(), checkPlan(plan))

        val made = mendPictures(fittedOnPhoto(plan), formats, photo, migasol.tokens, exampleFonts, photoPictures)

        assertEquals(emptyList(), made?.mends.orEmpty().filter { it.shape == SQUARE })
    }
}

private fun deviceOf(sentence: String, layout: ShapeLayout): LadderDevice? = devicesOf(sentence, layout).firstOrNull()
