package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.fit.fitSentence
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanPictureNote
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFactSentence
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** The cell of the candidate of the goldens: a diagonal split with bands on a light ground, the photograph at the end, a word in the accent. */
internal val goldenCell = DirectionCell(
    skeleton = Skeleton.SPLIT_DIAGONAL,
    riders = setOf(RiderFamily.BANDS),
    ground = GroundClass.LIGHT,
    position = PhotoPosition(LineEnd.END, UprightSide.TOP),
    contrast = TypeContrast.WORD
)

/** The facts of a pack shot of the first product: a box of pancake mix on a plain white ground. */
internal val packShotFacts = PictureFacts(
    width = 1200,
    height = 1600,
    kind = PictureKind.PACK_SHOT,
    subject = Frac(0.2, 0.1, 0.6, 0.8),
    ground = Color.WHITE
)

/** The note of the pack shot as the direction prompt tells it: the kind of the photograph and the fit, and no window guide. */
internal val packShotNote = PlanPictureNote(
    product = 1,
    attached = 1,
    width = packShotFacts.width,
    height = packShotFacts.height,
    facts = listOfNotNull(pictureFactSentence(packShotFacts), fitSentence(packShotFacts))
)

/** The campaign of MigaSol as the plain request tells it, for candidate [number] of 3. */
internal fun planBrief(
    number: Int = 1,
    direction: String? = null,
    pictures: List<PlanPictureNote> = emptyList(),
    badge: List<String> = emptyList()
) = PlanBrief(
    brandName = "MigaSol",
    voice = "Warm and plain",
    tokens = migasol.tokens,
    message = "Make mornings golden",
    cta = "Find a store",
    eyebrow = "New in Mexico",
    legalRequired = true,
    products = listOf(PlanProduct("Hot Cake Mix", "Classic pancake mix")),
    audience = "Families",
    region = "Mexico",
    languages = listOf("en", "es-MX"),
    formats = builtInFormats(),
    direction = direction,
    number = number,
    of = 3,
    pictures = pictures,
    badge = badge
)

/** A request for the golden candidate: geometric, rich, the cell above, one directed sibling and one plain sibling. */
internal fun directionBrief(
    style: Style? = Style.GEOMETRIC,
    density: Density? = Density.RICH,
    cell: DirectionCell = goldenCell,
    plan: PlanBrief = planBrief(pictures = listOf(packShotNote), direction = "make it feel like sunrise"),
    revises: String? = null
): DirectionBrief {
    val lightRoles = setOf(Role.SURFACE)

    return DirectionBrief(
        plan = plan,
        style = style,
        density = density,
        cell = cell,
        family = PlanType.DIAGONAL,
        offered = listOf(TypeSet.POSTER, TypeSet.CAPS, TypeSet.CLASSIC),
        siblings = listOf(
            directedSiblingLine(2, Style.ORGANIC, DirectionCell(skeleton = Skeleton.SPLIT_ARC, ground = GroundClass.DARK)),
            plainSiblingLine(3, PlanType.ARCH)
        ),
        examples = examplesFor(cell, style, lightRoles),
        revises = revises,
        lightRoles = lightRoles
    )
}

/** The text of a recorded prompt under layout-prompts. */
internal fun recorded(name: String): String =
    (object {}.javaClass.getResourceAsStream("/layout-prompts/$name") ?: error("there is no recorded prompt $name"))
        .use { String(it.readAllBytes(), Charsets.UTF_8) }

/** The setting that records the goldens of the direction prompt again: DIRECTION_PROMPT_WRITE_GOLDEN=1. */
private const val RECORD_SWITCH = "DIRECTION_PROMPT_WRITE_GOLDEN"

/** True when the goldens are being recorded, not checked. */
internal fun recording(): Boolean = System.getenv(RECORD_SWITCH) == "1"

/** Writes [text] as the golden [name] under src/test/resources/layout-prompts. */
internal fun record(name: String, text: String) {
    val path = Path.of("src/test/resources/layout-prompts/$name")
    Files.createDirectories(path.parent)
    Files.write(path, text.toByteArray(Charsets.UTF_8))
}

/** Writes [text] as [name] under build/direction-prompt, whole, for a person to read; it is no golden. */
internal fun readable(name: String, text: String) {
    val path = Path.of("build/direction-prompt/$name")
    Files.createDirectories(path.parent)
    Files.write(path, text.toByteArray(Charsets.UTF_8))
}

/** The SHA-256 of [text] as lower-case hex. */
internal fun sha256(text: String): String = MessageDigest
    .getInstance("SHA-256")
    .digest(text.toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

/** A direction as the studio stores it, for the request of a revision. */
internal const val storedDirection = "{\"name\":\"Red Cut\",\"idea\":\"A deep photograph cut on a steep diagonal.\",\"direction\":{\"seam\":{\"shape\":\"diagonal\",\"lean\":30}}}"
