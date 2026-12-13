package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.focusPointOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Resolved
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fullWindowCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.SHORT_SCRIM_FADE_CELLS
import io.github.clacy44.creative.pipeline.template.plan.direct.law.withShortScrim
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fullWindowLayout
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureAnchors
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim
import kotlin.math.abs
import kotlin.math.min

/**
 * The classes whose photograph the clearing may place exactly: every class but the tall one. The story is laid from the tall class and has no placement of its own yet, so a tall class
 * that took one would change the story; the tall class is cleared as it always was, by its crop and then its window.
 */
internal val PLACEABLE_CLASSES: Set<AspectClass> = AspectClass.entries.toSet() - AspectClass.TALL

/** How many of the placements that stand the product clear the clearing tries to build before it leaves the photograph to its crop or its window. */
private const val PLACEMENT_TRIES = 5

/** Why a class whose photograph is set in a window beside the words draws no mark of paint, band or line: that layout carries none. */
private const val WINDOW_CLEARS_DEVICES = "the photograph is set in a window beside the words"

/** How far, as a fraction of the photograph, the crop a build draws may lie from the anchor the plan keeps and still be that anchor. */
private const val ANCHOR_DRAWN = 1e-6

/**
 * The clearing of the full photograph of one class at a time (clearFullPhotographs): the located product of each of [scenes] is
 * asked to be shown in every window of the class, and the crops and the window are tried in the order the stage names. [resolved]
 * is the direction as the laws read it, which the window law needs.
 */
