package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.generate.SUBJECT_BOX_SCALE
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.subjectBoxOf
import io.github.clacy44.creative.pipeline.generate.wholeNumber
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.nowIso
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** The largest file that is read as an answer; the file holds a few short fields. */
private const val MAX_SUBJECT_FILE_BYTES = 2 * 1024

private const val FOUND = "found"
private const val NOT_FOUND = "notFound"

/**
 * What a stored answer holds, and nothing else: [outcome] is "found" or "notFound"; [box] is the provider's box_2d
 * ([ymin, xmin, ymax, xmax], integers in thousandths) and only when found; [provider] and [model] name who answered;
 * [date] is when, as an ISO instant. Never the photograph's bytes, a Base64 text, an asset id or a path.
 */
@Serializable
data class StoredSubject(
    val outcome: String,
    val box: List<JsonElement>? = null,
    val provider: String,
    val model: String,
    val date: String
)

/**
 * The SHA-256 of [bytes], in lower-case hex: the name of a photograph's answer, so that the same bytes are never asked
 * about twice.
 */
fun photographDigest(bytes: ByteArray): String = sha256Hex(bytes)

/**
 * workspace/layouts/subjects/<sha-256 of the photograph's bytes>.json, one small file per photograph: where the model
 * found the product, or that it did not (see [StoredSubject]). Only a well-formed answer is stored: [SubjectFound] and
 * [SubjectNotFound]; any other result is not, so the next production asks again. A file that is missing, too large,
 * unreadable, not exactly the shape of [StoredSubject], or whose box fails the checks of a located box is a miss, never
 * an exception. The layouts folder's own listing ignores the sub-folder.
 */
class SubjectStore(private val ws: Workspace) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /**
     * Runs [block] with the lock of the photograph whose [photographDigest] is [digest] held, so that jobs that hold
     * the same photograph ask and store in turn.
     */
    suspend fun <T> locked(digest: String, block: suspend () -> T): T = locks
        .computeIfAbsent(digest) { Mutex() }
        .withLock { block() }

    /**
     * The stored answer for exactly these bytes ([SubjectFound] or [SubjectNotFound], with no call record), or null on
     * a miss.
     */
    fun read(photograph: ByteArray): SubjectLocation? {
        val stored = try {
            val path = file(photograph)

            if (!Files.isRegularFile(path) || Files.size(path) > MAX_SUBJECT_FILE_BYTES)
                return null

            val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_SUBJECT_FILE_BYTES + 1) }

            if (bytes.size > MAX_SUBJECT_FILE_BYTES)
                return null

            studioJson.decodeFromString(StoredSubject.serializer(), String(bytes, Charsets.UTF_8))
        } catch (_: SerializationException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: IOException) {
            return null
        }

        return when (stored.outcome) {
            NOT_FOUND -> if (stored.box == null) SubjectNotFound() else null
            FOUND -> stored.box
                ?.takeIf { it.size == 4 }
                ?.map { wholeNumber(it) }
                ?.takeIf { numbers -> numbers.all { it != null } }
                ?.filterNotNull()
                ?.let { (ymin, xmin, ymax, xmax) -> subjectBoxOf(ymin, xmin, ymax, xmax) }
                ?.let { SubjectFound(it) }
            else -> null
        }
    }

    /**
     * Stores [location] for these bytes, answered by [provider] and [model]; true when it was written, false for a
     * result that is not stored or a write that failed.
     */
    fun write(photograph: ByteArray, location: SubjectLocation, provider: String, model: String): Boolean {
        val outcome = when (location) {
            is SubjectFound -> StoredSubject(
                outcome = FOUND,
                box = (location.box.thousandths() ?: return false).map { JsonPrimitive(it) },
                provider = provider,
                model = model,
                date = nowIso()
            )
            is SubjectNotFound -> StoredSubject(
                outcome = NOT_FOUND,
                box = null,
                provider = provider,
                model = model,
                date = nowIso()
            )
            else -> return false
        }

        return try {
            ws.writeJsonAtomic(file(photograph), outcome)
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun file(photograph: ByteArray) = ws.resolve("layouts", "subjects", photographDigest(photograph) + ".json")
}

/**
 * The box as [yMin, xMin, yMax, xMax] in thousandths, or null when a value is not finite or the box fails the checks of
 * a located box.
 */
private fun Frac.thousandths(): List<Int>? {
    if (!listOf(x, y, w, h).all { it.isFinite() })
        return null

    fun at(fraction: Double) = (fraction * SUBJECT_BOX_SCALE).roundToInt()
    val (yMin, xMin, yMax, xMax) = listOf(at(y), at(x), at(y + h), at(x + w))

    return if (subjectBoxOf(yMin, xMin, yMax, xMax) == null) null else listOf(yMin, xMin, yMax, xMax)
}
