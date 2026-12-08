package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.overlapProblems
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Badge
import io.github.clacy44.creative.pipeline.template.plan.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.Button
import io.github.clacy44.creative.pipeline.template.plan.FillRole
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.MAX_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.MAX_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.MAX_TILT
import io.github.clacy44.creative.pipeline.template.plan.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.MIN_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.MIN_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.examplePlanText
import io.github.clacy44.creative.pipeline.template.plan.minimumButtonArea
import io.github.clacy44.creative.pipeline.template.plan.minimumLegalArea
import io.github.clacy44.creative.pipeline.template.plan.minimumTextArea
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * Plans drawn at random within the declared ranges (a fixed seed, edges favored), sent through the whole gate as text
 * (decode, check, compile), then built at every preset and at the extremes of the format range with several kinds of
 * copy. Nothing that passes the checks may make the compiler or the engine throw, give a non-finite or empty layer, an
 * invalid document, or take longer than the bound; the same plan always compiles to the same text. Mutated answers
 * never make the gate throw.
 */
@Tag("slow")
class PlanGeneratorTest {
    private val planCount = 80
    private val seed = 20261205L
    private val r = Random(seed)

    private fun e(lo: Int, hi: Int): Int = when (r.nextInt(5)) { 0 -> lo; 1 -> hi; else -> r.nextInt(lo, hi + 1) }
    private inline fun <reified T : Enum<T>> pick(): T = enumValues<T>().let { it[r.nextInt(it.size)] }
    private val friendly = listOf(Role.PRIMARY, Role.ACCENT, Role.SURFACE, Role.INK)
    private fun role(): Role = if (r.nextInt(10) == 0) Role.SECONDARY else friendly[r.nextInt(friendly.size)]

    private fun placed(minW: Int, minH: Int): Area {
        val w = e(minW, GRID); val h = e(minH, GRID)
        return Area(e(0, GRID - w), e(0, GRID - h), w, h)
    }

    private fun Area.touches(o: Area) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h

    private fun apart(minW: Int, minH: Int, others: List<Area>): Area? =
        (1..80).firstNotNullOfOrNull { placed(minW, minH).takeIf { a -> others.none { a.touches(it) } } }

    private fun pictureArea() = Area(e(-3, GRID - 1), e(-3, GRID - 1), e(2, 18), e(2, 18))
    private fun looseArea() = Area(e(-6, GRID - 1), e(-6, GRID - 1), e(1, 24), e(1, 24))

    /** A panel area that holds [a], grown by a random margin and kept inside the panel ranges. */
    private fun around(a: Area): Area {
        val left = r.nextInt(0, 3); val top = r.nextInt(0, 3); val right = r.nextInt(0, 3); val bottom = r.nextInt(0, 3)
        val x = (a.x - left).coerceAtLeast(-6); val y = (a.y - top).coerceAtLeast(-6)
        return Area(x, y, (a.x + a.w + right - x).coerceAtMost(24), (a.y + a.h + bottom - y).coerceAtMost(24))
    }

    private fun shapeLayout(shape: AspectClass): ShapeLayout {
        val text = placed(minimumTextArea.getValue(shape).cols, minimumTextArea.getValue(shape).rows)
        val legal = apart(minimumLegalArea.getValue(shape).cols, minimumLegalArea.getValue(shape).rows, listOf(text)) ?: placed(4, 1)
        val button = if (r.nextBoolean()) null else apart(minimumButtonArea.getValue(shape).cols, minimumButtonArea.getValue(shape).rows, listOf(text, legal))
        val copy = listOfNotNull(text, legal, button)
        val picture = if (r.nextInt(4) == 0) null else Picture(pictureArea(), pick(), pick(), e(MIN_ZOOM, MAX_ZOOM))
        val panels = mutableListOf<Panel>()
        val count = e(0, MAX_PANELS)
        // Carriers first, for the copy areas the picture touches, then other panels.
        for (area in copy.shuffled(r)) {
            if (panels.size >= count) break
            val onPicture = picture != null && picture.area.touches(area)
            if (onPicture || r.nextInt(3) == 0) {
                panels += Panel(if (r.nextBoolean()) PanelShape.RECT else PanelShape.ROUNDED, if (r.nextBoolean()) area else around(area), friendly[r.nextInt(4)], 100, onPicture || r.nextBoolean())
            }
        }
        while (panels.size < count) {
            val mode = r.nextInt(4)
            val area = if (mode == 0 && picture != null) {
                picture.area.copy(x = picture.area.x.coerceAtLeast(-6), y = picture.area.y.coerceAtLeast(-6))
            } else {
                (1..40).map { looseArea() }.firstOrNull { p -> copy.none { p.touches(it) } } ?: looseArea()
            }
            panels += Panel(pick(), area, role(), e(MIN_OPACITY, MAX_OPACITY), if (mode == 0) true else r.nextBoolean())
        }
        val badge = if (shape == AspectClass.SKYSCRAPER || r.nextBoolean()) null else (apart(1, 1, copy) ?: placed(1, 1)).let {
            Badge(it, pick(), pick(), e(-MAX_TILT, MAX_TILT))
        }
        return ShapeLayout(
            background = role(), panels = panels.shuffled(r).let { if (r.nextBoolean()) it else panels }, picture = picture,
            text = TextBlock(text, pick(), pick(), pick(), pick()), button = Button(button, pick(), pick(), pick()),
            legal = LegalBlock(legal), logo = PlanLogo(pick(), pick()), badge = badge
        )
    }

