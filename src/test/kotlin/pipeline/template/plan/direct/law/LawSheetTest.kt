package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.layout.tiltCaption
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.tiltedReferenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** Where the sheets are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/law-sheets")

/** The family each reference builds on: the family of the system plan that reproduces it. */
private fun familyOf(reference: ReferenceDirection): PlanType = when (reference.file) {
    "ref-4-curve" -> PlanType.ORBIT
    "ref-2-navy" -> PlanType.FULLBLEED
    else -> PlanType.DIAGONAL
}

/** What the studio would save of a plan: the plan as it corrects it, the mends it made and every finding it still has. */
private class Judged(
    val accepted: AcceptedPlan,
    val mends: List<Mend>,
    val findings: List<Finding>
)

/** One finding of the studio's checks: the check that made it, the shape or the size it is about, and its sentence. */
private class Finding(
    val check: String,
    val shapeWord: String?,
    val sentence: String
)

/**
 * For each of the four reference directions, the plan the laws expand from it, drawn twice at every built-in size with
 * the seeded brand and the photograph of its first product, whose located subject the content carries
 * (CreativeContent.heroSubject), and again with that product cut out over its backdrop (the names end in -cutout): as the
 * laws wrote it (build/law-sheets/law-<reference>-raw.png) and as the studio would save it (law-<reference>.png), which is the plan after the corrections the judge makes in its order:
 * mendPlan, the fit of the words (fitLawWords, which takes the place of the fill for a directed plan, with the campaign's words in both
 * languages and the limit copy), the fit of the windows and the picture mend. The studio's findings (the airy check, the small
 * headline check, the picture rules, which include the product cover, and the proof, which includes the ground proof)
 * and the mends are written to build/law-sheets/law-<reference>-findings.txt, size by size, and a short form of them
 * stands under each size of the sheet. The assertion is that the plan passes the plan rules, compiles, and builds at every
 * size, raw and corrected.
 */
