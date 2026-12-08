package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.FillRole
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.groundPreference
import io.github.clacy44.creative.pipeline.template.plan.groundsOfFamily
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.motifPreference
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.startedSentence
import io.github.clacy44.creative.pipeline.template.plan.textureMotifs
import io.github.clacy44.creative.pipeline.template.plan.typeSetOfMotif
import io.github.clacy44.creative.pipeline.template.plan.typeSetPreference
import io.github.clacy44.creative.pipeline.template.plan.wordsOnPreference
import io.github.clacy44.creative.pipeline.template.plan.workedPlanFor
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PlanConceptTest {
    private fun families(kind: PictureKind?, count: Int = 4) = conceptsFor(count, kind, migasol.tokens).map { planTypeWord(it.family) to it.wordsOn }

    @Test
    fun `a pack shot gives arch on surface, diagonal on primary and orbit on accent`() {
        assertEquals(
            listOf("arch" to Role.SURFACE, "diagonal" to Role.PRIMARY, "orbit" to Role.ACCENT),
            families(PictureKind.PACK_SHOT, 3)
        )
    }

    @Test
    fun `a scene gives fullbleed on primary, diagonal on accent, arch on surface, because ink has the hex of primary in this brand and is skipped`() {
        assertEquals(
            migasol.tokens.colors.getValue("primary"),
            migasol.tokens.colors.getValue("ink"),
            "the premise: MigaSol's ink and primary are one color"
        )
        assertEquals(
            listOf("fullbleed" to Role.PRIMARY, "diagonal" to Role.ACCENT, "arch" to Role.SURFACE),
            families(PictureKind.SCENE, 3)
        )
    }

    @Test
    fun `with no photograph the order is arch, diagonal, fullbleed, orbit`() {
        assertEquals(listOf("arch", "diagonal", "fullbleed", "orbit"), families(null).map { it.first })
    }

    @Test
    fun `the concepts of one request take three different families and three different grounds`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) {
            val concepts = conceptsFor(3, kind, migasol.tokens)
            assertEquals(3, concepts.map { it.family }.toSet().size, kind.toString())
            val grounds = concepts.map { migasol.tokens.colors.getValue(it.wordsOn.name.lowercase()) }
            assertEquals(3, grounds.toSet().size, "$kind: each candidate's words sit on a color of their own")
        }
    }

    @Test
    fun `a product on its own backdrop is given a fullbleed design only on the tinted ground, the other families keep the windowed and flat grounds, and round 0 is arch, diagonal and orbit`() {
        for (brand in listOf(migasol, larkwell)) for (round in 0..3) {
            val concepts = conceptsFor(3, PictureKind.PRODUCT, brand.tokens, round)
            val where = "${brand.tokens.colors} round $round: ${concepts.map { line(it) }}"
            for (concept in concepts) {
                if (concept.family == PlanType.FULLBLEED) assertEquals(PlanGround.TINTED, concept.ground, where)
                else assertTrue(concept.ground == PlanGround.WINDOWED || concept.ground == PlanGround.FLAT, where)
            }
            if (round == 0) assertEquals(
                listOf(PlanType.ARCH, PlanType.DIAGONAL, PlanType.ORBIT),
                concepts.map { it.family },
                where
            )
            if (round == 1) assertEquals(PlanType.FULLBLEED, concepts.first().family, where)
        }
    }

    @Test
    fun `a concept has the id of its family and its position, the sentences of both, and a button that differs from the color under the words`() {
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens)
        assertEquals(listOf("arch-1", "diagonal-2", "orbit-3"), concepts.map { it.id })
        assertTrue(concepts[0].brief.startsWith("A light page; the photograph stands whole in a tall arch window"), concepts[0].brief)
        assertTrue(concepts[0].brief.endsWith("Picture on the right in square and landscape, above the words in tall, portrait and skyscraper."), concepts[0].brief)
        assertTrue(concepts[1].brief.endsWith("Picture on the left in square and landscape, below the words in tall and portrait."), concepts[1].brief)
        assertTrue(concepts[2].brief.endsWith("Picture large and central: the upper two thirds in square, tall and portrait, the right two thirds in landscape."), concepts[2].brief)
        assertEquals(listOf(FillRole.ACCENT, FillRole.ACCENT, FillRole.PRIMARY), concepts.map { it.button }, "accent, or primary when the words sit on accent")
    }

    @Test
    fun `a brand whose colors are all alike still gives each candidate a family, and each takes its family's first ground`() {
        val onecolor = BrandTokens(
            mapOf(
                "primary" to Color.BLACK,
                "secondary" to Color.BLACK,
                "accent" to Color.BLACK,
                "surface" to Color.BLACK,
                "ink" to Color.BLACK
            ),
            migasol.tokens.display,
            migasol.tokens.text,
            migasol.tokens.logos,
            migasol.tokens.logoAspects,
            migasol.tokens.revision
        )
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, onecolor)
        assertEquals(3, concepts.size)
        assertEquals(
            listOf(Role.SURFACE, Role.PRIMARY, Role.SURFACE),
            concepts.map { it.wordsOn },
            "no color is free, so each takes its family's first choice"
        )
    }

    @Test
    fun `more candidates than families go round again, and the position sentence goes round with them`() {
        val six = conceptsFor(6, PictureKind.PACK_SHOT, migasol.tokens)
        assertEquals(
            listOf("arch", "diagonal", "orbit", "fullbleed", "arch", "diagonal"),
            six.map { planTypeWord(it.family) }
        )
        assertEquals(
            listOf("arch-1", "diagonal-2", "orbit-3", "fullbleed-1", "arch-2", "diagonal-3"),
            six.map { it.id }
        )
        assertEquals(
            listOf(Role.SURFACE, Role.PRIMARY, Role.ACCENT, Role.PRIMARY),
            six.take(4).map { it.wordsOn },
            "when every ground is taken a candidate takes its family's first choice"
        )
    }

    // The round: a later request of a campaign is given other concepts.

    private fun line(concept: PlanConcept) = "${concept.id} ${concept.wordsOn.name.lowercase()} ${concept.motif?.word} ${concept.ground?.word}"

    private fun rounds(kind: PictureKind?, rounds: IntRange, count: Int = 3) = rounds.map { conceptsFor(count, kind, migasol.tokens, it) }

    @Test
    fun `round 0 is the concepts of a request that names no round`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) {
            for (count in 1..4) assertEquals(
                conceptsFor(count, kind, migasol.tokens),
                conceptsFor(count, kind, migasol.tokens, 0),
                "$kind $count"
            )
        }
    }

    @Test
    fun `a pack shot gives twelve different concepts in rounds 0 to 3, and the three of each round take three different families`() {
        val all = rounds(PictureKind.PACK_SHOT, 0..3)
        assertEquals(12, all.flatten().map { it.id }.toSet().size, all.map { round -> round.map { it.id } }.toString())
        for (round in all) assertEquals(3, round.map { it.family }.toSet().size, round.map { it.id }.toString())
        assertEquals(
            listOf(
                listOf("arch-1", "diagonal-2", "orbit-3"), listOf("fullbleed-1", "arch-2", "diagonal-3"),
                listOf("orbit-1", "fullbleed-2", "arch-3"), listOf("diagonal-1", "orbit-2", "fullbleed-3")
            ),
            all.map { round -> round.map { it.id } }
        )
    }

    @Test
    fun `a pack shot in rounds 0 to 3 gives these colors under the words, motifs and grounds with the MigaSol tokens`() {
        assertEquals(
            listOf(
                listOf("arch-1 surface rounds windowed", "diagonal-2 primary bands split", "orbit-3 accent rays flat"),
                listOf(
                    "fullbleed-1 primary triangles faded",
                    "arch-2 surface print flat",
                    "diagonal-3 accent screen split"
                ),
                listOf("orbit-1 accent rays flat", "fullbleed-2 ink ticket split", "arch-3 surface frames windowed"),
                listOf(
                    "diagonal-1 accent triangles flat",
                    "orbit-2 surface ticket windowed",
                    "fullbleed-3 primary bands split"
                )
            ),
            rounds(PictureKind.PACK_SHOT, 0..3).map { round -> round.map { line(it) } }
        )
    }

    @Test
    fun `a pack shot is never given the tinted ground in rounds 0 to 11, with MigaSol and with Larkwell tokens, and a scene still is`() {
        for (brand in listOf(migasol, larkwell)) for (count in 1..4) for (round in 0..11) {
            val concepts = conceptsFor(count, PictureKind.PACK_SHOT, brand.tokens, round)
            assertTrue(
                concepts.none { it.ground == PlanGround.TINTED },
                "$count candidates, round $round: ${concepts.map { line(it) }}"
            )
            assertEquals(concepts.size, concepts.mapNotNull { it.ground }.size, "every candidate has a ground")
        }
        for (brand in listOf(migasol, larkwell)) {
            val scenes = (0..11).flatMap { conceptsFor(3, PictureKind.SCENE, brand.tokens, it) }
            assertTrue(
                scenes.any { it.ground == PlanGround.TINTED },
                "a scene keeps the tinted ground: ${scenes.map { line(it) }}"
            )
        }
    }

    @Test
    fun `in rounds 0 to 3 every candidate's color under the words is a role of its own family's list, and no two candidates of one request share a color`() {
        for (brand in listOf(migasol, larkwell)) for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT)) for (round in 0..3) {
            val concepts = conceptsFor(3, kind, brand.tokens, round)
            val where = "${brand.tokens.colors} $kind round $round: ${concepts.map { line(it) }}"
            for (concept in concepts) assertTrue(concept.wordsOn in wordsOnPreference.getValue(concept.family), where)
            val colors = concepts.map { brand.tokens.colors.getValue(it.wordsOn.name.lowercase()) }
            assertEquals(3, colors.toSet().size, where)
        }
    }

    @Test
    fun `the second time a family comes round it takes the next color under its words, the next motif and the next ground of its preferences`() {
        val first = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 0).first { it.family == PlanType.ARCH }
        val again = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 1).first { it.family == PlanType.ARCH }
        // Arch prefers surface, accent, primary (accent first once rotated, but accent is left to the diagonal that
        // follows in this request, so the arch keeps surface); rounds, print, frames, quiet, triangles, ticket, rays,
        // screen, bands; windowed, flat, split, tinted, faded.
        assertEquals(
            Triple(Role.SURFACE, PlanMotif.ROUNDS, PlanGround.WINDOWED),
            Triple(first.wordsOn, first.motif, first.ground)
        )
        assertEquals(
            Triple(Role.SURFACE, PlanMotif.PRINT, PlanGround.FLAT),
            Triple(again.wordsOn, again.motif, again.ground)
        )
        assertEquals(motifPreference.getValue(PlanType.ARCH)[1], again.motif)
        assertEquals(groundPreference.getValue(PlanType.ARCH)[1], again.ground)
        assertEquals("arch-2", again.id, "and the position sentence is the next one")
        assertEquals(FillRole.ACCENT, again.button, "the button follows the color under the words")
    }

    @Test
    fun `a campaign with no photograph keeps the flat ground in every round, and gives a full-bleed candidate none, because its photograph covers most of the page`() {
        for (concepts in rounds(null, 0..7)) {
            assertEquals(
                concepts.map { if (it.family == PlanType.FULLBLEED) null else PlanGround.FLAT }, concepts.map { it.ground },
                concepts.map { it.id }.toString()
            )
        }
    }

    @Test
    fun `a brand whose primary and ink are one hex gives no two candidates of one request the same color under the words, in every kind of photograph and every round`() {
        assertEquals(
            migasol.tokens.colors.getValue("primary"),
            migasol.tokens.colors.getValue("ink"),
            "the premise: MigaSol's ink and primary are one color"
        )
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) {
            for (count in 2..3) for (round in 0..11) {
                val concepts = conceptsFor(count, kind, migasol.tokens, round)
                val colors = concepts.map { migasol.tokens.colors.getValue(it.wordsOn.name.lowercase()) }
                assertEquals(
                    count,
                    colors.toSet().size,
                    "$kind, $count candidates, round $round: ${concepts.map { line(it) }}"
                )
                assertEquals(
                    count,
                    concepts.map { it.motif }.toSet().size,
                    "$kind, $count candidates, round $round: one motif each"
                )
            }
        }
    }

    @Test
    fun `a brand whose colors are all alike still gives each candidate of a later round a family, and each takes the first choice of its family's rotated list when none is free`() {
        val onecolor = BrandTokens(
            mapOf(
                "primary" to Color.BLACK,
                "secondary" to Color.BLACK,
                "accent" to Color.BLACK,
                "surface" to Color.BLACK,
                "ink" to Color.BLACK
            ),
            migasol.tokens.display,
            migasol.tokens.text,
            migasol.tokens.logos,
            migasol.tokens.logoAspects,
            migasol.tokens.revision
        )
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, onecolor, 1)
        assertEquals(listOf("fullbleed", "arch", "diagonal"), concepts.map { planTypeWord(it.family) })
        assertEquals(
            listOf(Role.PRIMARY, Role.ACCENT, Role.INK),
            concepts.map { it.wordsOn },
            "the first takes its first choice, and for the others no color is free"
        )
    }

    @Test
    fun `a large round gives three valid concepts, and the same ones every time`() {
        val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 1000)
        assertEquals(3, concepts.size)
        assertEquals(3, concepts.map { it.family }.toSet().size)
        assertEquals(3, concepts.map { it.id }.toSet().size)
        assertEquals(3, concepts.map { migasol.tokens.colors.getValue(it.wordsOn.name.lowercase()) }.toSet().size)
        assertTrue(concepts.all { it.motif != null && it.ground != null && it.brief.isNotBlank() })
        assertEquals(concepts, conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 1000))
        assertEquals(listOf("arch-1", "diagonal-2", "orbit-3"), concepts.map { it.id }, "3000 candidates have gone by: the families are where round 0 had them, and the position sentences with them")
    }

    @Test
    fun `the next round never gives a candidate the family that the candidate with the same number had in the round before, for any kind of photograph, any count and 12 rounds`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) for (count in 1..4) {
            val all = (0..11).map { conceptsFor(count, kind, migasol.tokens, it) }
            for ((round, concepts) in all.drop(1).withIndex()) for (slot in 0 until count) {
                assertNotEquals(all[round][slot].family, concepts[slot].family, "$kind, $count candidates: candidate ${slot + 1} of round ${round + 1} has the family of round $round")
            }
        }
    }

    @Test
    fun `three candidates of a round differ in family, in position, in motif and in ground, in every round of 12, for a pack shot and a scene`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE)) for (round in 0..11) {
            val concepts = conceptsFor(3, kind, migasol.tokens, round)
            val where = "$kind round $round: " + concepts.map { it.id + "/" + it.motif?.word + "/" + it.ground?.word }
            assertEquals(3, concepts.map { it.family }.toSet().size, where)
            assertEquals(
                3,
                concepts.map { it.brief.substringAfter(". ") }.toSet().size,
                "the three position sentences differ: $where"
            )
            assertEquals(3, concepts.map { it.motif }.toSet().size, where)
            assertEquals(3, concepts.map { it.ground }.toSet().size, where)
        }
    }

    @Test
    fun `a product on its own backdrop has the windowed and flat grounds to give, and the tinted one to a fullbleed candidate, so three candidates differ in family and motif and a round with no fullbleed takes both of the first two`() {
        for (round in 0..11) {
            val concepts = conceptsFor(3, PictureKind.PRODUCT, migasol.tokens, round)
            val where = "round $round: " + concepts.map { it.id + "/" + it.motif?.word + "/" + it.ground?.word }
            assertEquals(3, concepts.map { it.family }.toSet().size, where)
            assertEquals(3, concepts.map { it.motif }.toSet().size, where)
            val grounds = concepts.map { it.ground }.toSet()
            if (concepts.any { it.family == PlanType.FULLBLEED }) assertTrue(PlanGround.TINTED in grounds, where)
            else assertEquals(setOf(PlanGround.WINDOWED, PlanGround.FLAT), grounds, where)
        }
    }

    @Test
    fun `every ground a candidate is given is one of its family's grounds, and the large grounds are never given to the families that draw a window`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) for (count in 1..4) for (round in 0..11) {
            for (concept in conceptsFor(count, kind, migasol.tokens, round)) {
                val ground = concept.ground ?: continue
                assertTrue(
                    ground in groundsOfFamily.getValue(concept.family),
                    "$kind round $round ${concept.id} is given the ${ground.word} ground"
                )
            }
        }
        for (family in listOf(PlanType.ARCH, PlanType.ORBIT)) assertTrue(groundsOfFamily.getValue(family).none { it == PlanGround.TINTED || it == PlanGround.FADED || it == PlanGround.SPLIT }, family.name)
    }

    @Test
    fun `a round that is not a number of earlier jobs is refused`() {
        assertFailsWith<IllegalArgumentException> { conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, -1) }
    }

    // The enforcement.

    private val arch = conceptsFor(1, PictureKind.PACK_SHOT, migasol.tokens).single()

    private fun goodArch(): LayoutPlan = (decodePlan(recordedGood("good-arch-golden")) as PlanOk).value

    private fun recordedGood(name: String): String {
        val reply = (object {}.javaClass.getResourceAsStream("/layout-answers/$name.json") ?: error("no recorded answer $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }
        val step = Json.parseToJsonElement(reply).jsonObject.getValue("steps").jsonArray.first().jsonObject
        return step.getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
    }

    @Test
    fun `a plan of the family with the words on the right color in all five shapes has no concept problem`() {
        assertEquals(emptyList(), conceptProblems(goodArch(), arch))
    }

    @Test
    fun `a plan of another family is told the family it must write`() {
        val problems = conceptProblems(goodArch().copy(type = PlanType.ORBIT), arch)
        assertEquals(
            listOf("type: is \"orbit\"; this candidate's family is \"arch\"; write \"type\": \"arch\""),
            problems
        )
    }

    @Test
    fun `a shape whose words sit on another color is named with the color it has and the color it must have`() {
        val plan = goodArch()
        val recolored = plan.copy(
            layouts = plan.layouts.copy(
                square = plan.layouts.square.copy(background = Role.PRIMARY, panels = emptyList(), picture = null)
            )
        )
        assertEquals(
            listOf("square text area: the words sit on primary; in this candidate they sit on surface"),
            conceptProblems(recolored, arch)
        )
    }

    @Test
    fun `every one of the five shapes is checked, and a plan that is wrong in all of them says so five times`() {
        val plan = goodArch()
        val all = plan.copy(layouts = PlanLayouts(
            plan.layouts.skyscraper.recolor(),
            plan.layouts.tall.recolor(),
            plan.layouts.portrait.recolor(),
            plan.layouts.square.recolor(),
            plan.layouts.landscape.recolor()
        ))
        assertEquals(planShapes.map { "${it.name.lowercase()} text area: the words sit on accent; in this candidate they sit on surface" }, conceptProblems(all, arch))
        assertNotEquals(emptyList(), conceptProblems(all.copy(type = PlanType.DIAGONAL), arch).filter { it.startsWith("type:") })
    }

    private fun ShapeLayout.recolor() = copy(background = Role.ACCENT, panels = emptyList(), picture = null)

    @Test
    fun `the studio's own design of each family is the worked example of its concept, and each passes the written rules`() {
        for (concept in conceptsFor(4, PictureKind.PACK_SHOT, migasol.tokens)) {
            val plan = workedPlanFor(concept) ?: error(concept.id)
            assertEquals(planTypeWord(concept.family), planTypeWord(plan.type))
            assertEquals(emptyList(), checkPlan(plan), concept.id)
        }
        assertFalse(conceptsFor(1, null, migasol.tokens).isEmpty())
    }

    @Test
    fun `the sentence that tells a candidate is asked for has the right article for its family`() {
        val pack = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens).mapIndexed { i, concept -> concept.startedSentence(i + 1) }
        assertEquals(
            listOf(
                "Layout 1 is an arch design with the words on surface.",
                "Layout 2 is a diagonal design with the words on primary.",
                "Layout 3 is an orbit design with the words on accent."
            ),
            pack
        )
        assertEquals(
            "Layout 1 is a fullbleed design with the words on primary.",
            conceptsFor(1, PictureKind.SCENE, migasol.tokens).single().startedSentence(1)
        )
    }

    // The type set: each candidate of a round is given one, from its motif's preference and from the sets that fit the
    // campaign.

    private val fourSets = TypeSet.entries - TypeSet.CLASSIC

    private fun setsOf(concepts: List<PlanConcept>) = concepts.map { it.typeSet }

    @Test
    fun `each motif asks first for its own type set, and the sets of a request of three are three different ones, in the order of the motifs`() {
        assertEquals(
            mapOf(
                PlanMotif.SCREEN to TypeSet.POSTER,
                PlanMotif.BANDS to TypeSet.POSTER,
                PlanMotif.PRINT to TypeSet.EDITORIAL,
                PlanMotif.FRAMES to TypeSet.EDITORIAL,
                PlanMotif.QUIET to TypeSet.EDITORIAL,
                PlanMotif.RAYS to TypeSet.KICKER,
                PlanMotif.TRIANGLES to TypeSet.KICKER,
                PlanMotif.TICKET to TypeSet.CAPS,
                PlanMotif.ROUNDS to TypeSet.CAPS
            ),
            typeSetOfMotif
        )
        for (motif in PlanMotif.entries) {
            val preference = typeSetPreference(motif, 0)
            assertEquals(typeSetOfMotif.getValue(motif), preference.first(), motif.name)
            assertEquals(TypeSet.CLASSIC, preference.last(), "classic comes last: ${motif.name}")
            // A concept is never given script: only the model, or a request that offers it alone, chooses it.
            assertEquals(TypeSet.entries.toSet() - TypeSet.SCRIPT, preference.toSet(), motif.name)
        }
        // Round 0 of a pack shot: the arch's rounds ask for caps, the diagonal's bands for poster, the orbit's rays for
        // kicker.
        assertEquals(
            listOf(TypeSet.CAPS, TypeSet.POSTER, TypeSet.KICKER),
            setsOf(conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens))
        )
    }

    @Test
    fun `three candidates of a round have three different type sets whenever three fit, in every round of 40, for every kind of photograph`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) for (round in 0..39) {
            for (offered in listOf(TypeSet.entries, fourSets, fourSets.take(3), listOf(TypeSet.CLASSIC, TypeSet.CAPS, TypeSet.KICKER))) {
                val concepts = conceptsFor(3, kind, migasol.tokens, round, offered)
                assertEquals(
                    3,
                    setsOf(concepts).toSet().size,
                    "$kind round $round offered $offered: ${setsOf(concepts)}"
                )
                assertTrue(
                    setsOf(concepts).all { it in offered },
                    "$kind round $round offered $offered: ${setsOf(concepts)}"
                )
            }
        }
    }

    @Test
    fun `consecutive rounds differ, so no candidate has the type set that the candidate with its number had in the round before, for 40 rounds, when four or more sets fit`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) for (count in 2..3) for (offered in listOf(TypeSet.entries, fourSets)) {
            val all = (0..39).map { conceptsFor(count, kind, migasol.tokens, it, offered) }
            for ((round, concepts) in all.drop(1).withIndex()) {
                assertNotEquals(
                    setsOf(all[round]),
                    setsOf(concepts),
                    "$kind $count candidates: round ${round + 1} has the type sets of round $round"
                )
                for (slot in 0 until count) assertNotEquals(
                    all[round][slot].typeSet,
                    concepts[slot].typeSet,
                    "$kind $count candidates: candidate ${slot + 1} of round ${round + 1} has the set of round $round"
                )
            }
        }
    }

    @Test
    fun `one offered set is given to every candidate of every round, and a campaign for which none is offered gets classic`() {
        for (set in TypeSet.entries) for (round in 0..7) {
            val concepts = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, round, listOf(set))
            assertEquals(listOf(set, set, set), setsOf(concepts), "$set round $round")
        }
        assertEquals(
            listOf(TypeSet.CLASSIC, TypeSet.CLASSIC, TypeSet.CLASSIC),
            setsOf(conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 0, emptyList()))
        )
        assertEquals(
            listOf(TypeSet.CAPS, TypeSet.CAPS),
            setsOf(conceptsFor(2, null, migasol.tokens, 3, listOf(TypeSet.CAPS)))
        )
    }

    @Test
    fun `classic is given only when no other offered set is left, and the type set changes nothing else of a concept`() {
        for (round in 0..11) assertTrue(
            conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, round).none { it.typeSet == TypeSet.CLASSIC },
            "round $round"
        )
        val twoLeft = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 0, listOf(TypeSet.CLASSIC, TypeSet.CAPS))
        assertEquals(setOf(TypeSet.CLASSIC, TypeSet.CAPS), setsOf(twoLeft).toSet())
        val plain = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 2)
        assertEquals(plain.map { it.copy(typeSet = TypeSet.CLASSIC) }, conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 2, listOf(TypeSet.CLASSIC)))
        assertEquals(plain.map { it.copy(typeSet = TypeSet.CLASSIC) }, conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens, 2, fourSets).map { it.copy(typeSet = TypeSet.CLASSIC) })
    }

    @Test
    fun `every round of three offers a motif of texture marks, for every kind of photograph and 60 rounds, and a round of fewer keeps what its families prefer`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)) for (round in 0..59) {
            val concepts = conceptsFor(3, kind, migasol.tokens, round)
            assertTrue(concepts.any { it.motif in textureMotifs }, "$kind round $round: ${concepts.map { line(it) }}")
            assertEquals(3, concepts.map { it.motif }.toSet().size, "$kind round $round")
        }
        assertEquals(PlanMotif.ROUNDS, conceptsFor(1, PictureKind.PACK_SHOT, migasol.tokens).single().motif)
        assertEquals(
            listOf(PlanMotif.ROUNDS, PlanMotif.BANDS),
            conceptsFor(2, PictureKind.PACK_SHOT, migasol.tokens).map { it.motif }
        )
        // Scene, round 0: the full-bleed's triangles, the diagonal's bands and then, the round having no texture, the
        // arch's first texture motif: print.
        assertEquals(
            listOf(PlanMotif.TRIANGLES, PlanMotif.BANDS, PlanMotif.PRINT),
            conceptsFor(3, PictureKind.SCENE, migasol.tokens).map { it.motif }
        )
    }

    @Test
    fun `the type sets of a pack shot in rounds 0 to 3 are these, with the MigaSol tokens`() {
        assertEquals(
            listOf(
                listOf(TypeSet.CAPS, TypeSet.POSTER, TypeSet.KICKER),
                listOf(TypeSet.EDITORIAL, TypeSet.KICKER, TypeSet.CAPS),
                listOf(TypeSet.POSTER, TypeSet.EDITORIAL, TypeSet.KICKER),
                listOf(TypeSet.CAPS, TypeSet.KICKER, TypeSet.EDITORIAL)
            ),
            rounds(PictureKind.PACK_SHOT, 0..3).map { round -> setsOf(round) }
        )
    }
}
