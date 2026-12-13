package io.github.clacy44.creative.studio.design.store

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.jsonNestingExceeds
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.design.library.LAYOUTS_LOCK
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.Workspace
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The most made layouts the workspace keeps, of every status. When it holds this many, a new design makes room by
 * removing one that nothing uses (LayoutRoom.kt); only when every one is used, belongs to a job that is still running,
 * or cannot be read is the new one refused.
 */
const val MAX_MADE_LAYOUTS = 200

/**
 * The largest file that is read as a layout; a layout file is a plan of at most 24,000 characters with a few lines
 * around it.
 */
const val MAX_LAYOUT_FILE_BYTES = 64 * 1024

/** The deepest nesting a layout file may have; the file holds the plan, which is read at 16 levels, one level down. */
private const val MAX_FILE_NESTING = 32

/** The most characters of a name that a file which cannot be used is listed with. */
private const val MAX_UNREADABLE_NAME = 32

private val idPattern = Regex("made-[a-z0-9]{8}")
private const val ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
private val random = SecureRandom()

/**
 * True for the form of an id the server gives a made layout. Whatever else is asked for is not one, and no file is
 * looked for.
 */
fun isMadeLayoutId(id: String): Boolean = idPattern.matches(id)

/**
 * The SHA-256 of [template] as the compiler made it, in lower-case hex: what a proof is tied to. A layout file keeps
 * the digest of the template that was proved, and is used only while its plan still compiles to that very template, so
 * a plan changed by hand after the proof, or a compiler that changed since, makes the file unusable until it is made or
 * imported again. It does not stop someone who computes the digest on purpose from forging a file; the files are the
 * user's own.
 */
fun templateDigest(template: Template): String = sha256Hex(Json.encodeToString(Template.serializer(), template).toByteArray(Charsets.UTF_8))

/**
 * [text] cut to [limit] characters, with control characters removed: for what is told of a file that cannot be used.
 */
fun shortText(text: String, limit: Int): String = text.filterNot { it.isISOControl() }.take(limit)

/**
 * The sentence for a made design that was stored by an earlier version of the studio and no longer passes its checks:
 * [problem] is the first thing that is wrong now. It ends with no full stop, as every problem here, so that a caller
 * may put one after it.
 */
fun staleLayoutProblem(problem: String): String = "the design was made by an earlier version of the studio and no longer passes its checks: ${problem.trimEnd().trimEnd('.')}. Make it again"

/** What proving a stored layout again, because its record no longer fits the compiler, came to. */
sealed interface Reproof {
    /** The proof passed; [proof] is the record to keep, with the digest of the template that was proved. */
    class Passed(val proof: LayoutProofRecord) : Reproof

    /**
     * The layout cannot be used: [problem] says why. A [transient] failure is not the layout's (the engine stopped,
     * say), and nothing is kept of it.
     */
    class Failed(
        val problem: String,
        val transient: Boolean = false
    ) : Reproof
}

/** What looking a made layout up came to. */
sealed interface LayoutLookup {
    /** The file was read, and its plan passed the checks and compiled. */
    class Found(
        val layout: MadeLayout,
        val accepted: AcceptedPlan
    ) : LayoutLookup

    /**
     * There is a file that cannot be used: [problem] says why in a sentence, [name] is the layout's name when the file
     * still tells it.
     */
    class Unreadable(
        val id: String,
        val name: String?,
        val problem: String,
        val layout: MadeLayout?
    ) : LayoutLookup

    data object Missing : LayoutLookup
}

private class Cached(
    val modified: Long,
    val size: Long,
    val lookup: LayoutLookup
)

/**
 * What reading a file came to: the lookup, whether the file was written again on the way, and whether nothing of it is
 * to be kept (a failure that is not the file's).
 */
private class Read(
    val lookup: LayoutLookup,
    val rewritten: Boolean = false,
    val transient: Boolean = false
)

/**
 * workspace/layouts/<id>.json, one file per made layout, and layouts/answers/<jobId>-<n>-<attempt>.json for every
 * answer a provider gave. An id is made here, never read from a plan; a layout's file name is its id. Looking a layout
 * up reads its file, decodes the plan strictly, checks it and compiles it (the pipeline's acceptPlan, the same gate an
 * answer passed), and keeps the result for as long as the file's modification time and size are what they were. A file
 * is used only if it is a layout file of at most [MAX_LAYOUT_FILE_BYTES] bytes and no deeper than 32 levels (what a
 * stored plan needs is far less), and only if its plan compiles to the very template whose digest the proof recorded
 * ([templateDigest]); anything else is listed as unreadable with a sentence, and a request that never named it is not
 * affected. Changes are made under [LAYOUTS_LOCK] by the callers.
 *
 * The compiler changes with the studio, so a design stored by an earlier version may compile to another template than
 * the one it was proved as. When [reprover] is set (the layout library sets it) a candidate or an accepted design in
 * that state is proved again, against the campaign and brand it was made for, by the same proof an imported plan gets;
 * if it passes, its file is written again with the new proof (nothing else of it changes) and it is found. One lookup
 * of a design at a time reads and proves it, so two at the same moment prove once and write once.
 */
