package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.MIN_SEEN_SHARE
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import io.github.clacy44.creative.pipeline.render.logo.worstSeenShare
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.studio.render.BrandRender
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.examplesFolder
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The environment variable that names a recorded workspace; the test is skipped without it. */
private const val WORKSPACE_VARIABLE = "LIVE_WORKSPACE"

/** The environment variable that names the folder, under build/live-sheets, that holds the drawing (before, after). */
private const val LABEL_VARIABLE = "LIVE_LABEL"

/** The environment variable that names the tiles drawn at four times their size (less where the picture would pass what the studio draws), as comma separated design/size pairs (a design's layout id and a size's id). */
private const val TILES_VARIABLE = "LIVE_TILES"

/** The recorded job of each campaign of the live run, and the saved designs of each: the message of the job finds the campaign. */
private val liveDesigns = mapOf(
    "job_h46dnblmplqv" to listOf("made-ie9eseh6", "made-mufp1fmj", "made-qb1btoga"),
    "job_rj9g4dr68t26" to listOf("made-afxmllpj", "made-fyqcgpsp", "made-t3eqwngr")
)

private const val BIG = 4.0

/** The most pixels a picture of the studio may have, less a margin. */
private const val MAX_PIXELS = 15_000_000.0

/**
 * Draws the saved designs of a recorded live run with their own brand, copy and photographs, as the studio draws them, with no call to a model: one sheet of
 * every design at every size of its campaign, the tiles named by the environment drawn at four times their size, and a table with the numbers of the logo's
 * plate and of the words at each size (build/live-sheets/<label>).
 */
@Tag("slow")
class LiveDesignSheetTest {
    @TempDir
    lateinit var dir: Path

    private fun copyOf(source: Path, target: Path): Path {
        Files.walk(source).use { paths ->
            paths.forEach { path ->
                val to = target.resolve(source.relativize(path).toString().replace('\\', '/'))

                if (Files.isDirectory(path)) Files.createDirectories(to) else Files.copy(path, to)
            }
        }

        return target
    }

    private fun gap(above: Layer?, below: Layer?): String =
        if (above == null || below == null) "-" else "%.1f".format(below.y - (above.y + above.height))

    /** "inside" where the four corners of [logo] stand inside the rounded shape of [plate], else "outside"; "no plate" where there is none. */
    private fun cornersOf(logo: Layer?, plate: Layer?): String {
        if (logo == null || plate !is Layer.Shape)
            return "no plate"

        val radius = plate.cornerRadius
        val corners = listOf(logo.x to logo.y, logo.x + logo.width to logo.y, logo.x to logo.y + logo.height, logo.x + logo.width to logo.y + logo.height)
        val inside = corners.all { (x, y) ->
            val nearX = x.coerceIn(plate.x + radius, max(plate.x + radius, plate.x + plate.width - radius))
            val nearY = y.coerceIn(plate.y + radius, max(plate.y + radius, plate.y + plate.height - radius))

            hypot(x - nearX, y - nearY) <= radius + 0.01
        }

        return if (inside) "inside" else "outside"
    }

    private fun boxOfLayer(layer: Layer): Box = Box(layer.x, layer.y, layer.width, layer.height)

    private fun gapBetween(a: Box, b: Box): Double {
        val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
        val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

        return hypot(dx, dy)
    }