    private val nameStart = buildList {
        addAll('A'..'Z')
        addAll('a'..'z')
        addAll('0'..'9')
    }
    private val nameRest = nameStart + listOf(' ', '\'', '&', '-')
    private fun name(): String {
        val n = e(MIN_NAME_LENGTH, MAX_NAME_LENGTH)
        return buildString { append(nameStart[r.nextInt(nameStart.size)]); repeat(n - 1) { append(nameRest[r.nextInt(nameRest.size)]) } }
    }
    private val ideaChars = (' '..'~').toList() + listOf('é', 'ñ', '¿', '—', '“', '”', '中', '\u00A0')
    private fun idea(): String = buildString { repeat(e(0, MAX_IDEA_LENGTH)) { append(ideaChars[r.nextInt(ideaChars.size)]) } }

    /**
     * Per shape: draw until the shape passes the checks on its own (up to a bound), so most plans reach the compiler.
     */
    private fun passingShape(shape: AspectClass, stats: MutableMap<String, Int>): ShapeLayout {
        var last: ShapeLayout? = null
        repeat(400) {
            val candidate = shapeLayout(shape)
            last = candidate
            val problems = checkPlan(examplePlan.withShape(shape) { candidate })
            if (problems.isEmpty()) return candidate
            val key = problems.first().substringAfter(' ').replace(Regex("[0-9-]+"), "#").take(70)
            stats[key] = (stats[key] ?: 0) + 1
        }
        return last!!
    }

    private val extremeFormats: List<Format> = listOf(
        customFormat(16, 16),
        customFormat(16, 4096),
        customFormat(4096, 4096),
        customFormat(4096, 1862),
        customFormat(1433, 4096),
        customFormat(1434, 4096),
        customFormat(2662, 4096),
        customFormat(2663, 4096),
        customFormat(3686, 4096),
        customFormat(3687, 4096),
        customFormat(4096, 3151),
        customFormat(4096, 3150),
        customFormat(16, 46),
        customFormat(16, 24),
        customFormat(24, 16),
        customFormat(100, 300),
        customFormat(17, 31),
        customFormat(29, 16),
        customFormat(300, 250),
        customFormat(160, 600)
    )
    private val presets = builtInFormats()
    private val allFormats = presets + extremeFormats

    private fun contents(n: Int): List<Pair<String, CreativeContent>> {
        val brand = exampleBrands[n % 2]
        val locale = exampleLocales[(n / 2) % 2]
        val base = brand.content(brand.products.first(), locale)
        return listOf(
            "example" to base,
            "limit" to limitCopy(base),
            "limit-MW" to limitCopy(base, capitals = false),
            "no-hero" to base.copy(hero = null),
            "legal-required" to base.copy(legalRequired = true),
            "bare" to CreativeContent(base.productId, locale, "H"),
            "long-legal-badge" to base.copy(legal = "L ".repeat(250).trim(), badge = listOf("X".repeat(24), "Y".repeat(24), "Z".repeat(24)))
        )
    }

    private val findings = mutableListOf<String>()
    private val findingCounts = linkedMapOf<String, Int>()
    private fun finding(kind: String, plan: LayoutPlan?, detail: String) {
        val key = kind + " " + detail.substringAfter(": ", detail).replace(Regex("[0-9.]+"), "#").take(140)
        val seen = findingCounts[key]
        findingCounts[key] = (seen ?: 0) + 1
        if (seen == null && findings.size < 60) findings += "[$kind] $detail" + (plan?.let { "\n  PLAN: " + encodePlan(it) } ?: "")
    }