class LayoutStore(private val ws: Workspace) {
    private val cache = ConcurrentHashMap<String, Cached>()
    private val gates = ConcurrentHashMap<String, Any>()
    private val writes = Any()

    /**
     * Proves a stored layout again; set by whoever can prove (the store is a lower layer than the proof). Without it
     * such a layout is unreadable.
     */
    @Volatile
    var reprover: ((MadeLayout, AcceptedPlan) -> Reproof)? = null

    /** The ids of the layout files, sorted; a file or folder of any other name is not one. */
    fun ids(): List<String> {
        val folder = ws.resolve("layouts")

        if (!Files.isDirectory(folder))
            return emptyList()

        return Files.list(folder).use { children ->
            children
                .filter { Files.isRegularFile(it) }
                .map { it.fileName.toString() }
                .filter { it.endsWith(".json") }
                .map { it.removeSuffix(".json") }
                .filter(::isMadeLayoutId)
                .sorted()
                .toList()
        }
    }

    /** A new id that no file has. */
    fun newId(): String {
        while (true) {
            val id = "made-" + CharArray(8) { ID_ALPHABET[random.nextInt(ID_ALPHABET.length)] }.concatToString()

            if (!Files.exists(file(id)))
                return id
        }
    }

    /** Writes the layout under its own id. */
    fun write(layout: MadeLayout) {
        require(isMadeLayoutId(layout.id)) { "not the id of a made layout" }

        synchronized(writes) { ws.writeJsonAtomic(file(layout.id), layout) }
        cache.remove(layout.id)
    }

    /**
     * The layout file of [id] decoded and nothing more: its plan is not checked, compiled or proved, so no proof is run
     * and nothing is written. Null when there is no such file, when it is too large or nested too deep to be a layout
     * file, when it is not one, or when it is the file of another id. For a choice that needs only a layout's status,
     * provenance and name (which design to remove), where a lookup of every stored design would prove the stale ones
     * again.
     */
    fun peek(id: String): MadeLayout? {
        if (!isMadeLayoutId(id))
            return null

        val path = file(id)

        return try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_LAYOUT_FILE_BYTES)
                return null

