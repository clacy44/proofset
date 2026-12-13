package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which systems a campaign is offered, by its photograph and the type sets that fit its words (PlanSystem.kt). */
class SystemOfferTest {
    private val red = "red-geometric"
    private val flash = "flash-script"
    private val tinted = "tinted-field"
    private val calm = "calm-round"

    /**
     * What a campaign is offered, by default with its product shown as a cut-out over a backdrop ([cutOut]), the
     * content the systems are designed for, or from one uncut photograph.
     */
    private fun offered(kind: PictureKind?, typeSets: List<TypeSet> = TypeSet.entries, cutOut: Boolean = true) =
        systemsOffered(kind, typeSets, systemSpecs, cutOut).map { it.id }

    @Test
    fun `with every type set, a product shown as a cut-out is offered all four systems, a pack shot as a cut-out the script and the round ones, and a campaign with no photograph the same two`() {
        assertEquals(listOf(red, flash, tinted, calm), offered(PictureKind.PRODUCT))
        assertEquals(listOf(red, flash, tinted, calm), offered(PictureKind.SCENE, cutOut = true))
        assertEquals(
            listOf(red, flash, calm),
            offered(PictureKind.PACK_SHOT, cutOut = true),
            "the tinted system tones the photograph and a pack shot's own photograph is never toned, but the red system is offered with its tone dropped"
        )
        assertEquals(listOf(flash, calm), offered(null), "with no photograph there is nothing to tone or to cover, and the full-bleed family is not among the four")
    }

    @Test
    fun `a system that needs the product free is read from its plan, and is offered only when the product is a cut-out over a backdrop`() {
        assertEquals(
            mapOf(red to true, flash to false, tinted to true, calm to true),
            systemSpecs.associate { it.id to it.needsFreeProduct }
        )
        for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT, PictureKind.PACK_SHOT)) {
            assertEquals(
                listOf(flash),
                offered(kind, cutOut = false),
                "$kind from one uncut photograph: only the system that keeps off the product"
            )
        }
        assertEquals(
            listOf(red, flash, tinted, calm),
            offered(PictureKind.SCENE, cutOut = true),
            "a scene shown as a cut-out"
        )
        assertEquals(
            listOf(red, flash, tinted, calm),
            offered(PictureKind.PRODUCT, cutOut = true),
            "a product on its own backdrop"
        )
        assertEquals(
            listOf(red, flash, calm),
            offered(PictureKind.PACK_SHOT, cutOut = true),
            "a pack shot shown as a cut-out: the tinted system is still not offered for a pack shot, the red one is offered with its tone dropped"
        )
        assertEquals(listOf(flash, calm), offered(null, cutOut = false), "no photograph, no product to keep free")
    }

    @Test
    fun `a system is offered only where its type set is`() {
        val noScript = TypeSet.entries - TypeSet.SCRIPT
        val noCaps = TypeSet.entries - TypeSet.CAPS
        val noKicker = TypeSet.entries - TypeSet.KICKER

        for (kind in PictureKind.entries + null) {
            assertEquals(offered(kind).filter { it != flash }, offered(kind, noScript), "$kind without script")
            assertEquals(offered(kind).filter { it != red && it != calm }, offered(kind, noCaps), "$kind without caps")
            assertEquals(offered(kind).filter { it != tinted }, offered(kind, noKicker), "$kind without kicker")
            assertEquals(emptyList(), offered(kind, listOf(TypeSet.CLASSIC, TypeSet.POSTER)), "$kind with neither")
            assertEquals(emptyList(), offered(kind, emptyList()), "$kind with no set")
        }

        assertEquals(listOf(red, calm), offered(PictureKind.SCENE, listOf(TypeSet.CLASSIC, TypeSet.CAPS)))
        assertEquals(
            listOf(red, flash, calm),
            offered(PictureKind.PACK_SHOT, listOf(TypeSet.CLASSIC, TypeSet.CAPS, TypeSet.SCRIPT))
        )
        assertEquals(
            listOf(red, calm),
            offered(PictureKind.PACK_SHOT, listOf(TypeSet.CLASSIC, TypeSet.CAPS)),
            "a pack shot is never toned: red geometric is offered with its tone dropped, calm round has no tone"
        )
        assertEquals(listOf(tinted), offered(PictureKind.SCENE, listOf(TypeSet.CLASSIC, TypeSet.KICKER)))
        assertEquals(
            emptyList(),
            offered(PictureKind.PACK_SHOT, listOf(TypeSet.KICKER)),
            "tinted field tones the photograph"
        )
    }

    @Test
    fun `a pack shot is offered the systems that its trial cleared, with the tone of red geometric dropped, and no trial leaves it the systems that do not need the product free`() {
        val everySystem = setOf(red, flash, tinted, calm)

        assertEquals(listOf(flash), systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries, systemSpecs, cutOut = false).map { it.id })
        assertEquals(
            listOf(red, flash, calm),
            systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries, systemSpecs, cutOut = false, cleared = everySystem).map { it.id },
            "the tinted system is the tint, and a pack shot is never toned, so a trial cannot clear it"
        )
        assertEquals(
            listOf(red),
            systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries, systemSpecs, cutOut = false, cleared = setOf(red, tinted)).map { it.id }
        )
        assertEquals(
            emptyList(),
            systemsOffered(PictureKind.PACK_SHOT, TypeSet.entries, systemSpecs, cutOut = false, cleared = emptySet()).map { it.id },
            "a trial that clears none offers none, also not the system that keeps off the product by its cells"
        )

        for (kind in listOf(PictureKind.SCENE, PictureKind.PRODUCT, null))
            assertEquals(
                systemsOffered(kind, TypeSet.entries, systemSpecs, cutOut = false).map { it.id },
                systemsOffered(kind, TypeSet.entries, systemSpecs, cutOut = false, cleared = emptySet()).map { it.id },
                "$kind: the trial is made for a pack shot only"
            )
    }

    @Test
    fun `a system of a family the order of the photograph's kind does not hold is not offered, and the order of a campaign with no photograph holds all four`() {
        val base = systemSpecs.first { it.id == flash }
        val fullbleed = SystemSpec(
            "tinted-field",
            base.plan,
            PlanType.FULLBLEED,
            TypeSet.SCRIPT,
            PictureTone.NONE,
            PlanMotif.TRIANGLES,
            null,
            Role.PRIMARY,
            base.devices
        )
        val orbit = SystemSpec(
            "calm-round",
            base.plan,
            PlanType.ORBIT,
            TypeSet.SCRIPT,
            PictureTone.NONE,
            PlanMotif.ROUNDS,
            null,
            Role.SURFACE,
            base.devices
        )
        val specs = listOf(fullbleed, orbit)
        fun ids(kind: PictureKind?) = systemsOffered(kind, TypeSet.entries, specs).map { it.id }
        assertEquals(listOf("tinted-field", "calm-round"), ids(PictureKind.SCENE))
        assertEquals(listOf("tinted-field", "calm-round"), ids(PictureKind.PACK_SHOT))
        assertEquals(
            listOf("tinted-field", "calm-round"),
            ids(PictureKind.PRODUCT),
            "a product on its own backdrop has a full-bleed candidate on the tinted ground"
        )
        assertEquals(listOf("tinted-field", "calm-round"), ids(null))
    }
}