    private fun buildOne(
        tag: String,
        plan: LayoutPlan,
        template: Template,
        format: Format,
        label: String,
        content: CreativeContent,
        brandIndex: Int,
        stats: MutableMap<String, Int>
    ) {
        val brand = exampleBrands[brandIndex]
        val started = System.nanoTime()
        try {
            when (val result = buildDocument(template, format, content, brand.tokens, exampleFonts)) {
                is Failed -> {
                    stats["built.failed"] = (stats["built.failed"] ?: 0) + 1
                    val key = "fail " + aspectClassOf(format).name + " " + result.failure.slot + ": " + result.failure.reason.replace(Regex("[0-9.]+"), "#").take(80)
                    stats[key] = (stats[key] ?: 0) + 1
                }
                is Built -> {
                    stats["built.ok"] = (stats["built.ok"] ?: 0) + 1
                    val doc = result.document
                    val invalid = validateDocument(doc)
                    if (invalid.isNotEmpty()) finding(
                        "invalid-document",
                        plan,
                        "$tag ${format.id} $label: " + invalid.take(3)
                    )
                    for (layer in doc.layers) {
                        if (!(layer.x.isFinite() && layer.y.isFinite() && layer.width.isFinite() && layer.height.isFinite()) || layer.width <= 0 || layer.height <= 0) {
                            finding("bad-geometry", plan, "$tag ${format.id} $label: ${layer.id} ${layer.x},${layer.y} ${layer.width}x${layer.height}")
                        }
                    }
                    val ctx = RenderContext(
                        brand.tokens,
                        exampleFonts,
                        brand.images,
                        Locale.forLanguageTag(content.locale)
                    )
                    for (layer in doc.layers) measureLayer(layer, ctx)
                    overlapProblems(doc, ctx, format)
                    encodeDocument(doc)
                }
            }
        } catch (t: Throwable) {
            finding("THROW", plan, "$tag ${format.id} ${format.width}x${format.height} $label: ${t::class.qualifiedName}: ${t.message?.take(200)}")
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        if (ms > 2_000) finding("SLOW", plan, "$tag ${format.id} $label: $ms ms")
        val bucket = "time.max.ms"
        if (ms > (stats[bucket] ?: 0)) stats[bucket] = ms.toInt()
    }

    @Test
    fun `a full-width badge on the story keeps the engine from throwing`() {
        // The example plan with one change: the tall badge is a pill across the whole bottom row. It passes every
        // check.
        val plan = examplePlan.withShape(AspectClass.TALL) { it.copy(badge = Badge(Area(0, 11, 12, 1), BadgeStyle.PILL, FillRole.PRIMARY, 0)) }
        val template = (acceptPlan(encodePlan(plan), "made-badge") as PlanOk).value.template
        val brand = exampleBrands.first()
        for (format in builtInFormats()) buildDocument(
            template,
            format,
            brand.content(brand.products.first(), "en"),
            brand.tokens,
            exampleFonts
        )
    }

    @Test
    fun `random plans that pass the checks never make the compiler or the engine throw`() {
        val stats = sortedMapOf<String, Int>()
        val refusalStats = mutableMapOf<String, Int>()
        val t0 = System.nanoTime()
        var proofs = 0
        var maxProofMs = 0L
        for (n in 0 until planCount) {
            val layouts = planShapes.associateWith { passingShape(it, refusalStats) }
            val plan = LayoutPlan(
                name(),
                idea(),
                pick(),
                PlanLayouts(
                    layouts.getValue(AspectClass.SKYSCRAPER),
                    layouts.getValue(AspectClass.TALL),
                    layouts.getValue(AspectClass.PORTRAIT),
                    layouts.getValue(AspectClass.SQUARE),
                    layouts.getValue(AspectClass.LANDSCAPE)
                )
            )
            // The plan as text, as a model would send it, through the whole gate.
            val text = encodePlan(plan)
            val accepted = try { acceptPlan(text, "made-fuzz") } catch (t: Throwable) { finding("THROW-accept", plan, "${t::class.qualifiedName}: ${t.message}"); continue }
            val checks = checkPlan(plan)
            when (accepted) {
                is PlanRefused -> {
                    stats["plan.refused"] = (stats["plan.refused"] ?: 0) + 1
                    if (checks.isEmpty()) finding("CHECKS-PASS-BUT-REFUSED", plan, accepted.problems.toString())
                    // An unchecked plan must still never make the compiler throw.
                    try { compilePlan(plan, "made-fuzz") } catch (t: Throwable) { finding("THROW-compile-unchecked", plan, "${t::class.qualifiedName}: ${t.message}") }
                    continue
                }
                is PlanOk -> stats["plan.accepted"] = (stats["plan.accepted"] ?: 0) + 1
            }
            val template = accepted.value.template
            if (templateProblems(template).isNotEmpty()) finding(
                "TEMPLATE-PROBLEMS",
                plan,
                templateProblems(template).take(3).toString()
            )
            val again = compilePlan(plan, "made-fuzz")
            if (again !is PlanOk || encodeTemplate(again.value) != encodeTemplate(template)) finding(
                "NOT-DETERMINISTIC",
                plan,
                ""
            )
            if (decodePlan(text).let { it !is PlanOk || it.value != plan }) finding("ROUNDTRIP", plan, "")
            val variants = contents(n)
            val formats = if (n < 4) allFormats else List(6) { allFormats[r.nextInt(allFormats.size)] }
            val cases = if (n < 4) variants.indices.toList() else List(2) { r.nextInt(variants.size) }
            for (format in formats) for (c in cases) buildOne(
                "plan#$n",
                plan,
                template,
                format,
                variants[c].first,
                variants[c].second,
                n % 2,
                stats
            )
            if (n % 40 == 0) {
                val p0 = System.nanoTime()
                try {
                    val proof = runBlocking { proveTemplate(template, proofCampaignOf(exampleBrands[n % 2])) }
                    stats[if (proof.passed) "proof.passed" else "proof.failed"] = (stats[if (proof.passed) "proof.passed" else "proof.failed"] ?: 0) + 1
                    if (proof.problems.any { "the layout engine stopped" in it }) finding(
                        "PROOF-ENGINE-STOPPED",
                        plan,
                        proof.problems.filter { "stopped" in it }.take(2).toString()
                    )
                } catch (t: Throwable) { finding("THROW-proof", plan, "${t::class.qualifiedName}: ${t.message}") }
                val pm = (System.nanoTime() - p0) / 1_000_000
                proofs++
                if (pm > maxProofMs) maxProofMs = pm
                if (pm > 30_000) finding("SLOW-proof", plan, "$pm ms")
            }
        }
        val seconds = (System.nanoTime() - t0) / 1e9
        val report = buildString {
            appendLine("seed=$seed plans=$planCount seconds=${"%.1f".format(Locale.ROOT, seconds)} proofs=$proofs maxProofMs=$maxProofMs")
            appendLine("FINDING KINDS (${findingCounts.size})")
            findingCounts.forEach { (k, v) -> appendLine("  $v\t$k") }
            appendLine("FIRST OF EACH (${findings.size})")
            findings.forEach { appendLine(it) }
            appendLine("STATS")
            stats.entries.sortedByDescending { it.value }.forEach { appendLine("  ${it.value}\t${it.key}") }
            appendLine("SHAPE REFUSALS WHILE DRAWING (top 25)")
            refusalStats.entries.sortedByDescending { it.value }.take(25).forEach { appendLine("  ${it.value}\t${it.key}") }
        }
        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of("build/plan-generator-report.txt"), report)
        assertTrue(findings.none { it.startsWith("[THROW") || it.startsWith("[SLOW") || it.startsWith("[NOT-") || it.startsWith("[TEMPLATE") || it.startsWith("[CHECKS-PASS") || it.startsWith("[invalid") || it.startsWith("[bad-") || it.startsWith("[PROOF-") || it.startsWith("[ROUNDTRIP") }, report.take(20000))
    }

