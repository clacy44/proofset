package io.github.clacy44.creative

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.path
import io.github.clacy44.creative.generate.GeneratorName
import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.generate.chooseGenerator
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.model.InvalidInputException
import io.github.clacy44.creative.model.loadBrandKit
import io.github.clacy44.creative.model.loadBrief
import io.github.clacy44.creative.report.RunReport
import io.github.clacy44.creative.storage.LocalStorage
import java.nio.file.Path
import kotlinx.coroutines.runBlocking

private const val EXIT_FAILURES = 1
private const val EXIT_NOTHING_GENERATED = 2

/** The command line: reads the flags, runs the pipeline, prints a summary and sets the exit code from the report. */
class CreativePipelineCommand : CliktCommand(name = "creative-pipeline") {
    private val briefFile by option("--brief", help = "The campaign brief (JSON)").path().required()
    private val brandFile by option("--brand", help = "The brand kit (JSON)").path().default(Path.of("brand/brand.json"))
    private val assetsFolder by option(
        "--assets",
        help = "The asset library, one folder per product",
    ).path().default(Path.of("assets"))
    private val outFolder by option(
        "--out",
        help = "Where creatives and the report are written",
    ).path().default(Path.of("output"))
    private val generatorName by option(
        "--generator",
        help = "The image generator; by default gemini if GEMINI_API_KEY is set, " +
            "else openai if OPENAI_API_KEY is set, else placeholder",
    ).choice(GeneratorName.entries.associateBy { it.flag })
    private val heroMode by option(
        "--hero",
        help = "single: one image per product, cropped to each ratio; per-ratio: one image per ratio",
    ).choice("single" to HeroMode.SINGLE, "per-ratio" to HeroMode.PER_RATIO)
        .default(HeroMode.SINGLE)

    override fun run() {
        val report = try {
            val brief = loadBrief(briefFile)
            val config = PipelineConfig(
                brand = loadBrandKit(brandFile),
                assets = LocalStorage(assetsFolder),
                output = LocalStorage(outFolder),
                generator = pickGenerator(),
                heroMode = heroMode,
                log = ::logLine,
            )
            runBlocking { runPipeline(brief, config) }
        } catch (e: InvalidInputException) {
            echo(e.message, err = true)
            throw ProgramResult(EXIT_NOTHING_GENERATED)
        }
        printSummary(report)
        when {
            report.legalFlags.isNotEmpty() -> throw ProgramResult(EXIT_NOTHING_GENERATED)
            report.failures.isNotEmpty() -> throw ProgramResult(EXIT_FAILURES)
        }
    }

    private fun pickGenerator(): ImageGenerator =
        try {
            chooseGenerator(generatorName, System.getenv())
        } catch (e: IllegalArgumentException) {
            throw UsageError(e.message)
        }

    // Heroes are logged from several threads at once, and the terminal does not promise to keep their lines apart.
    @Synchronized
    private fun logLine(line: String) = echo(line)

    private fun printSummary(report: RunReport) {
        echo("${report.creatives.size} creatives, ${report.imagesGenerated} images generated, ${report.imagesReused} reused")
        report.legalFlags.forEach { echo("legal flag: \"${it.word}\" in ${it.locale}: ${it.message}") }
        report.failures.forEach { echo("failure: $it") }
        report.warnings.forEach { echo("warning: $it") }
        val page = outFolder.resolve(report.campaignId).resolve("report.html")
        echo("report: ${page.toAbsolutePath()}")
    }
}

/** Starts the command line. */
fun main(args: Array<String>) = CreativePipelineCommand().main(args)
