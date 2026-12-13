package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertIs
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * For every system plan (layouts/systems), one sheet per example brand under build/system-sheets/<id>-<brand>.png: the
 * plan built at every preset size, banners and skyscrapers included, with each of that brand's example products as the
 * seeded campaigns show it (the product alone over its backdrop, one section for each product); and
 * <id>-<brand>-photo.png, the same with one photograph for the first product. When the system property
 * proofset.reference names a picture file, that picture stands beside the sheet (it is drawn, never copied into the
 * project); proofset.reference.<id> (for example proofset.reference.red-geometric) names the picture for that one
 * system plan and takes the place of proofset.reference there. It only renders; nothing is asserted about pixels, and
 * it is skipped unless the system property proofset.sheets is set, so it is not part of the normal suite:
 *
 *     ./gradlew test --tests 'SystemSheetTest' -Dproofset.sheets=1 -Dproofset.reference=C:/path/to/reference.png --console=plain
 *
 * proofset.plans=<folder> draws every *.json file of that folder, decoded as a plan, exactly like a system (the same
 * two sheets for each brand, named <file name without .json>-<brand>.png and -photo), for the brand named by
 * proofset.plans.brand (an example brand's id; both when it is not set), with the reference from
 * proofset.reference.<file name without .json> or proofset.reference. A file that does not decode or is not accepted by
 * acceptPlan is reported as a line of text in the test output and left out: it never fails the run.
 *
 * build.gradle.kts passes the proofset properties on to the test JVM. The reference pictures are optional, and a name
 * that is not a file is ignored.
 */
class SystemSheetTest {
    private val out: Path = Path.of("build/system-sheets")

    /**
     * The content with its badge only in the shapes where the template places one, so that a caption reports only what
     * a layout really left out.
     */
    private fun withBadgeWhereHeld(template: Template, format: Format, content: CreativeContent): CreativeContent =
        if (template.layouts[aspectClassOf(format)]?.badge == null) content.copy(badge = emptyList()) else content

    private fun tilesOf(template: Template, content: CreativeContent, context: RenderContext): List<SheetTile> = builtInFormats().map { format ->
        when (val result = buildDocument(template, format, withBadgeWhereHeld(template, format, content), context.tokens, exampleFonts)) {
            is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
            is BuildResult.Built -> SheetTile(
                format,
                renderDocument(result.document, context, 1.0).image,
                result.document.origin?.dropped?.joinToString { "left out: ${it.slot}" }.orEmpty()
            )
        }
    }

    private fun referenceFor(name: String): BufferedImage? =
        (System.getProperty("proofset.reference.$name") ?: System.getProperty("proofset.reference"))
            ?.let { Path.of(it) }
            ?.takeIf { Files.isRegularFile(it) }
            ?.let { ImageIO.read(it.toFile()) }

    /**
     * The two sheets of [template] for each of [brands]: <name>-<brand>.png, each product over its backdrop, and
     * <name>-<brand>-photo.png, one photograph.
     */
    private fun writeSheets(name: String, template: Template, brands: List<ExampleBrand>) {
        val reference = referenceFor(name)

        for (brand in brands) {
            val locale = exampleLocales.first()
            val photo = tilesOf(template, brand.content(brand.products.first(), locale), brand.context(locale))
            val splits = splitExamples.filter { it.brand === brand }.map { SheetSection("${brand.kit.brand.name}, ${it.product.name}", tilesOf(template, it.content(locale), it.context(locale))) }
            // The sheet is the seeded campaign's: each product over its backdrop. The
            // single-photograph sheet is kept beside it.
            writeFlat(
                out.resolve("$name-${brand.id}.png"),
                withReference(contactSheet(splits), reference)
            )
            writeFlat(
                out.resolve("$name-${brand.id}-photo.png"),
                withReference(
                    contactSheet(listOf(SheetSection(brand.kit.brand.name, photo))),
                    reference
                )
            )
        }
    }

    @Test
    fun `a sheet of every system plan for each example brand is written`() {
        assumeTrue(System.getProperty("proofset.sheets") != null, "set -Dproofset.sheets=1 to write the system sheets")
        Files.createDirectories(out)

        for (id in systemPlanIds) {
            val template = assertIs<PlanResult.Ok<AcceptedPlan>>(
                acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id"),
                id
            ).value.template
            writeSheets(id, template, exampleBrands)
        }
    }

    /**
     * The sheet of one saved directed layout: its plan built at every preset size for the example brand it was made for
     * (the first example brand when it was made for another), with the note under each size holding what the layout left
     * out, then the sentences of the laws and the mends of the direction's expansion for that size, which the file does
     * not keep. Each note is written whole to the test output, since the sheet cuts it at the width of its tile.
     */
    private fun writeDirectedSheet(layout: MadeLayout, plan: LayoutPlan, direction: ArtDirection) {
        val accepted = acceptPlan(layout.plan.toString(), layout.id, PlanForm.STORED)

        if (accepted !is PlanResult.Ok<AcceptedPlan>) {
            println("proofset.layouts: ${layout.id} is skipped, the studio does not accept its plan")
            return
        }

        val brand = exampleBrands.firstOrNull { it.id.equals(layout.provenance.brandId, ignoreCase = true) } ?: exampleBrands.first()
        val locale = exampleLocales.first()
        val expansion = expandDirection(direction, DirectionCampaign(plan.name, plan.idea, plan.type))
        val mends = mendPlan(expansion.plan).mends
        val tiles = tilesOf(accepted.value.template, brand.content(brand.products.first(), locale), brand.context(locale)).map { tile ->
            val shape = aspectClassOf(tile.format)
            val lines = listOf(tile.note).filter { it.isNotEmpty() } +
                expansion.notes.filter { it.shape == shape }.map { it.sentence } +
                mends.filter { it.shape == shape }.map { it.sentence }
            val note = lines.joinToString(" | ")
            println("proofset.layouts: ${layout.id} ${tile.format.id}: ${note.ifEmpty { "nothing left out, changed or mended" }}")
            SheetTile(tile.format, tile.image, note)
        }
        val style = direction.style?.directionWord()
        val density = direction.density?.directionWord() ?: "no density"
        val title = "${layout.name}, ${style ?: "no style"}, $density: ${layout.proof.notes.joinToString(" | ")}"
        val provider = layout.provenance.provider ?: "unknown"
        writeFlat(
            out.resolve("directed-${layout.id}-$provider.png"),
            withReference(contactSheet(listOf(SheetSection(title, tiles))), referenceFor(style ?: "direction"))
        )
    }

    @Test
    fun `a sheet of every saved directed layout of the folder named by the layouts property is written beside its style's reference`() {
        assumeTrue(System.getProperty("proofset.sheets") != null, "set -Dproofset.sheets=1 to write the directed sheets")
        val folder = System.getProperty("proofset.layouts")
        assumeTrue(folder != null, "set -Dproofset.layouts=<folder> to write a sheet of every directed layout in it")
        Files.createDirectories(out)
        val files = Files.list(Path.of(folder)).use { list -> list.filter { it.fileName.toString().endsWith(".json") }.sorted().toList() }
        println("proofset.layouts: ${files.size} file(s) in $folder")

        for (file in files) {
            val layout = try {
                studioJson.decodeFromString(MadeLayout.serializer(), Files.readString(file))
            } catch (e: Exception) {
                println("proofset.layouts: ${file.fileName} is skipped, it is not a layout file: ${e::class.simpleName}")
                continue
            }

            val plan = (decodePlan(layout.plan.toString(), PlanForm.STORED) as? PlanResult.Ok<LayoutPlan>)?.value
            val direction = plan?.direction

            if (plan == null || direction == null) {
                println("proofset.layouts: ${layout.id} is skipped, it holds no direction")
                continue
            }

            try {
                writeDirectedSheet(layout, plan, direction)
            } catch (e: Exception) {
                println("proofset.layouts: ${layout.id} is skipped, it could not be drawn: ${e::class.simpleName} ${e.message}")
            }
        }
    }

    @Test
    fun `a sheet of every plan file of the folder named by the plans property is written, and a file that is no plan is reported and left out`() {
        val folder = System.getProperty("proofset.plans")
        assumeTrue(folder != null, "set -Dproofset.plans=<folder> to write a sheet of every plan file in it")
        val wanted = System.getProperty("proofset.plans.brand")
        val brands = if (wanted == null) exampleBrands else exampleBrands.filter { it.id.equals(wanted, ignoreCase = true) }

        if (brands.isEmpty()) {
            println("proofset.plans: no example brand has the id \"$wanted\"; the example brands are ${exampleBrands.joinToString { it.id }}")
            return
        }

        Files.createDirectories(out)
        val files = Files.list(Path.of(folder)).use { list -> list
            .filter { it.fileName.toString().endsWith(".json") }
            .sorted()
            .toList() }
        println("proofset.plans: ${files.size} plan file(s) in $folder")

        for (file in files) {
            val name = file.fileName.toString().removeSuffix(".json")

            val result = try {
                acceptPlan(Files.readString(file), "plan-$name")
            } catch (e: Exception) {
                println("proofset.plans: $name is skipped, it could not be read: ${e.message}")
                continue
            }

            when (result) {
                is PlanResult.Ok<AcceptedPlan> -> {
                    try {
                        writeSheets(name, result.value.template, brands)
                        println("proofset.plans: $name drawn for ${brands.joinToString { it.id }}")
                    } catch (e: Exception) {
                        println("proofset.plans: $name is skipped, it could not be drawn: ${e::class.simpleName} ${e.message}")
                    }
                }
                is PlanResult.Refused -> println("proofset.plans: $name is skipped, it is not a plan the studio accepts: ${result.problems.joinToString(" | ")}")
            }
        }
    }
}
