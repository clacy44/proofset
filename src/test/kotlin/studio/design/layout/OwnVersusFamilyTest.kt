package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinished
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.toBrief
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The environment variable that names a recorded workspace; the test is skipped without it. */
private const val WORKSPACE_VARIABLE = "S8_WORKSPACE"

/** The environment variable that names the folder, under build/own-vs-family, that holds the drawing. */
private const val LABEL_VARIABLE = "S8_LABEL"

/** The environment variable that names the saved designs to draw, comma separated layout ids. */
private const val DESIGNS_VARIABLE = "S8_DESIGNS"

/**
 * Draws a saved design whose own wide or strip layout the proof refused, as the laws wrote that layout (the direction expanded again, the rest of the plan as saved) in a first row, beside the family's
 * banner that was saved in its place in a second, at every size of that class in the design's campaign; the numbers of each size that cannot be laid out, and the boxes of the logo's plate and of the words at
 * the smallest banners, go to a report. Skipped without the variables; written to build/own-vs-family.
 */
@Tag("slow")
class OwnVersusFamilyTest {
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

    private fun box(layer: Layer?): String = layer?.let { "%.1f,%.1f %.1fx%.1f".format(it.x, it.y, it.width, it.height) } ?: "-"

    @Test
    fun `a design's own banner is drawn beside the family's that was saved in its place`() {
        val named = System.getenv(WORKSPACE_VARIABLE)
        assumeTrue(named != null, "Set $WORKSPACE_VARIABLE to a recorded workspace.")
        val label = System.getenv(LABEL_VARIABLE) ?: "own-vs-family"
        val designs = System.getenv(DESIGNS_VARIABLE).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val copy = copyOf(Path.of(checkNotNull(named)), dir.resolve("workspace"))
        val out = Files.createDirectories(Path.of("build/own-vs-family").resolve(label))
        val app = StudioApp(StudioConfig(copy, DEFAULT_PORT, null, examplesFolder), emptyMap())
        val report = StringBuilder()

        for (design in designs) {
            val file = copy.resolve("layouts/$design.json")
            val saved = Json.parseToJsonElement(Files.readString(file)).jsonObject
            val plan = (decodePlan(saved.getValue("plan").toString(), PlanForm.STORED) as PlanResult.Ok<LayoutPlan>).value
            val provenance = saved.getValue("provenance").jsonObject
            val campaign = app.campaigns.all().first { it.id == provenance.getValue("campaignId").jsonPrimitive.content }
            val brand = runBlocking { app.renderContexts.forBrand(campaign.brandId) }
            val direction = checkNotNull(plan.direction) { "$design has no direction" }
            val expanded = expandDirection(direction, DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(brand.tokens), true)).plan
            val own = Json.parseToJsonElement(encodePlan(expanded)).jsonObject.getValue("layouts").jsonObject
            val layouts = saved.getValue("plan").jsonObject.getValue("layouts").jsonObject
            val fell = listOf(AspectClass.WIDE, AspectClass.STRIP).filter { layouts[it.name.lowercase()] == null || layouts[it.name.lowercase()] is JsonNull }
            val ownLayouts = JsonObject(layouts + fell.associate { it.name.lowercase() to own.getValue(it.name.lowercase()) })
            val ownPlan = saved.getValue("plan").jsonObject.let { JsonObject(it + ("layouts" to ownLayouts)) }
            val product = campaign.brief.products.first().id
            val locale = campaign.copy.keys.firstOrNull() ?: "en"

            for (shape in fell) {
                val layout = ownLayouts.getValue(shape.name.lowercase()).jsonObject
                report.appendLine("  own ${shape.name.lowercase()} layout: background ${layout["background"]}; text ${layout["text"]?.jsonObject?.get("area")} ${layout["text"]?.jsonObject?.get("size")}; button ${layout["button"]}; logo ${layout["logo"]}; legal ${layout["legal"]?.jsonObject?.get("area")}; picture ${layout["picture"]?.jsonObject?.get("area")}; panels ${layout["panels"]}")
            }

            report.appendLine("  direction: ground ${direction.ground}, button ${direction.button}")
            val sizes = System.getenv("S8_SIZES").orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val formats = if (sizes.isEmpty()) builtInFormats().filter { it.id in campaign.formatIds && aspectClassOf(it) in fell } else sizes.mapNotNull { id -> builtInFormats().firstOrNull { it.id == id && id in campaign.formatIds } }
            report.appendLine("== $design ${plan.name} campaign ${campaign.id} fell back: ${fell.joinToString { it.name.lowercase() }}")

            val message = checkNotNull(localizedMessages(toBrief(campaign))[locale])
            val hero = campaign.media[product]?.heroAssetId
            val subject = runBlocking { app.heroSubjects.of(brand.images, hero) }
            val content = campaignContent(campaign, campaign.brief.products.first(), locale, message, brand.kit.brand.adCopy).copy(hero = hero, heroSubject = subject)
            val context = brand.context(locale)
            val limit = limitCopy(content)

            fun templateOf(plan: JsonObject): Template =
                assertIs<PlanResult.Ok<Template>>(compilePlan((decodePlan(plan.toString(), PlanForm.STORED) as PlanResult.Ok<LayoutPlan>).value, design)).value

            fun tiles(plan: JsonObject, name: String, words: CreativeContent = content, finished: Boolean = true): List<SheetTile> = formats.map { format ->
                val result = if (finished) buildDocumentFinished(templateOf(plan), format, words, brand.tokens, brand.fonts) else buildDocument(templateOf(plan), format, words, brand.tokens, brand.fonts)

                when (val built = result) {
                    is BuildResult.Failed -> {
                        val failure = built.failure
                        report.appendLine("  $name ${format.id} ${format.width}x${format.height}: cannot be laid out: ${failure.reason} (needed ${failure.neededPx}, available ${failure.availablePx})")

                        SheetTile(format, null, "cannot lay out: ${failure.reason}")
                    }
                    is BuildResult.Built -> {
                        val layers = built.document.layers
                        val plate = layers.firstOrNull { it.slot == "logo-plate" }
                        val words = layers.filter { it is Layer.Text && it.slot in setOf("eyebrow", "headline", "subheadline") }.joinToString(" ") { it.slot + " " + box(it) }
                        val button = layers.firstOrNull { it is Layer.Cta }
                        val logo = layers.firstOrNull { it is Layer.Logo }
                        report.appendLine("  $name ${format.id} ${format.width}x${format.height}: logo ${box(logo)}; plate ${box(plate)}; $words; button ${box(button)}")

                        val headlineLayer = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }
                        val metrics = headlineLayer?.let { measureLayer(it, context).text }
                        report.appendLine("  headline $name ${format.id}: size ${metrics?.fontSize?.let { "%.1f".format(it) }} px, ${metrics?.lines} lines")

                        SheetTile(format, renderDocument(built.document, context, 1.0).image, "")
                    }
                }
            }

