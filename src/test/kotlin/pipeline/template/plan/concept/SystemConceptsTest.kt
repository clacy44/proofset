package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.ExampleKind
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The systems laid over the concepts of a request (conceptsFor with the systems parameter). */
class SystemConceptsTest {
    private val kinds = PictureKind.entries + null
    private val tokens = migasol.tokens

    private fun withSystems(
        count: Int,
        kind: PictureKind?,
        round: Int,
        systems: List<SystemSpec> = systemSpecs,
        cutOut: Boolean = true
    ) = conceptsFor(count, kind, tokens, round, TypeSet.entries, systems, cutOut)

    @Test
    fun `with no systems the output is the plain concepts, whatever the kind, the round and the count`() {
        for (kind in kinds)
            for (round in 0..5)
                for (count in 1..3) {
                    val plain = conceptsFor(count, kind, tokens, round)
                    assertEquals(
                        plain,
                        conceptsFor(count, kind, tokens, round, TypeSet.entries, emptyList()),
                        "$kind $round $count"
                    )
                    assertTrue(plain.all { it.system == null }, "$kind $round $count")
                }
    }

    @Test
    fun `a candidate with no system is the plain concept exactly, and one with a system keeps its family, its position and its brief`() {
        for (kind in kinds)
            for (round in 0..5)
                for (count in 1..4) {
                    val plain = conceptsFor(count, kind, tokens, round)
                    val laid = withSystems(count, kind, round)
                    assertEquals(plain.size, laid.size)

                    for ((p, l) in plain.zip(laid)) {
                        if (l.system == null) {
                            assertEquals(p, l, "$kind $round $count")
                            continue
                        }

                        assertEquals(p.family, l.family)
                        assertEquals(p.brief, l.brief, "the brief is the family's and the position's")
                        assertEquals(l.system + "-" + p.id.substringAfterLast('-'), l.id, "the system and the position")
                        val spec = systemSpecs.single { it.id == l.system }
                        assertEquals(spec.family, l.family)
                        assertEquals(spec.wordsOn, l.wordsOn)
                        assertEquals(if (spec.wordsOn == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT, l.button)
                        assertEquals(spec.motif, l.motif)
                        assertEquals(spec.ground, l.ground)
                        assertEquals(spec.typeSet, l.typeSet)
                    }
                }
    }

    @Test
    fun `the diagonal candidate alternates between the two diagonal systems from one request to the next`() {
        for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT, PictureKind.PACK_SHOT))
            for (count in 1..3) {
                // The rounds whose candidates hold the diagonal family.
                val systems = (0..11).flatMap { round -> withSystems(count, kind, round)
                    .filter { it.family == PlanType.DIAGONAL }
                    .map { it.system } }
                assertTrue(systems.size >= 3, "$kind $count: the diagonal comes round more than once")
                assertEquals("red-geometric", systems.first(), "$kind $count: the first diagonal candidate has the first system")
                systems.zipWithNext().forEach { (a, b) -> assertTrue(a != b && a != null && b != null, "$kind $count: $systems") }
            }