    @Test
    fun `mutated answers never make the gate throw`() {
        val base = examplePlanText
        val pieces = listOf(
            "{",
            "}",
            "[",
            "]",
            ",",
            ":",
            "\"",
            "0",
            "-",
            "9".repeat(30),
            "null",
            "true",
            "1e5",
            "\\u0000",
            " ",
            "\n",
            "\"x\":1,",
            "[]",
            "{}"
        )
        var accepted = 0
        var maxMs = 0L
        val failures = mutableListOf<String>()
        repeat(3_000) { i ->
            val sb = StringBuilder(base)
            repeat(1 + r.nextInt(4)) {
                val at = r.nextInt(sb.length + 1)
                when (r.nextInt(3)) {
                    0 -> sb.insert(at, pieces[r.nextInt(pieces.size)])
                    1 -> if (sb.isNotEmpty()) sb.deleteCharAt(at.coerceAtMost(sb.length - 1))
                    else -> { val len = r.nextInt(1, 40); val from = r.nextInt(sb.length); sb.insert(at, sb.substring(from, (from + len).coerceAtMost(sb.length))) }
                }
            }
            val text = sb.toString()
            val t = System.nanoTime()
            try {
                if (acceptPlan(text, "made-fuzz") is PlanOk) accepted++
            } catch (e: Throwable) {
                if (failures.size < 20) failures += "#$i ${e::class.qualifiedName}: ${e.message?.take(160)}"
            }
            val ms = (System.nanoTime() - t) / 1_000_000
            if (ms > maxMs) maxMs = ms
        }
        Files.createDirectories(Path.of("build"))
        Files.writeString(
            Path.of("build/plan-generator-mutated.txt"),
            "accepted=$accepted maxMs=$maxMs\n" + failures.joinToString("\n")
        )
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
