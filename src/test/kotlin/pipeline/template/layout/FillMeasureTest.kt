package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.HAlign
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.isBannerSlot
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.freeCells
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.plan.visibleCells
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * A measuring harness, not a check: for every system plan and every plan file of the folders named by proofset.plans
 * (several joined by "|"), built for the first split example of Larkwell and of MigaSol at every preset size, it writes
 * build/fill-report.txt (one line per build) with how much of the frame the words, the picture and the empty bands
 * take. Nothing is asserted; it is skipped unless proofset.sheets is set. With proofset.plans.fill set, every plan is
 * built twice, as written and after the fill (fillPlan), under the names "plan" and "plan@fill"; build/fill-medians.txt
 * then holds the median of five measures for each group of plans (the plans of the folders, and the system plans) and
 * size class, before and after, and the filled plans of the folders are written as JSON to build/filled-plans/ so that
 * SystemSheetTest can draw them (-Dproofset.plans=build/filled-plans).
 *
 *     ./gradlew test --tests 'FillMeasureTest' -Dproofset.sheets=1 -Dproofset.plans.fill=1 -Dproofset.plans=C:/a|C:/b --console=plain
 */
class FillMeasureTest {
    private val header = listOf(
        "plan",
        "brand",
        "format",
        "class",
        "hlPx",
        "hlMinPx",
        "hlMaxPx",
        "hlAtMax",
        "hlLines",
        "hl/u",
        "hlBox/H",
        "stackBox/H",
        "used/H",
        "slackPx",
        "slack%box",
        "above",
        "between",
        "below",
        "win%",
        "prod/H",
        "emptyBandH%",
        "bandAt/H",
        "emptyBandW%",
        "emptyBandH%noDev",
        "bandInSafeH%",
        "voidInSafe%",
        "legalEdge/H",
        "legalRowWaste/H",
        "secAtMin",
        "badge",
        "dropped",
        "squeezed",
        "stripSlots",
        "wordsX0/W",
        "wordsX1/W",
        "winX/W",
        "winW/W",
        "logoX1/W",
        "prodX/W",
        "prodW/W",
        "devicesKept",
        "usedRows"
    )

