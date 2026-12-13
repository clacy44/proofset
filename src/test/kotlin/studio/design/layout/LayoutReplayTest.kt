package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The environment variable that names the workspaces to replay, comma separated; the test is skipped without it. */
private const val WORKSPACES_VARIABLE = "REPLAY_WORKSPACES"

/** The environment variable that, set to 1, makes a difference from the live record fail the test. */
private const val STRICT_VARIABLE = "REPLAY_STRICT"

/** The environment variable that, set to 1, makes a false device sentence in a design's report fail the test. */
private const val SENTENCES_STRICT_VARIABLE = "REPLAY_SENTENCES_STRICT"

/** The environment variable that limits a replay to the campaigns it names (comma separated), for looking into one. */
private const val CAMPAIGNS_VARIABLE = "REPLAY_CAMPAIGNS"

/** The environment variable that limits a replay to the candidates it names (comma separated numbers); the others are not answered. */
private const val CANDIDATES_VARIABLE = "REPLAY_CANDIDATES"

/** The names in the environment variable [name], or null when it is not set. */
private fun namesIn(name: String): Set<String>? =
    System.getenv(name)?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()?.takeIf { it.isNotEmpty() }

/** The environment variable that limits a replay to the recorded jobs it names (comma separated ids), for a workspace that holds older jobs of the same campaign; several jobs of one campaign are replayed one at a time, not together (see the class). */
private const val JOBS_VARIABLE = "REPLAY_JOBS"

/** The number, from 1, of the product the sheet is drawn for, where it is not the first (the file's name then says so). */
private const val PRODUCT_VARIABLE = "REPLAY_PRODUCT"

/** The product the sheets are drawn for: [PRODUCT_VARIABLE] read once, 1 when it is not set; a value that is not one number from 1 stops the replay with a sentence that says so. */
private val replayProduct: Int by lazy {
    val named = namesIn(PRODUCT_VARIABLE) ?: return@lazy 1
    val number = named.singleOrNull()?.toIntOrNull()

    requireNotNull(number?.takeIf { it >= 1 }) { "$PRODUCT_VARIABLE must be one product number from 1, and is ${named.joinToString(",")}" }
}

/** How long a job of a replay may take, in seconds. */
private const val JOB_SECONDS = 900L

/** The folder, under the repository's build folder, that holds the reports and the sheets. */
private val replayFolder: Path = Path.of("build/replay")

/**
 * The replay of a live run: for each workspace named by REPLAY_WORKSPACES, a copy of it is opened by a studio on the
 * directed path with the model's cast, and each campaign that has a recorded job asks for the same three designs again. The
 * model is the record (ReplayWriter): the cast and each candidate's first answer come back as they were written, and a request
 * for a repair fails, so no candidate is asked twice and no call can leave the process (the studio holds a fake key and no
 * writer but the replay's). What the judge makes of each first answer is written to build/replay/<workspace>/report.txt and
 * report.json, with one sheet of every design that was saved, and compared with what the live run recorded. The class asserts
 * nothing about the outcomes; with REPLAY_STRICT=1 a difference from the live record fails it. A workspace that holds several recorded jobs of one
 * campaign must be replayed one job at a time (REPLAY_JOBS names the job): replayed together, the cast of a later job is chosen against the designs
 * the earlier replayed jobs saved, so it differs from the recorded cast and the recorded answers are refused at the concept stage ("this design's
 * style is ..."). Measured on 2026-12-12: a workspace of 13 jobs replayed together saved 16 of 39 designs. Replayed alone, a job is cast as recorded
 * only where the model's cast stood as written: where the studio had corrected it against the library of that time, the correction is made again against
 * the library the workspace holds now, and an answer written under an earlier prompt version is held to today's rules. Of eight later jobs replayed alone
 * that day, five saved as recorded; the three that differed were refused at the concept stage only, two for such a corrected cast and one for its prompt version.
 */
@Tag("slow")
open class LayoutReplayTest {
    @TempDir
    lateinit var dir: Path

    private var falseSentences = 0