    /** The plate row: logo and plate boxes, the air to each frame edge, the gap to the nearest product and device, the reason for the plate, and the rule it falls under. */
    private fun plateRowOf(document: CreativeDocument, width: Int, height: Int, subject: HeroSubject?, brand: BrandRender): String {
        val layers = document.layers
        val logoIndex = layers.indexOfFirst { it is Layer.Logo }
        val logo = layers.getOrNull(logoIndex) as? Layer.Logo ?: return "no logo"
        val plate = layers.firstOrNull { it.slot == "logo-plate" }
        val ringed = boxOfLayer(plate ?: logo)
        val short = min(width, height).toDouble()
        val air = listOf(ringed.x, ringed.y, width - ringed.x - ringed.width, height - ringed.y - ringed.height)
        val hero = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }
        val products = layers.filter { it is Layer.Image && it.slot == "product" && it.visible }.map { boxOfLayer(it) } +
            listOfNotNull(if (subject != null && hero != null) subjectBox(subject, boxOfLayer(hero), hero.crop) else null)
        val productGap = products.minOfOrNull { gapBetween(ringed, it) }
        val plateAt = layers.indexOfFirst { it.slot == "logo-plate" }
        val devices = layers.withIndex().filter { (at, layer) ->
            layer.visible && layer !is Layer.Text && layer !is Layer.Cta && layer !is Layer.Logo && layer !is Layer.Badge && layer !is Layer.Image &&
                layer.slot != "logo-plate" && layer.slot != "background" && layer.slot !in PICTURE_WINDOW_SLOTS && at != plateAt
        }.map { (at, layer) -> Triple(layer, at, gapBetween(ringed, boxOfLayer(layer))) }.filter { (layer, _, _) -> layer.width < width * 0.98 || layer.height < height * 0.98 }
        val near = devices.filter { (_, _, gap) -> gap < 12.0 }.sortedBy { it.third }.take(3)
        val deviceGap = devices.minOfOrNull { it.third }
        val deviceNote = near.joinToString(",") { (layer, at, gap) -> (layer.slot ?: layer.id) + "@%.1f".format(gap) + (if (plateAt in 0 until at) "(over)" else "(under)") }
        val ink = brand.tokens.logoInks[logo.variant]
        val grounds = flatGroundsUnder(layers.subList(0, logoIndex).filter { it.slot != "logo-plate" }, boxOfLayer(logo), brand.tokens)
        val worst = if (ink == null || grounds == null) null else worstSeenShare(ink, grounds)
        val readable = if (ink == null) "unknown" else if (grounds == null) "on a picture" else if (isReadable(ink, grounds)) "readable" else "UNREADABLE"
        val groundNote = grounds?.joinToString("/") { "%06x".format(it.rgb and 0xffffff) } ?: "-"
        val overPicture = layers.any { it is Layer.Image && it.visible && it.slot in PICTURE_WINDOW_SLOTS && boxOfLayer(logo).overlaps(boxOfLayer(it)) }
        val floor = min(24.0, max(6.0, 0.05 * short))
        val gap = max(0.025 * short, 6.0)
        val rules = listOfNotNull(
            "plate air under %.1f".format(floor).takeIf { plate != null && air.any { it < floor - 0.05 } },
            "plate over 86 percent of the width".takeIf { plate != null && ringed.width > 0.86 * width },
            "product gap under %.1f".format(gap).takeIf { plate != null && productGap != null && productGap < gap - 0.05 }
        )
        val flat = flatGroundsUnder(layers.subList(0, logoIndex).filter { it.slot != "logo-plate" }, boxOfLayer(logo), brand.tokens, gradients = true)
        val flatNote = flat?.joinToString("/") { "%06x".format(it.rgb and 0xffffff) } ?: "photograph"
        val ownGround = ink?.takeIf { it.carriesGround }?.shares?.firstOrNull()?.color
        val inkNote = if (ink == null) "no ink" else (if (ink.carriesGround) "own ground " + "%06x".format(ownGround!!.rgb and 0xffffff) else "ink " + ink.shares.take(2).joinToString("/") { "%06x".format(it.color.rgb and 0xffffff) })
        val contrast = if (ownGround != null && flat != null) "own ground against the panel %.2f".format(flat.minOf { contrastRatio(ownGround, it) }) else "-"
        val fill = (plate as? Layer.Shape)?.let { shape -> ((shape.fill as? Fill.Solid)?.color?.toString() ?: "gradient") + (shape.stroke?.let { " stroke " + it } ?: " no stroke") } ?: "-"
        val shapeNote = (plate as? Layer.Shape)?.let { p ->
            val ring = listOf(logo.x - p.x, logo.y - p.y, p.x + p.width - logo.x - logo.width, p.y + p.height - logo.y - logo.height)
            "SHAPE radius share %.2f".format(p.cornerRadius / p.height) + " plate %.0fx%.0f".format(p.width, p.height) + " ring l t r b " + ring.joinToString(" ") { "%.1f".format(it) } + " fill " + fill
        } ?: "SHAPE none"
        val measure = "$shapeNote; MEASURE ground " + flatNote + "; treatment " + (if (plate == null) "bare" else "plate $fill") + "; $inkNote; $contrast; seen " + (if (ink == null || flat == null) "-" else "%.2f".format(worstSeenShare(ink, flat))) + " of " + MIN_SEEN_SHARE
        val why = if (plate == null) "no plate: the logo reads where it stands" else "plate drawn: " + (if (readable == "UNREADABLE") "logo unreadable on its ground" else if (overPicture) "logo over the picture window" else "the build's ground test")