internal class FullClearing(
    private val formats: List<Format>,
    private val content: CreativeContent,
    private val tokens: BrandTokens,
    private val fonts: FontRegistry,
    private val pictures: List<LabeledFacts>,
    private val scenes: List<LabeledFacts>,
    private val resolved: Resolved,
    /** The classes of a photo-led design that may keep their photograph by an exact placement ([PLACEABLE_CLASSES]); any other class is cleared by its crop and then its window. */
    private val placeable: Set<AspectClass> = PLACEABLE_CLASSES
) {

    private val padded = paddedScenes(scenes)
    private val ceiling = min(FULL_CLEAR_MAX_ZOOM, MAX_ZOOM)

    /** [accepted] with the full photograph of [shape] cleared of the product, or null when it needs nothing or nothing clears it. */
    fun clear(accepted: AcceptedPlan, shape: AspectClass): ClearedShape? {
        val picture = accepted.plan.layouts[shape]?.picture ?: return null
        val windows = windowsOf(accepted, shape)

        if (windows.isEmpty())
            return null

        // A photo-led design keeps the full photograph wherever its product can stand clear of the scrim, and a product under the scrim's fade is not shown as the plan has it:
        // the fade tints it.
        val photoLed = resolved.direction.style == Style.PHOTO_LED && shape in placeable
        val shown = sceneFit(windows, scenes, FocusZoom(picture.focus, picture.zoom))

        if (shown != null && !(photoLed && underScrim(windows, shown)))
            return null

        return (if (photoLed) placed(accepted, shape, picture) else null) ?: cropped(accepted, shape, picture, windows) ?: windowed(accepted, shape)
    }

    /** True when some scrim of some window lies over the padded box of a product drawn with the crop [pair] ([scrimOver]): the fade counts as cover in full. */
    private fun underScrim(windows: List<HeroWindow>, pair: FocusZoom): Boolean = windows.any { window ->
        val crop = window.drawnAt(pair.focus, pair.zoom)

        scenes.indices.filter { window.judges(scenes[it]) }.any { index ->
            window.scrimOver(measureHero(heroWindow = window, picture = padded[index], crop = crop, alone = true, sampled = false).drawn)
        }
    }

    /**
     * The full photograph of [shape] at the first exact placement ([fullPlacements]) that stands every product clear of the scrim in every size of the class, the story included where the template has none of its own (a story of its own is laid from
     * the tall layout and has its own crop), the least zoom first, then the anchor nearest the direction's own focus; the plan keeps the anchor ([LayoutPlan.pictureAnchors]) and the zoom. With the
     * scrim as it is first and, where no placement stands clear of it, with the scrim shortened ([withShortScrim]): the words keep their solid ground and the fade beyond it is two cells, so that
     * the photograph below stays clear for the product. A placement is kept only when the build draws the crop it was found for and the windows read from it stand clear again. Null for a class
     * whose photograph is not over the whole artboard, and where no placement stands the product clear: the photograph is then cropped or set in a window as before.
     */
    private fun placed(accepted: AcceptedPlan, shape: AspectClass, picture: Picture): ClearedShape? {
        if (picture.area != Area(0, 0, GRID, GRID))
            return null

        val layout = accepted.plan.layouts[shape] ?: return null

        return placedOn(accepted, accepted, shape, picture, false) ?: SHORT_SCRIM_FADE_CELLS.firstNotNullOfOrNull { cells ->
            val shorter = layout.withShortScrim(cells)?.let { accepted.plan.withLayout(shape, it) }?.takeIf { checkPlan(it).isEmpty() }?.let { compiled(accepted, it) }

            shorter?.let { placedOn(accepted, it, shape, picture, true) }
        }
    }

    /** [placed] for the layout that [base] has for [shape]; the plan that is kept is [base]'s with the zoom and the anchor, and its template is compiled under [accepted]'s id. */
    private fun placedOn(accepted: AcceptedPlan, base: AcceptedPlan, shape: AspectClass, picture: Picture, shortened: Boolean): ClearedShape? {
        // Where the template has a story of its own it is laid from the tall class and has its own crop; where it has none the story is laid as the virtual frame of the class its frame falls in, draws the
        // class's anchor like every other size of it, and is read with them: the product must stand whole, in view of the covered bands, and clear of the scrim there too.
        val sizes = placementSizes(formats, base.template)
        val windows = heroWindowsOf(base.template, shape, sizes, content, tokens, fonts, pictures)

        if (windows.isEmpty())
            return null

        for (placement in fullPlacements(windows, scenes, padded, picture.zoom, ceiling, focusPointOf(picture.focus)).take(PLACEMENT_TRIES)) {
            val anchors = (base.plan.pictureAnchors ?: PictureAnchors()).with(shape, PictureAnchor(placement.anchorX, placement.anchorY))
            val plan = base.plan.withPictures(mapOf(shape to picture.copy(zoom = placement.zoom))).copy(pictureAnchors = anchors)
            val candidate = compiled(accepted, plan) ?: continue
            val drawn = heroWindowsOf(candidate.template, shape, sizes, content, tokens, fonts, pictures)
            val exact = drawn.all { abs(it.crop.focusX - placement.anchorX) < ANCHOR_DRAWN && abs(it.crop.focusY - placement.anchorY) < ANCHOR_DRAWN }

            if (drawn.isEmpty() || !exact || !standsClear(drawn, scenes, padded, placement.crop))
                continue

            val scrim = if (shortened) "ends its scrim just past the words and sets the photograph" else "keeps the full photograph, set"
            val sentence = "The ${shape.word} $scrim at zoom ${placement.zoom} so that the product stands clear of the scrim."

            return ClearedShape(candidate, Mend(shape, MendKind.FILL, sentence), replacesLayout = false)
        }

        return null
    }

    private fun windowsOf(accepted: AcceptedPlan, shape: AspectClass): List<HeroWindow> = heroWindowsOf(
        template = accepted.template,
        shape = shape,
        formats = formats,
        content = content,
        tokens = tokens,
        fonts = fonts,
        pictures = pictures
    )

    /**
     * The first crop with a higher zoom than the plan's, up to the ceiling, that shows the product in every window and whose padded
     * box lies outside every scrim of every window, a fade included ([scrimOver]).
     */
    private fun cropped(accepted: AcceptedPlan, shape: AspectClass, picture: Picture, windows: List<HeroWindow>): ClearedShape? {
        val own = FocusZoom(picture.focus, picture.zoom)
        val pair = pairsFrom(own, own.zoom + FIT_ZOOM_STEP).firstOrNull { shown(windows, it) && clearOfScrim(windows, it) } ?: return null
        val sentence = "The ${shape.word} sets the photograph to zoom ${pair.zoom} at the focus ${pair.focus.name.lowercase()}, so that the product stands clear of the words."

        return atPair(accepted, accepted.plan, shape, picture, pair)?.let { ClearedShape(it, Mend(shape, MendKind.FILL, sentence), replacesLayout = false) }
    }

    /**
     * The photograph in a window beside the words ([fullWindowLayout]), as large as the words leave room for ([fullWindowCells]) or,
     * when the product is not shown in that window, of the class's share; mended, with the pair from its own zoom up to the ceiling
     * that shows the product in every window and draws it largest (the lowest zoom, then the nearest focus, on a tie). Null when
     * no window shows the product or the plan does not compile.
     */
    private fun windowed(accepted: AcceptedPlan, shape: AspectClass): ClearedShape? =
        listOf(fullWindowCells(shape, resolved), null).firstNotNullOfOrNull { windowedAt(accepted, shape, it) }

    private fun windowedAt(accepted: AcceptedPlan, shape: AspectClass, cells: Int?): ClearedShape? {
        val laid = accepted.plan.with(shape, fullWindowLayout(shape, resolved, mutableListOf(), cells))
        val layout = mendPlan(laid).plan.layouts[shape] ?: return null
        val picture = layout.picture ?: return null
        val plan = accepted.plan.with(shape, layout)
        val windowed = compiled(accepted, plan) ?: return null
        val inWindow = windowsOf(windowed, shape)
        val pair = pairsFrom(FocusZoom(picture.focus, picture.zoom), picture.zoom)
            .filter { shown(inWindow, it) }
            .maxByOrNull { sizeAt(inWindow, it) } ?: return null
        val sentence = "The ${shape.word} sets the photograph in a window beside the words, so that the product stands clear of them."

        val cleared = DeviceClaim(device = null, drawn = false, reason = WINDOW_CLEARS_DEVICES)

        return atPair(accepted, plan, shape, picture, pair)?.let { ClearedShape(it, Mend(shape, MendKind.FILL, sentence, cleared)) }
    }

    /** True when no window's scrim lies over the padded box of any product, with the crop the builder draws for [pair]. */
    private fun clearOfScrim(windows: List<HeroWindow>, pair: FocusZoom): Boolean = windows.none { window ->
        val crop = window.drawnAt(pair.focus, pair.zoom)

        scenes.indices.filter { window.judges(scenes[it]) }.any { index ->
            window.scrimOver(measureHero(heroWindow = window, picture = padded[index], crop = crop, alone = true, sampled = false).drawn)
        }
    }

    private fun shown(windows: List<HeroWindow>, pair: FocusZoom): Boolean = sceneProductShown(windows, scenes, padded, pair.focus, pair.zoom)

    /** The pairs from the zoom [first] to the ceiling: the lowest zoom first and, in each, the focus words nearest [from] first. */
    private fun pairsFrom(from: FocusZoom, first: Int): Sequence<FocusZoom> {
        val focuses = nearestFocuses(from.focus)

        return generateSequence(first) { it + FIT_ZOOM_STEP }
            .takeWhile { it <= ceiling }
            .flatMap { zoom -> focuses.map { FocusZoom(it, zoom) } }
    }

    /** The size of the smallest product in [windows] when the photograph is cropped at [pair]: the share of the artboard it is drawn at. */
    private fun sizeAt(windows: List<HeroWindow>, pair: FocusZoom): Double = windows.flatMap { window ->
        // The plan's own crop: the pair is ranked by what the plan draws, not by how much closer the build then draws it.
        val crop = window.plannedAt(pair.focus, pair.zoom)

        scenes.filter { window.judges(it) }.map { measureHero(heroWindow = window, picture = it, crop = crop, alone = true, sampled = false).size }
    }.minOrNull() ?: 0.0

    /** [plan] with the picture of [shape] at [pair], compiled under the template's own id; null when it does not compile. */
    private fun atPair(accepted: AcceptedPlan, plan: LayoutPlan, shape: AspectClass, picture: Picture, pair: FocusZoom): AcceptedPlan? =
        compiled(accepted, plan.withPictures(mapOf(shape to picture.copy(focus = pair.focus, zoom = pair.zoom))))

    private fun compiled(accepted: AcceptedPlan, plan: LayoutPlan): AcceptedPlan? = when (val result = compilePlan(plan, accepted.template.id)) {
        is PlanResult.Ok -> AcceptedPlan(plan, result.value)
        is PlanResult.Refused -> null
    }
}