    @Test
    fun `the recorded casts and first answers of live runs are judged again with no call`() {
        val named = System.getenv(WORKSPACES_VARIABLE).orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        assumeTrue(named.isNotEmpty(), "Set $WORKSPACES_VARIABLE to the workspace folders to replay.")

        val differences = named.flatMap { replay(Path.of(it)) }
        concluded()

        if (System.getenv(STRICT_VARIABLE) == "1")
            assertTrue(differences.isEmpty(), differences.joinToString("\n"))

        if (System.getenv(SENTENCES_STRICT_VARIABLE) == "1")
            assertTrue(falseSentences == 0, "$falseSentences device sentences of the reports are false; see the FALSE lines of the reports.")
    }

    /** Replays every recorded job of [source]; the sentences that differ from the live record. */
    private fun replay(source: Path): List<String> {
        val name = source.fileName.toString()
        val copy = copyOf(source, dir.resolve(name))
        val out = Files.createDirectories(replayFolder.resolve(name))
        val jobs = recordedJobs(source)
        val reports = mutableListOf<CandidateReport>()
        val text = StringBuilder("workspace: $name\n")

        for (recorded in jobs) {
            val campaign = campaignOf(copy, recorded)

            if (campaign == null) {
                text.appendLine("job ${recorded.id}: no campaign of the workspace has the message ${recorded.message}")
                continue
            }

            if (namesIn(CAMPAIGNS_VARIABLE)?.contains(campaign.id) == false)
                continue

            if (namesIn(JOBS_VARIABLE)?.contains(recorded.id) == false)
                continue

            reports += replayJob(copy, recorded, campaign, out, text)
        }

        val saved = reports.count { it.saved }
        val liveSaved = reports.count { it.live?.accepted == true }
        text.appendLine()
        text.appendLine("== against the live record ==")
        text.appendLine("the live run accepted $liveSaved of ${reports.size} at the first answer; the replay saved $saved")
        val differences = reports.filter { !it.sameAsLive }.flatMap { report ->
            report.differences().map { "${report.campaign} candidate ${report.candidate}: $it" }
        }

        if (differences.isEmpty())
            text.appendLine("same: every first answer was judged as the live run judged it, sentence for sentence.")

        differences.forEach { text.appendLine("  $it") }
        reports.forEach { report ->
            text.appendLine("  ${report.campaign} candidate ${report.candidate} ${report.notes.firstOrNull { it.startsWith("inputs") }.orEmpty()}")
        }
        text.appendLine()
        text.appendLine("saved $saved of ${reports.size} at the first answer")

        Files.writeString(out.resolve("report.txt"), text.toString())
        Files.writeString(out.resolve("report.json"), studioJson.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("workspace", name)
            put("saved", saved)
            put("of", reports.size)
            put("liveAccepted", liveSaved)
            put("differences", buildJsonArray { differences.forEach { add(JsonPrimitive(it)) } })
            put("candidates", buildJsonArray { reports.forEach { add(it.json()) } })
        }))
        println("replay $name: saved $saved of ${reports.size} at the first answer (the live run accepted $liveSaved)")

        return differences
    }

    /** What a class that builds on the replay does with each design that was saved, after its sheet is drawn: nothing here. */
    internal open suspend fun afterSaved(app: StudioApp, campaign: Campaign, layoutId: String, name: String, out: Path) {}

    /** What a class that builds on the replay does when every workspace is replayed: nothing here. */
    internal open fun concluded() {}

    /** One recorded job asked again on a studio of its own over the copy, and what came of each candidate. */
    private fun replayJob(copy: Path, recorded: RecordedJob, campaign: Campaign, out: Path, text: StringBuilder): List<CandidateReport> {
        val writer = ReplayWriter(recorded, namesIn(CANDIDATES_VARIABLE)?.map { it.toInt() }?.toSet())
        val looker = ReplayLooker(recorded)
        val app = studioOver(copy, recorded.provider, writer, looker)
        val request = buildJsonObject {
            put("count", recorded.candidates.size)
            campaign.designDirection?.let { put("direction", it) }
        }.toString()
        var job: Job? = null
        val sheets = mutableMapOf<Int, String>()

        testApplication {
            application { studioModule(app) }
            val finished = app.awaitJob(client.startLayouts(campaign.id, request), JOB_SECONDS)
            job = finished

            for (saved in finished.events("layoutSaved")) {
                val index = saved.number("index")
                val data = checkNotNull(saved.data)
                val layout = data.getValue("layoutId").jsonPrimitive.content
                val file = "${campaign.id}--$index-${slug(data.getValue("name").jsonPrimitive.content)}${if (replayProduct == 1) "" else "-product-$replayProduct"}.png"
                writeFlat(out.resolve(file), replaySheet(app, campaign.id, layout, "${campaign.id} candidate $index", replayProduct))
                storyTiles(app, campaign, layout, file.removeSuffix(".png"), out, text)
                sizeTiles(app, campaign, layout, file.removeSuffix(".png"), out, text)
                afterSaved(app, campaign, layout, data.getValue("name").jsonPrimitive.content, out)
                bannerTable(app, campaign, layout, file.removeSuffix(".png"), text)
                smallSizeRows(app, campaign, layout, file.removeSuffix(".png"), text)
                falseSentences += deviceSentenceCheck(app, campaign, layout, file.removeSuffix(".png"), finished, index, text)
                sheets[index] = file
            }

            arrangementTable(app, campaign, finished, text)
        }

        val made = checkNotNull(job)
        val reports = recorded.candidates.map { candidateReport(copy, writer, made, campaign.id, recorded, it, sheets[it]) }
        text.appendLine()
        text.appendLine("== campaign ${campaign.id} (recorded job ${recorded.id}, replayed as ${made.id}): ${made.status} ${made.error.orEmpty()}")
        made.events("layoutsCast").firstOrNull()?.let { text.appendLine(it.message) }
        reports.forEach { text.append(it.text()) }
        text.appendLine("requests answered: ${writer.served.joinToString("; ")}")
        text.appendLine("looks answered: ${looker.served.joinToString("; ")}")

        return reports
    }

    /** What the events of [job] say of [candidate], set beside what the record says of its first answer. */
    private fun candidateReport(copy: Path, writer: ReplayWriter, job: Job, campaign: String, recorded: RecordedJob, candidate: Int, sheet: String?): CandidateReport {
        fun JobEvent.mine(): Boolean = data?.get("index")?.jsonPrimitive?.content?.toIntOrNull() == candidate
        val saved = job.events("layoutSaved").firstOrNull { it.mine() }
        val refused = job.events("layoutRefused").filter { it.mine() }.minByOrNull { it.number("attempt") }
        val first = recorded.first(candidate)
        val cell = job.events("layoutsCast").firstOrNull()?.data?.get("cells")?.jsonArray?.getOrNull(candidate - 1)?.jsonObject
        val mends = job.events("layoutMended").filter { it.mine() }.flatMap { event ->
            event.data!!.getValue("sentences").jsonArray.map { it.jsonPrimitive.content }
        }
        val others = job.events.filter { it.mine() && it.type in OTHER_TYPES }.map { it.type + ": " + it.message } +
            fittedNote(copy, job.id, recorded, candidate) + inputsNote(writer, recorded, candidate)

        return CandidateReport(
            campaign = campaign,
            candidate = candidate,
            cast = cell?.let(::castLine) ?: "no cast line",
            saved = saved != null,
            layoutId = saved?.data?.get("layoutId")?.jsonPrimitive?.content,
            name = saved?.data?.get("name")?.jsonPrimitive?.content,
            stage = refused?.data?.get("stage")?.jsonPrimitive?.content,
            sentences = refused?.problems().orEmpty(),
            mends = mends,
            notes = others,
            live = first?.let { RecordedFirst(it.outcome == "accepted", it.outcome, it.problems) },
            sheet = sheet
        )
    }

    /** The shapes whose zoom or focus the studio set at the first answer, as the replay stored them and as the live record has them. */
    private fun fittedNote(copy: Path, job: String, recorded: RecordedJob, candidate: Int): String {
        val file = copy.resolve("layouts/answers/$job-$candidate-1.json")
        val replayed = if (Files.isRegularFile(file)) fittedOf(Files.readString(file)) else emptyList()

        return "fitted shapes: " + replayed.joinToString() + "; the live record: " + recorded.first(candidate)?.fitted.orEmpty().joinToString()
    }

    /** Whether the compose request the studio built for [candidate] is the one the record holds. */
    private fun inputsNote(writer: ReplayWriter, recorded: RecordedJob, candidate: Int): String {
        val built = writer.requests[candidate] ?: return "inputs: no compose request was built"
        val first = recorded.first(candidate) ?: return "inputs: no recorded request"

        return built.against(first.prompt, first.pictures)
    }

    private fun fittedOf(text: String): List<String> =
        studioJson.parseToJsonElement(text).jsonObject["fitted"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()

    /** The studio of a replay over [copy]: the writer and the looker of every provider are the replay's, and nothing else can answer. */
    private fun studioOver(copy: Path, provider: String, writer: ReplayWriter, looker: ReplayLooker): StudioApp {
        val switchedWriter = SwitchedWriter().also { it.current = writer }
        val switchedLooker = SwitchedLooker().also { it.current = looker }
        val writers: (String, String, String) -> LayoutWriter = { _, _, _ -> switchedWriter }
        val lookers: (String, String) -> DesignLooker = { _, _ -> switchedLooker }
        val settings = mapOf(
            "GEMINI_API_KEY" to FAKE_KEY,
            "OPENAI_API_KEY" to FAKE_KEY,
            LAYOUT_PATH_SETTING to "directed",
            LAYOUT_CAST_SETTING to "model",
            // The recorded answers were asked with no density: they are judged with none, so that the counts stay comparable.
            LAYOUT_DEFAULT_DENSITY_SETTING to "off",
            // The recorded directions all have no tone: a candidate is not asked for the toned backdrop it was not cast with.
            LAYOUT_TONED_BACKDROP_SETTING to "off",
            LAYOUT_PROVIDER_SETTING to provider
        )
        val app = StudioApp(
            StudioConfig(copy, DEFAULT_PORT, null, examplesFolder),
            settings,
            layoutWriterFactory = writers,
            designLookerFactory = lookers,
            openAiLayoutWriterFactory = writers,
            openAiDesignLookerFactory = lookers
        )
        app.layoutDesign.productionTimer = timerNeverFires

        return app
    }

    /** The campaign of the workspace that [recorded] was asked for: the one whose message the cast request quotes, an AI campaign first. */
    private fun campaignOf(copy: Path, recorded: RecordedJob): Campaign? {
        val app = StudioApp(StudioConfig(copy, DEFAULT_PORT, null, examplesFolder), emptyMap())
        val named = app.campaigns.all().filter { it.brief.message == recorded.message }

        return named.firstOrNull { it.designMode == DesignMode.AI } ?: named.firstOrNull()
    }

    /** [source] copied to [target] without the designs and the answers it holds, so that a replay starts where the live job did. */
    private fun copyOf(source: Path, target: Path): Path {
        Files.walk(source).use { paths ->
            paths.forEach { path ->
                val relative = source.relativize(path).toString().replace('\\', '/')
                val skipped = relative.startsWith("layouts/answers") || Regex("layouts/made-[^/]*\\.json").matches(relative)

                if (skipped)
                    return@forEach

                val to = target.resolve(relative)

                if (Files.isDirectory(path)) Files.createDirectories(to) else Files.copy(path, to)
            }
        }

        return target
    }

    private fun slug(name: String): String = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun castLine(cell: JsonObject): String {
        val system = cell["cell"]?.jsonObject?.entries?.joinToString("; ") { it.key + ": " + it.value.jsonPrimitive.content }
        val by = cell["by"]?.jsonPrimitive?.content
        val style = cell["style"]?.jsonPrimitive?.content

        return "by $by, style $style, $system"
    }
}

/** The events of a candidate, besides its saving, refusing and mending, that the report tells in a line each. */
private val OTHER_TYPES = setOf("layoutFailed", "layoutNotMade", "layoutStopped", "layoutLooked", "layoutLookFailed")