        return "logo " + box(logo) + " " + logo.variant + "; plate " + (if (plate == null) "none" else box(plate)) + "; air l t r b " + air.joinToString(" ") { "%.1f".format(it) } +
            "; to product " + (productGap?.let { "%.1f".format(it) } ?: "-") + "; to device " + (deviceGap?.let { "%.1f".format(it) } ?: "-") +
            (if (deviceNote.isEmpty()) "" else " [$deviceNote]") + "; logo on its flat ground: " + readable + " seen " + (worst?.let { "%.2f".format(it) } ?: "-") + " of " + MIN_SEEN_SHARE + " on " + groundNote +
            "; over the picture: " + overPicture + "; " + why + (if (rules.isEmpty()) "" else "; UNDER " + rules.joinToString(", ")) + "; plate note: " + (document.origin?.plateNote ?: "-") + "; " + measure
    }

    private fun box(layer: Layer?): String = layer?.let { "%.1f,%.1f %.1fx%.1f".format(it.x, it.y, it.width, it.height) } ?: "-"

    @Test
    fun `the saved designs of a live run are drawn with their own photographs`() {
        val named = System.getenv(WORKSPACE_VARIABLE)
        assumeTrue(named != null, "Set $WORKSPACE_VARIABLE to a recorded workspace.")
        val label = System.getenv(LABEL_VARIABLE) ?: "live"
        val big = System.getenv(TILES_VARIABLE).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val copy = copyOf(Path.of(checkNotNull(named)), dir.resolve("workspace"))
        val out = Files.createDirectories(Path.of("build/live-sheets").resolve(label))
        val app = StudioApp(StudioConfig(copy, DEFAULT_PORT, null, examplesFolder), emptyMap())
        val jobs = recordedJobs(Path.of(named)).associateBy { it.id }
        val table = StringBuilder()
        val plates = StringBuilder()
        var drawn = 0

        for ((jobId, designs) in liveDesigns) {
            val recorded = checkNotNull(jobs[jobId]) { "the workspace has no recorded job $jobId" }
            val campaign = app.campaigns.all().first { it.brief.message == recorded.message }
            val product = campaign.brief.products.first().id
            val locale = campaign.copy.keys.firstOrNull() ?: "en"
            val formats = builtInFormats().filter { it.id in campaign.formatIds }
            val brandOf = runBlocking { app.renderContexts.forBrand(campaign.brandId) }
            val context = brandOf.context(locale)
            val subjectOf = runBlocking { app.heroSubjects.of(brandOf.images, campaign.media[product]?.heroAssetId) }

            for (design in designs) {
                val tiles = formats.map { format ->
                    val key = app.docKeys.canonicalKey(campaign.id, DocKey(product, format.id, locale))
                    runBlocking {
                        val built = app.documentBuilder.freshDocument(campaign, key, design, allowCandidate = true)

                        if (built is BuildResult.Built) {
                            val layers = built.document.layers
                            val logo = layers.firstOrNull { it is Layer.Logo }
                            val plate = layers.firstOrNull { it.slot == "logo-plate" }
                            val frame = if (logo == null) null else plate ?: logo
                            val margins = frame?.let { "%.1f %.1f %.1f %.1f".format(it.x, it.y, format.width - it.x - it.width, format.height - it.y - it.height) } ?: "-"
                            val drawn = { layer: Layer -> measureLayer(layer, context).text }
                            val sizes = layers.filterIsInstance<Layer.Text>().joinToString(" ") { text ->
                                val metrics = drawn(text)
                                text.slot + "=" + "%.1f".format(text.fontSize) + "/" + "%.1f".format(metrics?.fontSize ?: 0.0) + "x" + metrics?.lines + "(" + metrics?.lineWidths?.joinToString(",") { "%.0f".format(it) } + ")"
                            }
                            val badgeSize = layers.filterIsInstance<Layer.Badge>().firstOrNull()?.let { drawn(it)?.fontSize }
                            val gapUnderButton = gap(layers.firstOrNull { it.slot == "cta" }, layers.firstOrNull { it.slot == "legal" })
                            val left = built.document.origin?.dropped?.map { it.slot }
                            val plateRow = plateRowOf(built.document, format.width, format.height, subjectOf, brandOf)
                            plates.appendLine("$design ${format.id} ${format.width}x${format.height}: $plateRow")
                            table.appendLine("$design ${format.id} ${format.width}x${format.height}: logo ${box(logo)}; plate ${box(plate)}; margins l t r b of the plate or the logo $margins; legal gap under button $gapUnderButton; text sizes $sizes; badge ${box(layers.firstOrNull { it is Layer.Badge })} text drawn at $badgeSize; left out $left; plate note ${built.document.origin?.plateNote}; logo corners ${cornersOf(logo, plate)}; bands top ${safeAreaOf(format).top} bottom ${safeAreaOf(format).bottom}; badge ${box(layers.firstOrNull { it is Layer.Badge })}; hero ${box(layers.firstOrNull { it.slot == "hero" })}; outlines ${layers.filterIsInstance<Layer.Shape>().filter { it.slot.orEmpty().contains("outline") }.joinToString(" | ") { it.slot + " " + box(it) + " stroke " + it.stroke?.width + " " + it.stroke?.color }}; images ${layers.filterIsInstance<Layer.Image>().joinToString(" | ") { it.id + " " + it.slot + " " + box(it) + " fit " + it.fit + " crop " + it.crop + " asset " + it.asset }}; riders ${layers.filter { it.slot.orEmpty().startsWith("rider") }.joinToString(" | ") { it.slot + " " + box(it) + (if (it is Layer.Shape) " fill " + it.fill + " stroke " + it.stroke?.color else "") }}")
                        } else
                            table.appendLine("$design ${format.id}: cannot be built")

                        val png = app.renderService.preview(campaign.id, key, design, 1.0)

                        if ("$design/${format.id}" in big)
                            Files.write(out.resolve("$design-${format.id}-big.png"), app.renderService.preview(campaign.id, key, design, min(BIG, sqrt(MAX_PIXELS / (format.width * format.height)))))

                        drawn++
                        SheetTile(format, ImageIO.read(ByteArrayInputStream(png)), "")
                    }
                }
                writeFlat(out.resolve("$design.png"), contactSheet(listOf(SheetSection("$design ($label)", tiles))))
            }
        }

        Files.writeString(out.resolve("report.txt"), table.toString())
        Files.writeString(out.resolve("plates.txt"), plates.toString())
        assertTrue(drawn >= 100, "drawn $drawn tiles")
    }
}