@Tag("slow")
class LawSheetTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val formats = builtInFormats()
    private val split = splitExamples.first()

    /** What a sheet shows: the photograph of the product with its located subject, or the product cut out over its backdrop. */
    private class Kind(
        val word: String,
        val pictureKind: PictureKind,
        val content: CreativeContent,
        val pictures: List<LabeledFacts>,
        val context: RenderContext,
        val copy: Map<String, CreativeContent>
    )

    private val kinds = listOf(
        Kind(
            "",
            facts.kind,
            brand.content(product, "en").copy(heroSubject = facts.heroSubject()),
            listOf(LabeledFacts("product 1", "hero/" + product.id, facts)),
            brand.context("en"),
            exampleLocales.associateWith { brand.content(product, it).copy(heroSubject = facts.heroSubject()) }
        ),
        Kind("-cutout", PictureKind.PRODUCT, split.content("en"), cutoutPictures(split.content("en")), split.context("en"), exampleLocales.associateWith { split.content(it) })
    )

    /** The lines of build/law-sheets/law-words.txt: what the fit of the words measured and chose in each class of each sheet. */
    private val words = StringBuilder()

    /** The lines of build/law-sheets/law-corners.txt: the reach of each part of each corner mark and of each seam's paint, as a share of the short side, for each tile. */
    private val corners = StringBuilder()

    /** The lines of build/law-sheets/law-notes.txt: the law notes of each expansion, with the contrast numbers the device floor wrote into them. */
    private val lawNotes = StringBuilder()

    /** Which tile list is being built, for the lines of [corners]. */
    private var phase = ""

    private fun judged(plan: LayoutPlan, id: String, kind: Kind): Judged {
        val content = kind.content
        val pictures = kind.pictures
        val corrected = mendPlan(plan)
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected.plan, id), id).value
        val meter = campaignMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, pictures)
        val wordsMeter = lawWordsMeter(formats, kind.copy, brand.tokens, exampleFonts, pictures)
        val filled = fitLawWords(AcceptedPlan(corrected.plan, first), wordsMeter)

        for (line in filled.lines) {
            val facts = "band ${line.band}, given ${line.given}, kept ${line.chosen}, worst ${line.worst}"
            words.appendLine("$id${kind.word} ${line.shape}: $facts, floor stopped ${line.floorStopped}, fixed ${line.fixed}")
        }

        val fitted = fitPlan(filled.accepted, formats, content, brand.tokens, exampleFonts, pictures)
        val faults = pictureProblems(fitted.accepted.template, formats, content, brand.tokens, exampleFonts, pictures)
        val mended = if (faults.isEmpty()) null else mendPictures(fitted.accepted, formats, content, brand.tokens, exampleFonts, pictures)
        val accepted = mended?.accepted ?: fitted.accepted
        val mends = corrected.mends + filled.mends + mended?.mends.orEmpty()
        val campaign = ProofCampaign(brand.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to content))
        val proof = runBlocking { proveTemplate(accepted.template, campaign) }
        val findings = buildList {
            airyProblems(accepted.plan).forEach { add(Finding("airy", it.substringBefore(' '), it)) }
            smallHeadlineProblems(accepted, meter).forEach { add(Finding("small headline", it.substringBefore(' '), it)) }
            pictureProblems(accepted.template, formats, content, brand.tokens, exampleFonts, pictures)
                .forEach { add(Finding("picture", it.substringBefore(' '), it)) }
            proof.faults.forEach { add(Finding("proof", it.shape?.word, it.sentence)) }
        }

        return Judged(accepted, mends, findings)
    }

    private fun tilesOf(kind: Kind, template: Template, notes: (Format) -> String): List<SheetTile> = formats.map { format ->
        val shown = if (kind.pictures.isEmpty() || kind.content.product != null) kind.content else kind.content.heroedBy(kind.pictures)

        val trace = if (phase.endsWith("corrected")) mutableListOf<String>() else null
        val built = buildDocumentWith(template, format, shown, brand.tokens, exampleFonts, BuildOptions(cornerTrace = trace))

        trace?.forEach { corners.appendLine("$phase ${format.id} ${aspectClassOf(format).word} trace $it") }

        when (val result = built) {
            is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${result.failure.reason}")
            is BuildResult.Built -> recorded(result.document, format).let { SheetTile(
                format,
                renderDocument(result.document, kind.context, 1.0).image,
                (listOf(tiltCaption(result.document), notes(format)) + result.document.origin?.dropped.orEmpty().map { (if (it.reason.startsWith(STROKE_MOVED)) "moved: " else "left out: ") + it.slot })
                    .filter { it.isNotEmpty() }
                    .joinToString(", ")
            ) }
        }
    }

    private fun recorded(document: CreativeDocument, format: Format): CreativeDocument {
        val u = minOf(format.width, format.height).toDouble()
        val parts = document.layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-\\d+-(swath|dots)-\\d+").matches(it.slot.orEmpty()) }

        for (part in parts)
            corners.appendLine("$phase ${format.id} ${aspectClassOf(format).word} ${part.slot} reach ${"%.3f".format(Locale.ROOT, maxOf(part.width, part.height) / u)}")

        return document
    }

    private fun short(judged: Judged, format: Format): String {
        val shape = aspectClassOf(format).word
        val size = "${format.name} ${format.width}×${format.height}"
        val mine = judged.findings.filter { it.shapeWord == shape || size in it.sentence }
        val mends = judged.mends.count { it.shape?.word == shape }

        return (listOf("${mends} mends").filter { mends > 0 } + mine.map { it.check }.distinct()).joinToString(", ")
    }

    private fun report(judged: Judged): String = buildString {
        for (format in formats) {
            val shape = aspectClassOf(format).word
            val size = "${format.name} ${format.width}×${format.height}"

            appendLine("== ${format.id} ${format.width} x ${format.height} (${shape})")
            judged.mends.filter { it.shape?.word == shape }.forEach { appendLine("  mend ${it.kind}: ${it.sentence}") }
            judged.findings.filter { it.shapeWord == shape || size in it.sentence }
                .forEach { appendLine("  ${it.check}: ${it.sentence}") }
        }

        judged.findings.filter { it.shapeWord == null }.forEach { appendLine("== plan\n  ${it.check}: ${it.sentence}") }
    }


    /**
     * An editorial direction cast under the rules of the style: a thin band and an outline on a straight split, on a light ground, over a
     * photograph in grays. It shows what the editorial style can carry: two devices a size, drawn, with no echo.
     */
    private val editorialRule = SheetCase(
        "editorial-rule",
        DirectedAnswer(
            "Editorial Rule",
            "A straight cut, a thin rule on the edge and a hairline frame across it.",
            ArtDirection(
                riders = listOf(
                    RiderDirection(RiderKind.BAND, null, Role.INK, RiderWeight.THIN, at = 30, length = 60),
                    RiderDirection(RiderKind.OUTLINE, null, Role.INK, at = 65, length = 50)
                ),
                photo = PhotoDirection(tone = PictureTone.MONO),
                type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
                style = Style.EDITORIAL,
                density = Density.RICH
            )
        ),
        PlanType.DIAGONAL
    )

    /** The reference with the style the studio would stamp on it (the references are written before the stamp): geometric for the red cut, bold for the flash. */
    private fun stamped(reference: ReferenceDirection): DirectedAnswer {
        val style = when (reference.file) {
            "ref-5-red", "ref-5-red-tilted" -> Style.GEOMETRIC
            "ref-3-flash", "ref-3-flash-tilted" -> Style.BOLD
            else -> null
        }

        return reference.answer.copy(direction = reference.answer.direction.copy(style = style ?: reference.answer.direction.style))
    }

    /** One direction to draw: a reference, or a saved layout of a live run whose folder the variable LAW_SHEET_LAYOUTS names. */
    private class SheetCase(val file: String, val answer: DirectedAnswer, val family: PlanType)

    /** The four references, then the directions of the saved layouts in the folder named by LAW_SHEET_LAYOUTS, as the laws expand them again. */
    private fun sheetCases(): List<SheetCase> {
        val references = (referenceDirections + tiltedReferenceDirections).map { SheetCase(it.file, stamped(it), familyOf(it)) } + editorialRule
        val only = System.getenv("LAW_SHEET_ONLY")?.split(',')?.toSet()
        val folder = System.getenv("LAW_SHEET_LAYOUTS") ?: return references.filter { only == null || it.file in only }
        val saved = Files.list(Path.of(folder)).use { list -> list.filter { it.fileName.toString().endsWith(".json") }.sorted().toList() }

        return (references + saved.mapNotNull { file ->
            val layout = studioJson.decodeFromString(MadeLayout.serializer(), Files.readString(file))
            val plan = (decodePlan(layout.plan.toString(), PlanForm.STORED) as? PlanResult.Ok<LayoutPlan>)?.value ?: return@mapNotNull null
            val direction = plan.direction ?: return@mapNotNull null
            val name = layout.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

            SheetCase("strideon-" + name, DirectedAnswer(layout.name, layout.idea, direction), plan.type)
        }).filter { only == null || it.file in only }
    }

    @Test
    fun `each reference direction's expanded plan is built at every built-in size, raw and as the studio corrects it, and drawn to build law-sheets`() {
        Files.createDirectories(sheetFolder)
        val failed = mutableListOf<String>()

        for (case in sheetCases()) {
            val answer = case.answer
            val id = "law-${case.file}"

            for (kind in kinds) {
                val expansion = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, case.family, kind.pictureKind, roleColorsOf(brand.tokens)))

                assertEquals(emptyList(), checkPlan(expansion.plan), case.file + kind.word)

                lawNotes.appendLine("== $id${kind.word}")
                expansion.notes.forEach { lawNotes.appendLine("  ${it.shape?.word ?: "plan"}: ${it.sentence}") }

                val raw = assertIs<PlanResult.Ok<Template>>(compilePlan(expansion.plan, id), case.file + kind.word).value
                val studio = judged(expansion.plan, id, kind)
                phase = "$id${kind.word} raw"
                val rawTiles = tilesOf(kind, raw) { "" }
                phase = "$id${kind.word} corrected"
                val studioTiles = tilesOf(kind, studio.accepted.template) { short(studio, it) }

                failed += (rawTiles.map { "raw " to it } + studioTiles.map { "corrected " to it })
                    .filter { it.second.image == null }
                    .map { "${it.first}${case.file}${kind.word} ${it.second.format.id}: ${it.second.note}" }

                val title = "${answer.name} (${case.file}): the laws' plan on ${brand.kit.brand.name}, ${product.name}"
                val name = "law-${case.file}${kind.word}"
                writeFlat(sheetFolder.resolve("${name}-raw.png"), contactSheet(listOf(SheetSection("${title}, as written", rawTiles))))
                val corrected = SheetSection("${title}, as the studio corrects it", studioTiles)

                writeFlat(sheetFolder.resolve("${name}.png"), contactSheet(listOf(corrected)))
                Files.writeString(sheetFolder.resolve("${name}-findings.txt"), report(studio))

                println("law findings ${name}\n${report(studio)}")

                for (note in expansion.notes)
                    println("law note ${case.file}${kind.word} ${note.shape}: ${note.sentence}")
            }
        }

        Files.writeString(sheetFolder.resolve("law-words.txt"), words.toString())
        Files.writeString(sheetFolder.resolve("law-corners.txt"), corners.toString())
        Files.writeString(sheetFolder.resolve("law-notes.txt"), lawNotes.toString())
        assertEquals(emptyList(), failed)
    }
}
