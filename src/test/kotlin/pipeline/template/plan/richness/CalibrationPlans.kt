package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isFade
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.nameWithoutExtension
import kotlin.test.assertIs

/** The group of the four plans the studio's systems are made of. */
internal const val SYSTEM_GROUP = "system"

/** The group of the four worked plans. */
internal const val WORKED_GROUP = "worked"

/** The group of the four built-in plans. */
internal const val BUILT_IN_GROUP = "built-in"

/** The group of the example plan. */
internal const val EXAMPLE_GROUP = "example"

/** The group of the plans a model wrote. */
internal const val MODEL_GROUP = "model"

private const val LAYOUTS = "src/main/resources/layouts"
private const val MODEL_FOLDER = "src/test/resources/richness-calibration/model"
private const val MODEL_TABLE = "src/test/resources/richness-calibration/model.csv"

/**
 * One plan of the calibration: its [id] (the file's name), the [group] it belongs to, and the plan as the studio accepts
 * it. A plan a model wrote has its prompt version in [promptVersion] and the job it was written for in [jobId].
 */
internal class CalibrationPlan(
    val id: String,
    val group: String,
    val accepted: AcceptedPlan,
    val promptVersion: Int? = null,
    val jobId: String? = null
) {

    /** The family the plan builds on. */
    val family: String = accepted.plan.type.name.lowercase()
}

/** Every plan of the calibration: the four systems, four worked, four built-in, the example plan and the model's. */
internal fun calibrationPlans(): List<CalibrationPlan> {
    val fixed = listOf(
        SYSTEM_GROUP to "systems",
        WORKED_GROUP to "worked",
        BUILT_IN_GROUP to "built-in"
    ).flatMap { (group, folder) ->
        Files.list(Path.of("$LAYOUTS/$folder")).use { files -> files.sorted().toList() }.map { read(it, group) }
    }
    val example = read(Path.of("$LAYOUTS/example-plan.json"), EXAMPLE_GROUP)
    val rows = Files.readAllLines(Path.of(MODEL_TABLE)).drop(1).filter { it.isNotBlank() }
        .associate { line -> line.split(",").let { it[0] to (it[2].toInt() to it[3]) } }
    val model = Files.list(Path.of(MODEL_FOLDER)).use { files -> files.sorted().toList() }.map {
        val (version, job) = rows.getValue(it.nameWithoutExtension)

        read(it, MODEL_GROUP, version, job)
    }

    return fixed + example + model
}

private fun read(file: Path, group: String, promptVersion: Int? = null, jobId: String? = null): CalibrationPlan {
    val id = file.nameWithoutExtension
    val accepted = assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(planText(file.toString()), id), id).value

    return CalibrationPlan(id, group, accepted, promptVersion, jobId)
}

/** Whether a word is a plain rectangle, a rounded one or a fade: not a device. */
private fun PanelShape.isPlain(): Boolean = this == PanelShape.RECT || this == PanelShape.ROUNDED || isFade

private fun Panel.isPlain(): Boolean = shape.isPlain()

/** How many panels of [this] plan are devices, in the five shapes and in the banners. */
internal fun LayoutPlan.deviceCount(): Int {
    val shaped = planShapes.sumOf { shape -> layouts[shape]?.panels?.count { !it.isPlain() } ?: 0 }
    val banners = listOfNotNull(banners?.wide, banners?.strip).sumOf { devices -> devices.panels.count { !it.isPlain() } }

    return shaped + banners
}

/** This plan with every panel that is not a plain rectangle, a rounded one or a fade taken out, banners too. */
internal fun LayoutPlan.withoutDevices(): LayoutPlan {
    val shaped = planShapes.fold(this) { plan, shape ->
        plan.withShape(shape) { layout -> layout.copy(panels = layout.panels.filter { it.isPlain() }) }
    }

    return shaped.copy(
        banners = shaped.banners?.copy(
            wide = shaped.banners.wide?.let { devices -> devices.copy(panels = devices.panels.filter { it.isPlain() }) },
            strip = shaped.banners.strip?.let { devices -> devices.copy(panels = devices.panels.filter { it.isPlain() }) }
        )
    )
}

/** [plan] compiled as the studio compiles it, without the checks, so that a changed plan can be measured. */
internal fun uncheckedPlan(plan: LayoutPlan, id: String): AcceptedPlan = AcceptedPlan(plan, compiled(plan, id))

/**
 * How many devices that [accepted] draws are seen, over the sizes of [formats]: the devices of a panel whose word is not
 * a plain rectangle, a rounded one or a fade, counted in every size.
 */
internal fun seenDeviceCount(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): Int = formats.sumOf { format ->
    val document = builtFor(accepted.template, format, content, tokens, fonts)
    val shape = layoutClassOf(accepted.template, format)

    document?.let { devicesOf(it, accepted.plan, shape).count { device -> device.shape?.isPlain() == false } } ?: 0
}