            for (copy in listOf("campaign" to content, "limit" to limit))
                tiles(ownPlan, "proof-build own \${copy.first} copy", copy.second, finished = false)

            val longest = tiles(ownPlan, "finished own limit copy", limit)

            for (format in formats.filter { it.id == "mobile-banner" })
                for (low in listOf(false, true))
                    report.appendLine("  beside probe $design mobile-banner low=$low: " + ((LayoutBuilder(templateOf(ownPlan), format, limit, brand.tokens, brand.fonts, lowStripFloor = low, besideStrip = true).run() as? BuildResult.Failed)?.failure?.let { it.reason + " (needed " + it.neededPx + ", available " + it.availablePx + ")" } ?: "built"))

            for (language in campaign.copy.keys) {
                val spoken = checkNotNull(localizedMessages(toBrief(campaign))[language])
                val written = campaignContent(campaign, campaign.brief.products.first(), language, spoken, brand.kit.brand.adCopy).copy(hero = hero, heroSubject = subject)
                val languageContext = brand.context(language)

                for (copy in listOf(language to written, "$language limit" to limitCopy(written)))
                    for (format in formats.filter { it.width == 320 }) {
                        val built = buildDocument(templateOf(ownPlan), format, copy.second, brand.tokens, brand.fonts)

                        if (built !is BuildResult.Built) {
                            report.appendLine("  ground $design ${copy.first} ${format.id}: cannot be laid out: ${(built as BuildResult.Failed).failure.reason}")
                            continue
                        }

                        val layers = built.document.layers
                        val plate = layers.firstOrNull { it.slot == "logo-plate" }
                        val under = layers.filter { it is Layer.Text && plate != null && it.x < plate.x + plate.width && it.x + it.width > plate.x && it.y < plate.y + plate.height && it.y + it.height > plate.y }
                        val lineBoxes = wordLineBoxes(built.document, brand.tokens, brand.fonts)
                        val overlaps = lineBoxes.map { line -> plate?.let { p -> maxOf(0.0, minOf(p.x + p.width, line.x + line.width) - maxOf(p.x, line.x)) to maxOf(0.0, minOf(p.y + p.height, line.y + line.height) - maxOf(p.y, line.y)) } }
                        val problems = wordsGroundProblems(built.document, languageContext, aspectClassOf(format))
                        report.appendLine("  ground $design ${copy.first} ${format.id}: plate ${box(plate)}; words over the plate: ${under.joinToString { it.slot + " " + box(it) }}; line boxes ${lineBoxes.joinToString { "%.1f,%.1f %.1fx%.1f".format(it.x, it.y, it.width, it.height) }}; overlap with the plate (across, down) ${overlaps.joinToString { it?.let { o -> "%.1f x %.1f".format(o.first, o.second) } ?: "-" }}; texts ${layers.filter { it is Layer.Text }.joinToString { it.slot + " " + box(it) }}; proof says $problems")
                    }
            }

            writeFlat(out.resolve("$design.png"), contactSheet(listOf(SheetSection("${plan.name} ($design): the design's own layout", tiles(ownPlan, "own")), SheetSection("${plan.name} ($design): the family's banner that was saved", tiles(saved.getValue("plan").jsonObject, "family")), SheetSection("${plan.name} ($design): the design's own layout at the longest copy", longest))))
        }

        Files.writeString(out.resolve("report.txt"), report.toString())
    }
}
