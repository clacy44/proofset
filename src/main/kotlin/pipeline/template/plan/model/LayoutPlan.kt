package io.github.clacy44.creative.pipeline.template.plan.model

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A layout plan: what a model answers instead of a template. Every value is a fixed word or a small whole number; there
 * are no lengths, no fonts and no hex colors. Positions are in twelfths of the artboard ([Area]). `PlanCompiler.kt`
 * turns an accepted plan into a template. Read strictly (PlanDecode.kt): an unknown key, a missing key (except
 * headlineAccent, typeSet, banners, angle, direction and storyRows), a number with a fraction or a word outside the lists
 * below is an error. The keys direction and storyRows are known only to a stored plan (PlanForm.kt); a model's plain answer
 * does not carry them.
 */
@Serializable
data class LayoutPlan(
    val name: String, // 3 to 32 characters, PlanRules.kt
    val idea: String, // 0 to 120 characters: one line on the composition
    val type: PlanType, // supplies type sizes, logo and badge sizes and the wide and strip layouts
    val layouts: PlanLayouts,
    val headlineAccent: HeadlineAccent = HeadlineAccent.NONE, // may be left out: reads as none (PlanStrict.kt)
    // may be left out: reads as classic, and classic is never written, so a stored plan keeps its digest
    val typeSet: TypeSet = TypeSet.CLASSIC,
    // may be left out: the family's own wide and strip layouts, and null is never written
    val banners: PlanBanners? = null,
    // may be left out: the angle of every slanted edge, 18 degrees, which is never written, so a stored plan keeps its
    // digest
    val angle: Int = DIAGONAL_DEGREES,
    // may be left out: the art direction the plan was expanded from, and null is never written
    val direction: ArtDirection? = null,
    // may be left out: the rows the story's photograph takes (PlanStory.kt), and null, which is never written, derives them from
    // the tall layout as it always has, and 0, which says that the story is not derived and follows the square's layout in its own
    // frame; only a stored plan carries it, a model's plain answer does not (PlanForm.kt)
    val storyRows: Int? = null,
    // may be left out: true says that the story lays its photograph at the foot of the frame, across the band the apps cover, where
    // a plan whose tall photograph is across the top would otherwise lay it at the top (PlanStory.kt, the fit of the story's rows
    // decides); false, which is never written, lays it where the tall layout has it; only a stored plan carries it (PlanForm.kt)
    val storyAtFoot: Boolean = false,
    // may be left out: true says that the story lays its photograph across the top of the frame, where a tall photograph at the foot would otherwise lay it at the foot (PlanStory.kt, the fit of the story's
    // rows decides); false, which is never written, lays it where the tall layout has it; never true together with storyAtFoot; only a stored plan carries it (PlanForm.kt)
    val storyAtTop: Boolean = false,
    // may be left out: the focus and zoom the story's photograph is drawn at, where they are not the tall layout's own (PlanStory.kt, the fit
    // of the story's rows writes it for a single photograph whose product must stand in the safe part of the foot window); null, which is
    // never written, draws the story with the tall layout's crop; only a stored plan carries it (PlanForm.kt)
    val storyCrop: StoryCrop? = null,
    // may be left out: the scale the story draws its logo's box at, in both dimensions, where it is not the tall layout's own (0.8 is one size smaller: the story's law
    // chose it so that the logo and its plate cover no product, PlanStory.kt); null, which is never written, draws the logo as the tall layout does; only a stored plan carries it (PlanForm.kt)
    val storyLogoScale: Double? = null,
    // may be left out: the exact anchors of the classes whose full photograph the studio placed so that the product stands clear of the scrim (FullPlacement.kt); null, which is never
    // written, draws every class with its named focus; only a stored plan carries it (PlanForm.kt)
    val pictureAnchors: PictureAnchors? = null
)

/** The four built-in families a plan builds on. */
@Serializable
enum class PlanType {
    @SerialName("diagonal") DIAGONAL,
    @SerialName("orbit") ORBIT,
    @SerialName("arch") ARCH,
    @SerialName("fullbleed") FULLBLEED
}

/**
 * The five shapes a plan lays out, and optionally the wide and the strip: when [wide] or [strip] is null, which is never
 * written, that shape follows the family (PlanBanner.kt) as it always has.
 */
@Serializable
data class PlanLayouts(
    val skyscraper: ShapeLayout,
    val tall: ShapeLayout,
    val portrait: ShapeLayout,
    val square: ShapeLayout,
    val landscape: ShapeLayout,
    val wide: ShapeLayout? = null,
    val strip: ShapeLayout? = null
) {

    operator fun get(shape: AspectClass): ShapeLayout? = when (shape) {
        AspectClass.SKYSCRAPER -> skyscraper
        AspectClass.TALL -> tall
        AspectClass.PORTRAIT -> portrait
        AspectClass.SQUARE -> square
        AspectClass.LANDSCAPE -> landscape
        AspectClass.WIDE -> wide
        AspectClass.STRIP -> strip
    }
}

/** The shapes a plan writes, in the order its sentences name them. */
val planShapes: List<AspectClass> = listOf(
    AspectClass.SKYSCRAPER,
    AspectClass.TALL,
    AspectClass.PORTRAIT,
    AspectClass.SQUARE,
    AspectClass.LANDSCAPE
)

/**
 * The shapes [plan] writes: the five of [planShapes], then the wide and the strip when it writes them, in that order.
 */
fun writtenShapes(plan: LayoutPlan): List<AspectClass> = planShapes + listOfNotNull(
    AspectClass.WIDE.takeIf { plan.layouts.wide != null },
    AspectClass.STRIP.takeIf { plan.layouts.strip != null }
)

/**
 * One shape of a plan: where everything goes. A [seam] sets the edge of the picture window apart from the ground, and its
 * [riders] (0 to 3) ride it; both are drawn from the window's final box when the layout is built (SeamRules.kt for what
 * a shape may say). A null seam and no riders, which are never written, are a shape as it always was.
 */
@Serializable
data class ShapeLayout(
    val background: Role,
    val panels: List<Panel>, // 0 to MAX_PANELS (6), drawn in this order
    val picture: Picture?,
    val text: TextBlock,
    val button: Button,
    val legal: LegalBlock,
    val logo: PlanLogo,
    val badge: Badge?, // null on every skyscraper, as in the four built-in families
    val seam: Seam? = null,
    val riders: List<Rider> = emptyList()
)

/** A place on the artboard in twelfths: [x] and [w] of its width, [y] and [h] of its height. */
@Serializable
data class Area(
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int
)

/** The colors of a brand kit a plan may name; the brand decides what they look like. */
@Serializable
enum class Role {
    @SerialName("primary") PRIMARY,
    @SerialName("secondary") SECONDARY,
    @SerialName("accent") ACCENT,
    @SerialName("surface") SURFACE,
    @SerialName("ink") INK
}
