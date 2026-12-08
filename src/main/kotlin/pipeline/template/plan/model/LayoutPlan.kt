package io.github.clacy44.creative.pipeline.template.plan.model

import io.github.clacy44.creative.pipeline.format.AspectClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A layout plan: what a model answers instead of a template. Every value is a fixed word or a small whole number; there
 * are no lengths, no fonts and no hex colors. Positions are in twelfths of the artboard ([Area]). `PlanCompiler.kt`
 * turns an accepted plan into a template. Read strictly (PlanDecode.kt): an unknown key, a missing key (except
 * headlineAccent and typeSet, which read as none and classic), a number with a fraction or a word outside the lists
 * below is an error.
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
    val banners: PlanBanners? = null
)

/** The four built-in families a plan builds on. */
@Serializable
enum class PlanType {
    @SerialName("diagonal") DIAGONAL,
    @SerialName("orbit") ORBIT,
    @SerialName("arch") ARCH,
    @SerialName("fullbleed") FULLBLEED,
}

/** The five shapes a plan lays out; the wide and strip shapes follow the family and are not the plan's to write. */
@Serializable
data class PlanLayouts(
    val skyscraper: ShapeLayout,
    val tall: ShapeLayout,
    val portrait: ShapeLayout,
    val square: ShapeLayout,
    val landscape: ShapeLayout
) {
    operator fun get(shape: AspectClass): ShapeLayout? = when (shape) {
        AspectClass.SKYSCRAPER -> skyscraper
        AspectClass.TALL -> tall
        AspectClass.PORTRAIT -> portrait
        AspectClass.SQUARE -> square
        AspectClass.LANDSCAPE -> landscape
        AspectClass.WIDE, AspectClass.STRIP -> null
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

/** One shape of a plan: where everything goes. */
@Serializable
data class ShapeLayout(
    val background: Role,
    val panels: List<Panel>, // 0 to MAX_PANELS (6), drawn in this order
    val picture: Picture?,
    val text: TextBlock,
    val button: Button,
    val legal: LegalBlock,
    val logo: PlanLogo,
    val badge: Badge? // null on every skyscraper, as in the four built-in families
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
    @SerialName("ink") INK,
}