    @Test
    fun `the fill of every plan is measured at every size`() {
        assumeTrue(System.getProperty("proofset.sheets") != null, "set -Dproofset.sheets=1 to measure the fill")
        val fillMode = System.getProperty("proofset.plans.fill") != null
        val folderPlans = mutableSetOf<String>()
        val plans = buildList {
            systemPlanIds.forEach { id -> add("system-$id" to Files.readString(Path.of("src/main/resources/layouts/systems/$id.json"))) }
            System.getProperty("proofset.plans")?.split('|')?.filter { it.isNotBlank() }?.forEach { folder ->
                Files.list(Path.of(folder)).use { s -> s.filter { it.fileName.toString().endsWith(".json") }.sorted().toList() }
                    .forEach { add(it.fileName.toString().removeSuffix(".json") to Files.readString(it)); folderPlans += it.fileName.toString().removeSuffix(".json") }
            }
        }
        val records = mutableListOf<Record>()
        val diagnostics = mutableListOf<String>()
        val examples = listOf(larkwell, migasol).map { brand -> splitExamples.first { it.brand === brand } }
        val rows = mutableListOf(header.joinToString("\t"))
        for ((name, text) in plans) {
            val id = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            when (val accepted = acceptPlan(text, id)) {
                is PlanRefused -> rows += "$name\tREFUSED\t" + accepted.problems.joinToString(" | ")
                is PlanOk -> {
                    val group = if (name in folderPlans) "model" else "system"
                    val filledBy = if (fillMode) examples.associateWith { example ->
                        val copy = listOf("en", "es-MX").associateWith { example.content(it) }
                        fillPlan(
                            accepted.value,
                            campaignMeter(builtInFormats(), copy, example.brand.tokens, exampleFonts)
                        )
                    } else emptyMap()
                    for ((example, f) in filledBy) {
                        for (shape in planShapes) {
                            val before = checkNotNull(accepted.value.plan.layouts[shape])
                            val after = checkNotNull(f.accepted.plan.layouts[shape])
                            val refused = f.refusals.filter { it.shape == shape }.joinToString(" | ") { "${it.step}: ${it.reason}" }
                            diagnostics += "$name\t${example.brand.id}\t${shape.name.lowercase()}\tpicture ${before.picture?.area?.visibleCells()}->${after.picture?.area?.visibleCells()} cells\twords ${before.text.area.h}->${after.text.area.h} rows\t" +
                                "legal row ${before.legal.area.y}->${after.legal.area.y}\tfree ${freeCells(before).size}->${freeCells(after).size}\t${refused.ifEmpty { "no refusal" }}"
                        }
                    }
                    if (fillMode && name in folderPlans) {
                        Files.createDirectories(Path.of("build/filled-plans"))
                        Files.writeString(
                            Path.of("build/filled-plans/$name.json"),
                            encodePlan(filledBy.getValue(examples.first()).accepted.plan)
                        )
                    }
                    val runs = examples.flatMap { example -> (listOf("" to accepted.value) + (filledBy[example]?.let { listOf("@fill" to it.accepted) } ?: emptyList())).map { (tag, run) -> Triple(tag, run, example) } }
                    for ((fillTag, run, example) in runs) for (locale in listOf("en", "es-MX")) {
                        val content = example.content(locale)
                        val ctx = example.context(locale)
                        val variants = if (fillMode) listOf("" to run.template) else
                            listOf(
                                "" to run.template,
                                "~V1" to secondariesAtMinimum(run.template, false),
                                "~V2" to secondariesAtMinimum(run.template, true)
                            )
                        for ((tag, template) in variants) {
                            for (format in builtInFormats()) {
                                val row = measure(
                                    name + fillTag + tag,
                                    example.brand.id + "/" + locale,
                                    template,
                                    format,
                                    content,
                                    ctx
                                )
                                rows += row.joinToString("\t")
                                if (row.size == header.size) records += Record(group, fillTag, row[3], header.zip(row).toMap() + ("free%" to freePercent(run, row[3])) + ("unusedRows" to unusedRows(run, row[3], header.zip(row).toMap())))
                            }
                        }
                    }
                }
            }
        }
        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of("build/fill-report.txt"), rows.joinToString("\n") + "\n")
        println("fill-report: ${rows.size - 1} rows written to build/fill-report.txt")
        if (fillMode) {
            Files.writeString(Path.of("build/fill-medians.txt"), medians(records))
            Files.writeString(Path.of("build/fill-steps.txt"), diagnostics.joinToString("\n") + "\n")
            Files.writeString(Path.of("build/fill-acceptance.txt"), acceptance(records))
        }
    }

    /** One measured build: the group of its plan, "" or "@fill", its size class, and every measure by its name. */
    private class Record(
        val group: String,
        val fill: String,
        val sizeClass: String,
        val values: Map<String, String>
    )

    /**
     * The share of the 144 cells of the plan's layout for [sizeClass] that lie in no area, in percent; "-" for the
     * banner shapes, which the plan does not write.
     */
    private fun freePercent(plan: AcceptedPlan, sizeClass: String): String {
        val shape = planShapes.firstOrNull { it.name.lowercase() == sizeClass } ?: return "-"
        val layout = plan.plan.layouts[shape] ?: return "-"
        return (freeCells(layout).size * 100.0 / 144).toString()
    }

    /**
     * The rows of the words area that the words' stack did not reach at this build: the area's height in rows less the
     * stack's used height in rows, never below zero; "-" for the banners.
     */
    private fun unusedRows(plan: AcceptedPlan, sizeClass: String, row: Map<String, String>): String {
        val shape = planShapes.firstOrNull { it.name.lowercase() == sizeClass } ?: return "-"
        val layout = plan.plan.layouts[shape] ?: return "-"
        val used = row["usedRows"]?.toDoubleOrNull() ?: return "-"
        return max(0.0, layout.text.area.h - used).toString()
    }

    private val measures = listOf(
        "free%",
        "win%",
        "emptyBandH%",
        "emptyBandW%",
        "legalEdge/H",
        "hl/short",
        "unusedRows"
    )

    /**
     * The acceptance lines: every build where the headline of the filled plan is smaller than before (there must be
     * none), and for each plan and shape the words' unused rows at the worst size before and after the fill.
     */
    private fun acceptance(records: List<Record>): String = buildString {
        val before = records.filter { it.fill == "" }.associateBy { it.values.getValue("plan") + "|" + it.values.getValue("brand") + "|" + it.values.getValue("format") }
        appendLine("headline smaller after the fill:")
        var smaller = 0
        for (after in records.filter { it.fill == "@fill" }) {
            val key = after.values.getValue("plan").removeSuffix("@fill") + "|" + after.values.getValue("brand") + "|" + after.values.getValue("format")
            val was = before[key]?.values?.get("hlPx")?.toDoubleOrNull() ?: continue
            val now = after.values["hlPx"]?.toDoubleOrNull() ?: continue
            if (now < was - 0.05) { smaller++; appendLine("  $key $was -> $now") }
        }
        appendLine("  $smaller builds")
        appendLine("unused rows of the words (plan, brand, shape): at the tightest size, where the words reach furthest (what a trim could still give back), and at the loosest size; before -> after")
        val keys = records.map { it.values.getValue("plan").removeSuffix("@fill") to it.values.getValue("brand").substringBefore('/') }.distinct()
        var tightestOver = 0
        for ((plan, brand) in keys) for (cls in planShapes.map { it.name.lowercase() }) {
            fun unused(fill: String, pick: (List<Double>) -> Double?) = records.filter {
                it.fill == fill && it.sizeClass == cls && it.values.getValue("plan").removeSuffix("@fill") == plan && it.values.getValue("brand").substringBefore('/') == brand
            }.mapNotNull { it.values["unusedRows"]?.toDoubleOrNull() }.let(pick)
            val tightB = unused("") { it.minOrNull() }
            val tightA = unused("@fill") { it.minOrNull() }
            if (tightA != null && tightA >= 1.0) tightestOver++
            appendLine("  $plan, $brand, $cls: tightest ${f(tightB, 1)} -> ${f(tightA, 1)}; loosest ${f(unused("") { it.maxOrNull() }, 1)} -> ${f(unused("@fill") { it.maxOrNull() }, 1)}")
        }
        appendLine("  shapes with one row or more unused at the tightest size after the fill: $tightestOver")
    }

    private fun median(values: List<Double>): Double? = values.sorted().let { if (it.isEmpty()) null else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

    /**
     * The number of [measure] in [record]: the headline's size over the shorter side of the frame, the legal line's
     * distance to the nearer edge in percent of the height, or the column as it is.
     */
    private fun value(record: Record, measure: String): Double? = when (measure) {
        "hl/short" -> {
            val (w, h) = record.values.getValue("format").split('x').map { it.toDouble() }
            record.values["hlPx"]?.toDoubleOrNull()?.div(min(w, h))
        }
        "legalEdge/H" -> record.values[measure]?.toDoubleOrNull()?.times(100)
        else -> record.values[measure]?.toDoubleOrNull()
    }

    /**
     * The median of each measure for each group and size class, before and after the fill. "hl/short" is the headline's
     * font size over the frame's shorter side (the capital height is about 0.7 of it).
     */
    private fun medians(records: List<Record>): String = buildString {
        appendLine("group\tclass\tbuilds\t" + measures.joinToString("\t") { "$it before\t$it after" })
        for (group in listOf("model", "system")) for (cls in listOf("skyscraper", "tall", "portrait", "square", "landscape", "wide", "strip")) {
            val mine = records.filter { it.group == group && it.sizeClass == cls }
            if (mine.isEmpty()) continue
            val cells = measures.map { measure ->
                listOf("", "@fill").joinToString("\t") { fill ->
                    val values = mine.filter { it.fill == fill }.mapNotNull { value(it, measure) }
                    median(values)?.let { String.format(Locale.ROOT, if (measure == "hl/short") "%.3f" else "%.1f", it) } ?: "-"
                }
            }
            appendLine("$group\t$cls\t${mine.count { it.fill == "" }}\t" + cells.joinToString("\t"))
        }
    }

    /**
     * An experiment, not a proposal in code: the template with the eyebrow, subheadline and button of the headline's
     * stack fixed at their own minimum (so that the fitter's one scale moves the headline alone), and with [dropSub]
     * the subheadline taken out of that stack as well.
     */
    private fun secondariesAtMinimum(template: Template, dropSub: Boolean): Template = template.copy(
        layouts = template.layouts.mapValues { (_, layout) ->
            layout.copy(stacks = layout.stacks.map { stack ->
                if (stack.items.none { it.slot == "headline" }) stack else stack.copy(
                    items = stack.items.filter { !(dropSub && it.slot == "subheadline") }.map { item ->
                        if (item.slot in setOf("eyebrow", "subheadline", "cta")) item.copy(style = item.style.copy(maxSize = item.style.minSize)) else item
                    }
                )
            })
        }
    )

    private fun f(value: Double?, digits: Int = 2): String = value?.let { String.format(Locale.ROOT, "%.${digits}f", it) } ?: "-"

    private fun pct(value: Double?): String = value?.let { String.format(Locale.ROOT, "%.0f", it * 100) } ?: "-"

    private fun measure(
        plan: String,
        brand: String,
        template: Template,
        format: Format,
        content: CreativeContent,
        ctx: RenderContext
    ): List<String> {
        val shape = aspectClassOf(format)
        val lead = listOf(plan, brand, "${format.width}x${format.height}", shape.name.lowercase())
        val built = buildDocument(template, format, content, ctx.tokens, exampleFonts)
        if (built is Failed) return lead + "FAILED ${built.failure.slot}: ${built.failure.reason}"
        val doc = (built as Built).document
        val frame = frameOf(format)
        val w = frame.width
        val h = frame.height
        val layout = template.layouts.getValue(shape)
        val layers = doc.layers
        val texts = layers.filterIsInstance<TextLayer>()
        val head = texts.firstOrNull { it.slot == "headline" }
        val headItem = layout.stacks.flatMap { it.items }.first { it.slot == "headline" }
        val headMax = max(sizeFloors.getValue("headline"), frame.length(headItem.style.maxSize))
        val headMin = max(sizeFloors.getValue("headline"), frame.length(headItem.style.minSize))
        val headLines = head?.let { measureText(
            it.text,
            it.font,
            it.fontSize,
            it.width,
            ctx,
            it.lineHeight,
            it.letterSpacing,
            null,
            it.transform
        )?.lines }
        val main = layout.stacks.first { stack -> stack.items.any { it.slot == "headline" } }
        val logo = layers.filterIsInstance<LogoLayer>().firstOrNull()?.let { Box(it.x, it.y, it.width, it.height) }
        val stackBox = intersect(frame.box(main.box), frame.safe)?.let { belowLogoLike(it, logo, frame.u) }
        val slots = main.items.map { it.slot }.toSet()
        val inStack = layers.filter { it.slot in slots && (it is TextLayer || it is CtaLayer) }.sortedBy { it.y }
        val top = inStack.minOfOrNull { it.y }
        val bottom = inStack.maxOfOrNull { it.y + it.height }
        val used = if (top != null && bottom != null) bottom - top else null
        val slack = if (stackBox != null && used != null) stackBox.height - used else null
        val above = if (stackBox != null && top != null) top - stackBox.y else null
        val below = if (stackBox != null && bottom != null) stackBox.y + stackBox.height - bottom else null
        val between = if (used != null) used - inStack.sumOf { it.height } else null
        val window = layers
            .filterIsInstance<ImageLayer>()
            .firstOrNull { it.slot == "backdrop" || it.slot == "hero" }
            ?.let { clip(Box(it.x, it.y, it.width, it.height), w, h) }
        val product = layers.filterIsInstance<ImageLayer>().firstOrNull { it.slot == "product" }
        val legal = texts.firstOrNull { it.slot == "legal" }
        val obstacles = layers.mapNotNull { obstacle(it, ctx, w, h, devices = true) }
        val content0 = layers.mapNotNull { obstacle(it, ctx, w, h, devices = false) }
        val legalStack = layout.stacks.firstOrNull { stack -> stack.items.any { it.slot == "legal" } && stack.items.none { it.slot == "headline" } }
        val legalBox = legalStack?.let { intersect(frame.box(it.box), frame.safe) }
        val legalWaste = if (legal != null && legalBox != null) (legalBox.height - legal.height) / h else null
        val secondaries = inStack.filterIsInstance<TextLayer>().filter { it.slot != "headline" }
        val secAtMin = if (secondaries.isEmpty()) "-" else "${secondaries.count { s -> s.fit?.let { s.fontSize <= it.minSize + 0.01 } == true }}/${secondaries.size}"
        val wordBoxes = layers.filter { it is TextLayer || it is CtaLayer }.mapNotNull { obstacle(it, ctx, w, h, devices = false) }
        val wordsX0 = wordBoxes.minOfOrNull { it.x }?.div(w)
        val wordsX1 = wordBoxes.maxOfOrNull { it.x + it.width }?.div(w)
        val badge = if (layers.any { it is BadgeLayer }) {
            "shown"
        } else {
            doc.origin?.dropped?.firstOrNull { it.slot == "badge" }?.reason ?: "none in content"
        }
        val stripSlots = if (shape.name == "STRIP" || shape.name == "WIDE") layers.mapNotNull { it.slot }.filter { it != "background" && !isBannerSlot(it) }.joinToString("+") else ""
        return lead + listOf(
            f(head?.fontSize, 1), f(headMin, 1), f(headMax, 1), if (head != null && head.fontSize >= headMax - 0.01) "yes" else "no", headLines?.toString() ?: "-",
            f(head?.fontSize?.div(frame.u), 3), pct(head?.height?.div(h)), pct(stackBox?.height?.div(h)), pct(used?.div(h)), f(slack, 0), pct(slack?.let { s -> stackBox?.height?.let { s / it } }),
            f(above, 0), f(between, 0), f(below, 0), pct(window?.let { it.width * it.height / (w * h) }), pct(product?.height?.div(h)),
            pct(largestGap(obstacles.map { it.y to it.y + it.height }, h) / h), f(gapStart(obstacles.map { it.y to it.y + it.height }, h) / h), pct(largestGap(obstacles.map { it.x to it.x + it.width }, w) / w),
            pct(largestGap(content0.map { it.y to it.y + it.height }, h) / h),
            pct(largestGapIn(obstacles.map { it.y to it.y + it.height }, frame.safe.y, frame.safe.y + frame.safe.height) / h), pct(voidShare(obstacles, frame.safe)),
            f(legal?.let { min(it.y, h - it.y - it.height) / h }, 3), f(legalWaste), secAtMin, badge,
            doc.origin?.dropped?.joinToString(";") { "${it.slot}(${it.reason})" }.orEmpty().ifEmpty { "-" },
            doc.origin
                ?.squeezed
                ?.joinToString(";") { "${it.slot} ${f(it.size, 1)}<${f(it.minimum, 1)}" }
                .orEmpty()
                .ifEmpty { "-" },
            stripSlots,
            f(wordsX0),
            f(wordsX1),
            f(window?.x?.div(w)),
            f(window?.width?.div(w)),
            f(logo?.let { (it.x + it.width) / w }),
            f(product?.x?.div(w)),
            f(product?.width?.div(w)),
            layers.count { it is ShapeLayer && isBannerSlot(it.slot) }.toString(),
            f(used?.let { it / (h / 12) }, 3)
        )
    }

    /**
     * The engine's rule for a column under the logo (LayoutStacks.kt belowLogo, first try only), read from the logo
     * layer's box.
     */
    private fun belowLogoLike(box: Box, logo: Box?, u: Double): Box {
        if (logo == null) return box
        val sideways = box.x < logo.x + logo.width && logo.x < box.x + box.width
        val bottom = logo.y + logo.height + 0.025 * u
        if (!sideways || box.y >= bottom || box.y + box.height <= logo.y) return box
        return Box(box.x, bottom, box.width, box.y + box.height - bottom)
    }

    private fun clip(box: Box, w: Double, h: Double): Box? = intersect(box, Box(0.0, 0.0, w, h))

    /**
     * What a layer occupies for the empty-band measure: the ink extent of a text, the box of anything else; a shape
     * only when it is a device (under a quarter of the frame).
     */
    private fun obstacle(layer: Layer, ctx: RenderContext, w: Double, h: Double, devices: Boolean): Box? = when (layer) {
        is TextLayer -> {
            val ink = measureText(
                layer.text,
                layer.font,
                layer.fontSize,
                layer.width,
                ctx,
                layer.lineHeight,
                layer.letterSpacing,
                null,
                layer.transform
            )?.width ?: layer.width
            val x = when (layer.align) {
                HAlign.LEFT -> layer.x
                HAlign.CENTER -> layer.x + (layer.width - ink) / 2
                HAlign.RIGHT -> layer.x + layer.width - ink
            }
            clip(Box(x, layer.y, ink, layer.height), w, h)
        }
        is ShapeLayer -> if (devices && layer.slot != "background" && layer.width * layer.height < 0.25 * w * h) clip(Box(layer.x, layer.y, layer.width, layer.height), w, h) else null
        is ImageLayer, is CtaLayer, is LogoLayer, is BadgeLayer -> clip(Box(layer.x, layer.y, layer.width, layer.height), w, h)
        else -> null
    }

    /** Where the largest gap of [largestGap] starts. */
    private fun gapStart(intervals: List<Pair<Double, Double>>, length: Double): Double {
        val sorted = intervals
            .map { (a, b) -> a.coerceIn(0.0, length) to b.coerceIn(0.0, length) }
            .filter { it.second > it.first }
            .sortedBy { it.first }
        var cursor = 0.0
        var best = -1.0
        var at = 0.0
        for ((a, b) in sorted) {
            if (a - cursor > best) {
                best = a - cursor
                at = cursor
            }
            cursor = max(cursor, b)
        }
        return if (length - cursor > best) cursor else at
    }

    /** The largest gap of [intervals] between [from] and [to]. */
    private fun largestGapIn(intervals: List<Pair<Double, Double>>, from: Double, to: Double): Double =
        largestGap(intervals.map { (a, b) -> (a - from) to (b - from) }, to - from)

    /** The share of [area] that no box of [boxes] covers, sampled on a 120 by 120 grid. */
    private fun voidShare(boxes: List<Box>, area: Box): Double {
        val n = 120
        var empty = 0
        for (i in 0 until n) for (j in 0 until n) {
            val x = area.x + (i + 0.5) * area.width / n
            val y = area.y + (j + 0.5) * area.height / n
            if (boxes.none { x >= it.x && x <= it.x + it.width && y >= it.y && y <= it.y + it.height }) empty++
        }
        return empty.toDouble() / (n * n)
    }

    private fun largestGap(intervals: List<Pair<Double, Double>>, length: Double): Double {
        val sorted = intervals
            .map { (a, b) -> a.coerceIn(0.0, length) to b.coerceIn(0.0, length) }
            .filter { it.second > it.first }
            .sortedBy { it.first }
        var cursor = 0.0
        var best = 0.0
        for ((a, b) in sorted) {
            if (a > cursor) best = max(best, a - cursor)
            cursor = max(cursor, b)
        }
        return max(best, length - cursor)
    }
}
