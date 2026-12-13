package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.bandMeasure
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertIs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

/**
 * The stories of the six live designs of a workspace (the folder named by LIVE_STORIES: layouts/made-*.json, whose located subjects are the
 * Strideon and Veil Lab boxes of KnownProductsFixtures), measured as stored and as the row fit lays them now: the share of the product that
 * lies under the head or foot band the apps cover, the headline's size, and the largest empty run of rows outside the covered bands. The table
 * is written to build/live-stories/table.txt and a picture of each story beside it. Skipped without the variable.
 */
@Tag("slow")
class LiveStoriesTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val story = formats.first { it.id == "story" }
    private val out: Path = Path.of("build/live-stories")
    private val strideonNames = setOf("Diagonal Surge", "Dark Trail Tint", "Framed Trail")

    private class State(val platform: Double, val headline: Double, val size: Double, val run: Double, val atFoot: Boolean, val rows: Int?)

    private fun measure(plan: LayoutPlan, pictures: List<LabeledFacts>, label: String): Pair<State, AcceptedPlan?> {
        val content = brand.content(product, "en")
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "live-$label")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, pictures)
        val reading = meter.read(template, AspectClass.TALL).firstOrNull { it.story && !it.isLimit }
        val built = (buildDocument(template, story, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document
        val safe = checkNotNull(story.safeArea)
        val run = built?.let { d ->
            val filled = d.copy(
                layers = d.layers +
                    shapeLayer("head", ShapeKind.ELLIPSE, 0.0, 0.0, 1080.0, safe.top, Fill.Solid("#000000")) +
                    shapeLayer("foot", ShapeKind.ELLIPSE, 0.0, 1920.0 - safe.bottom, 1080.0, safe.bottom, Fill.Solid("#000000"))
            )
            bandMeasure(filled, aspectClassOf(story), "").share
        } ?: -1.0
        built?.let {
            Files.createDirectories(out)
            ImageIO.write(renderDocument(it, brand.context("en"), 1.0).image, "png", out.resolve("$label.png").toFile())
        }

        return State(reading?.platform ?: -1.0, reading?.headline ?: -1.0, reading?.size ?: -1.0, run, plan.storyAtFoot, plan.storyRows) to null
    }

    @Test
    fun `the stories of the live designs are measured as stored and as the row fit lays them`() {
        val folder = System.getenv("LIVE_STORIES")
        assumeTrue(folder != null, "set LIVE_STORIES to the workspace's layouts folder")
        val files = Files.list(Path.of(folder)).use { list -> list.filter { it.fileName.toString().startsWith("made-") }.sorted().toList() }
        val table = StringBuilder()

        for (file in files) {
            val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Json.parseToJsonElement(Files.readString(file)).jsonObject.getValue("plan").toString(), PlanForm.STORED)).value
            val pictures = if (plan.name in strideonNames) strideon else veilLab
            val slug = plan.name.lowercase().replace(' ', '-')
            val (before, _) = measure(plan, pictures, "$slug-before")
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "live-$slug")).value
            val meter = lawWordsMeter(formats, mapOf("en" to brand.content(product, "en")), brand.tokens, exampleFonts, pictures)
            val started = System.nanoTime()
            fitLawWords(AcceptedPlan(plan, template), meter)
            table.appendLine("   fit time: ${(System.nanoTime() - started) / 1_000_000}ms")
            val fit = fitLawWords(AcceptedPlan(plan, template), meter)
            val fitted = fit.accepted.plan
            table.appendLine("   mends: ${fit.mends.filter { it.shape == null }.map { it.sentence }}")
            val (after, _) = measure(fitted, pictures, "$slug-after")

            table.appendLine(
                "${plan.name.padEnd(18)} before: platform=${"%.2f".format(before.platform)} headline=${"%.1f".format(before.headline)} run=${"%.3f".format(before.run)} foot=${before.atFoot} rows=${before.rows} | after: platform=${"%.2f".format(after.platform)} headline=${"%.1f".format(after.headline)} (x${"%.2f".format(if (before.headline > 0) after.headline / before.headline else 0.0)}) run=${"%.3f".format(after.run)} foot=${after.atFoot} rows=${after.rows} crop=${fitted.storyCrop}"
            )
        }

        Files.createDirectories(out)
        Files.writeString(out.resolve("table.txt"), table.toString())
    }
}