            val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_LAYOUT_FILE_BYTES + 1) }

            if (bytes.size > MAX_LAYOUT_FILE_BYTES)
                return null

            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()

            if (jsonNestingExceeds(text, MAX_FILE_NESTING))
                return null

            studioJson.decodeFromString(MadeLayout.serializer(), text).takeIf { it.id == id }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Removes the file of [id], and what was kept of it: from the mirror first and then from the folder, as every
     * delete in the workspace is.
     */
    fun delete(id: String) {
        if (!isMadeLayoutId(id))
            return

        synchronized(writes) { ws.delete(file(id)) }
        cache.remove(id)
    }

    /** Writes the record of one answer; the three parts of its name are made by the server. */
    fun writeAnswer(jobId: String, number: Int, attempt: Int, record: LayoutAnswerFile) =
        ws.writeJsonAtomic(ws.resolve("layouts", "answers", "$jobId-$number-$attempt.json"), record)

    /**
     * The layout [id] as it stands now: its file read, its plan decoded, checked and compiled (again only when the file
     * changed).
     */
    fun lookup(id: String): LayoutLookup {
        if (!isMadeLayoutId(id))
            return LayoutLookup.Missing

        val path = file(id)
        val modified: Long
        val size: Long

        try {
            if (!Files.isRegularFile(path)) {
                cache.remove(id)
                return LayoutLookup.Missing
            }

            modified = Files.getLastModifiedTime(path).toMillis()
            size = Files.size(path)
        } catch (_: IOException) {
            return LayoutLookup.Missing
        }

        cache[id]?.takeIf { it.modified == modified && it.size == size }?.let { return it.lookup }

        return synchronized(gates.computeIfAbsent(id) { Any() }) {
            // A lookup that held the gate before this one may have read, proved and kept the file already.
            cache[id]?.takeIf { it.modified == modified && it.size == size }?.let { return@synchronized it.lookup }

            val found = read(id, path, size, modified)

            if (!found.transient) {
                try {
                    // A file written again on the way has the modification time and size of that write.
                    if (found.rewritten)
                        cache[id] = Cached(Files.getLastModifiedTime(path).toMillis(), Files.size(path), found.lookup)
                    else
                        cache[id] = Cached(modified, size, found.lookup)
                } catch (_: IOException) {
                    cache.remove(id)
                }
            }

            found.lookup
        }
    }

    /**
     * The file at [path], which was [size] bytes and last changed at [modified] when it was last looked at. A file of
     * more than [MAX_LAYOUT_FILE_BYTES] is not read (and what is read is never more than that, whatever the file grows
     * to meanwhile); text nested deeper than [MAX_FILE_NESTING] levels is not decoded, because the decoder recurses.
     */
    private fun read(id: String, path: Path, size: Long, modified: Long): Read {
        val tooLarge = Read(
            LayoutLookup.Unreadable(
                id = id,
                name = null,
                problem = "the file is too large to be a layout file",
                layout = null
            )
        )

        if (size > MAX_LAYOUT_FILE_BYTES)
            return tooLarge

        val text = try {
            val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_LAYOUT_FILE_BYTES + 1) }

            if (bytes.size > MAX_LAYOUT_FILE_BYTES)
                return tooLarge

            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: IOException) {
            return Read(
                LayoutLookup.Unreadable(id = id, name = null, problem = "the file cannot be opened", layout = null)
            )
        }

        val notLayout = Read(
            LayoutLookup.Unreadable(id = id, name = null, problem = "the file is not a layout file", layout = null)
        )

        if (jsonNestingExceeds(text, MAX_FILE_NESTING))
            return notLayout

        val layout = try {
            studioJson.decodeFromString(MadeLayout.serializer(), text)
        } catch (_: SerializationException) {
            return notLayout
        } catch (_: IllegalArgumentException) {
            return notLayout
        }

        val name = shortText(layout.name, MAX_UNREADABLE_NAME)

        if (layout.id != id)
            return Read(
                LayoutLookup.Unreadable(
                    id = id,
                    name = name,
                    problem = "the layout inside the file is not the one the file is named for",
                    layout = layout
                )
            )

        val accepted = when (val gated = acceptPlan(layout.plan.toString(), id, PlanForm.STORED)) {
            is PlanResult.Refused -> return Read(
                LayoutLookup.Unreadable(
                    id = id,
                    name = name,
                    problem = staleLayoutProblem(gated.problems.first()),
                    layout = layout
                )
            )
            is PlanResult.Ok -> gated.value
        }

        val digest = templateDigest(accepted.template)

        if (layout.proof.templateDigest == digest)
            return Read(LayoutLookup.Found(layout, accepted))

        val notChecked = Read(
            LayoutLookup.Unreadable(
                id = id,
                name = name,
                problem = "the layout is not the one that was checked; make or import it again",
                layout = layout
            )
        )

        // A rejected design is never used, so it is not proved again for the sake of a listing; without a prover
        // nothing can be; and a file with no recorded digest was never proved by the studio (every design it saves
        // carries one), so it is not proved and stamped on a lookup either.
        val prove = reprover

        if (
            prove == null ||
            layout.status == LayoutStatus.REJECTED ||
            layout.proof.templateDigest == null
        )
            return notChecked

        return when (val reproof = prove(layout, accepted)) {
            is Reproof.Failed -> Read(
                LayoutLookup.Unreadable(id = id, name = name, problem = reproof.problem, layout = layout),
                transient = reproof.transient
            )
            is Reproof.Passed -> keep(
                proved = layout.copy(proof = reproof.proof),
                accepted = accepted,
                path = path,
                size = size,
                modified = modified
            )
        }
    }

    /**
     * Writes [proved], the layout that was read from [path] with the record of its new proof, in place of the file,
     * unless the file changed since it was read (a person's change or a decision made under
     * [LAYOUTS_LOCK] is never overwritten by what was read before it); the
     * layout is found either way.
     */
    private fun keep(
        proved: MadeLayout,
        accepted: AcceptedPlan,
        path: Path,
        size: Long,
        modified: Long
    ): Read = synchronized(writes) {
        try {
            if (Files.getLastModifiedTime(path).toMillis() != modified || Files.size(path) != size)
                return Read(lookup = LayoutLookup.Found(proved, accepted), transient = true)

            ws.writeJsonAtomic(path, proved)

            Read(lookup = LayoutLookup.Found(proved, accepted), rewritten = true)
        } catch (_: IOException) {
            // The file could not be written: the layout was proved all the same, and the next lookup proves it again.
            Read(lookup = LayoutLookup.Found(proved, accepted), transient = true)
        }
    }

    private fun file(id: String): Path = ws.resolve("layouts", "$id.json")
}