        // A campaign with no photograph is offered the script system only, so it is the one every time.
        for (kind in listOf(null)) {
            val systems = (0..11).flatMap { round -> withSystems(3, kind, round)
                .filter { it.family == PlanType.DIAGONAL }
                .map { it.system } }
            assertTrue(systems.isNotEmpty() && systems.all { it == "flash-script" }, "$kind: $systems")
        }
    }

    @Test
    fun `no request carries one system twice, even when it asks for more candidates than there are families`() {
        for (kind in kinds) for (round in 0..11) for (count in 1..8) {
            val ids = withSystems(count, kind, round).mapNotNull { it.system }
            assertEquals(ids.distinct(), ids, "$kind $round $count")
            val one = withSystems(count, kind, round, systemSpecs.take(1)).mapNotNull { it.system }
            assertTrue(one.size <= 1, "$kind $round $count with one system on file: $one")
        }
        // The positive control: a request of eight candidates holds the diagonal family twice, and both systems are
        // carried.
        assertEquals(
            listOf("tinted-field", "red-geometric", "calm-round", "flash-script"),
            withSystems(8, PictureKind.SCENE, 0).mapNotNull { it.system }
        )
    }

    @Test
    fun `a campaign with one uncut photograph is carried only the system that keeps off the product, and one with its product as a cut-out over a backdrop is carried them all`() {
        for (kind in listOf(PictureKind.SCENE, PictureKind.PACK_SHOT)) {
            val systems = withSystems(8, kind, 0, cutOut = false).mapNotNull { it.system }
            assertEquals(listOf("flash-script"), systems.distinct(), "$kind from one uncut photograph")
            assertEquals(
                withSystems(8, kind, 0, cutOut = false),
                conceptsFor(8, kind, tokens, 0, TypeSet.entries, systemSpecs),
                "$kind: the default is one uncut photograph, which the facts of a plain photograph say"
            )
        }

        assertEquals(
            withSystems(8, PictureKind.PRODUCT, 0, cutOut = true),
            conceptsFor(8, PictureKind.PRODUCT, tokens, 0, TypeSet.entries, systemSpecs),
            "the picture facts of a product on its own backdrop say it is a cut-out"
        )
    }

    @Test
    fun `a pack shot carries the red system when its trial cleared it, and its stance asks for no tone, while with no trial only the script system is carried`() {
        val cleared = setOf("red-geometric", "flash-script", "calm-round")
        val tried = (0..11).flatMap { round ->
            conceptsFor(3, PictureKind.PACK_SHOT, tokens, round, TypeSet.entries, systemSpecs, cutOut = false, cleared = cleared)
        }
        val untried = (0..11).flatMap { round ->
            conceptsFor(3, PictureKind.PACK_SHOT, tokens, round, TypeSet.entries, systemSpecs, cutOut = false)
        }

        assertEquals(setOf("red-geometric", "flash-script", "calm-round"), tried.mapNotNull { it.system }.toSet())
        assertEquals(setOf("flash-script"), untried.mapNotNull { it.system }.toSet())
        for (concept in tried.filter { it.system != null }) assertEquals(PictureTone.NONE, concept.stance?.tone, concept.id)
        assertEquals(
            PictureTone.DEEP,
            systemSpecs.single { it.id == "red-geometric" }.tone,
            "the premise: the red system's own plan has a deep tone, which the stance drops"
        )
    }

    @Test
    fun `the tone a system is checked for is the stance's, so a pack shot's red system passes with an untoned picture and a scene's red system does not`() {
        val red = systemSpecs.single { it.id == "red-geometric" }
        val untoned = red.plan.copy(
            layouts = PlanLayouts(
                skyscraper = red.plan.layouts.skyscraper.untoned(),
                tall = red.plan.layouts.tall.untoned(),
                portrait = red.plan.layouts.portrait.untoned(),
                square = red.plan.layouts.square.untoned(),
                landscape = red.plan.layouts.landscape.untoned()
            )
        )
        val onPack = conceptsFor(8, PictureKind.PACK_SHOT, tokens, 0, TypeSet.entries, systemSpecs, cutOut = false, cleared = setOf("red-geometric"))
            .single { it.system == "red-geometric" }
        val onScene = conceptsFor(8, PictureKind.SCENE, tokens, 0, TypeSet.entries, systemSpecs, cutOut = true)
            .single { it.system == "red-geometric" }

        assertEquals(emptyList(), systemProblems(untoned, onPack), "no tone is asked of a pack shot's photograph")
        assertTrue(systemProblems(untoned, onScene).single().contains("the photograph tone"), "a scene's red system keeps the tone of its plan")
        assertEquals(emptyList(), systemProblems(red.plan, onScene))
    }

    private fun ShapeLayout.untoned(): ShapeLayout = copy(picture = picture?.copy(tone = PictureTone.NONE))

    @Test
    fun `a system can sit on the first candidate`() {
        // A product on its own backdrop takes arch, diagonal, orbit, fullbleed: in the second request of one candidate
        // the first (and only) candidate is the diagonal.
        val first = withSystems(1, PictureKind.PRODUCT, 1).single()
        assertEquals(PlanType.DIAGONAL, first.family)
        assertNotNull(first.system)
        assertEquals("Layout 1 is the ${first.system} system on a diagonal design with the words on ${first.wordsOn.name.lowercase()}.", first.startedSentence(1))
        // And a scene, whose first family is the full-bleed, has the tinted system on its first and the red one on its
        // second.
        assertEquals("tinted-field", withSystems(3, PictureKind.SCENE, 0)[0].system)
        assertEquals("red-geometric", withSystems(3, PictureKind.SCENE, 0)[1].system)
        // A pack shot's first candidate is the arch, which no system holds.
        assertNull(withSystems(3, PictureKind.PACK_SHOT, 0)[0].system)
    }

    @Test
    fun `a candidate with a system has the system's plan as its worked example, and one without keeps the family's`() {
        for (kind in kinds)
            for (round in 0..3)
                for (concept in withSystems(3, kind, round)) {
                    val example = checkNotNull(workedExampleFor(concept))

                    if (concept.system == null) {
                        assertEquals(workedExampleFor(concept.copy(system = null))!!.kind, example.kind)
                        assertNotEquals(ExampleKind.SYSTEM_DESIGN, example.kind)
                    } else {
                        assertEquals(ExampleKind.SYSTEM_DESIGN, example.kind)
                        assertEquals(systemPlan(concept.system), example.plan)
                        assertEquals(example.plan, workedPlanFor(concept))
                    }
                }
    }
}
