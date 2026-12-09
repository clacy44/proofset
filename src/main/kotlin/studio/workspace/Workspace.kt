package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.studioJson
import java.io.IOException
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** A path segment that could point outside the workspace or that Windows cannot create. */
class UnsafePathException(message: String) : IllegalArgumentException(message)

private val segmentPattern = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,99}")

private val pretty = Json(studioJson) { prettyPrint = true }

/**
 * The studio's folder on disk (F.1). Every path in the application is built by [resolve], which allows only plain
 * names and keeps the result inside the root, so a request can never name a file elsewhere.
 * [move] is how a finished temporary file replaces its target; tests replace it to simulate a locked file.
 *
 * With a [mirror] the folder is a working copy of the record kept in S3: every write and every delete goes to the
 * mirror first and to the folder only when the mirror has it, so a write the mirror refuses changes nothing on disk (it
 * throws the mirror's [ObjectStoreException]). With no mirror the folder is
 * the record, as it always was. Every change to a file in the workspace goes through this class (the write and delete
 * methods below); nothing else in the studio may write or delete there, or the change would be lost at the next start.
 */
class Workspace private constructor(
    root: Path,
    private val move: (from: Path, to: Path) -> Unit,
    val mirror: WorkspaceMirror?
) : CampaignLocks {

    constructor(root: Path, move: (from: Path, to: Path) -> Unit = ::replaceFile) : this(root, move, null)

    constructor(root: Path, mirror: WorkspaceMirror?, move: (from: Path, to: Path) -> Unit = ::replaceFile) : this(
        root,
        move,
        mirror
    )

    val root: Path = root.toAbsolutePath().normalize()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /**
     * The path of [segments] under the root. Each segment is a plain name: letters, digits, "_", "-" and "." inside it,
     * not starting with a dot, not ending with a dot, not "..", not a Windows device name, at most 100 characters.
     * So "..", "a/../b", "/etc", "C:\\x", "con" and "name." all throw [UnsafePathException].
     */
    fun resolve(vararg segments: String): Path {
        if (segments.isEmpty())
            throw UnsafePathException("a path needs at least one segment")

        segments.forEach { checkSegment(it) }

        val path = segments.fold(root) { parent, segment -> parent.resolve(segment) }.normalize()

        if (!path.startsWith(root) || path == root)
            throw UnsafePathException("path escapes the workspace: ${segments.joinToString("/")}")

        return path
    }

    private fun checkSegment(s: String) {
        if (!segmentPattern.matches(s) || s.endsWith('.') || isWindowsDeviceName(s))
            throw UnsafePathException("not a plain name: \"${s.take(40)}\"")
    }

    // The layout of F.1, so that no caller spells a folder name twice.
    val workspaceFile: Path get() = resolve("workspace.json")
    val formatsFile: Path get() = resolve("formats.json")
    fun brandDir(brandId: String): Path = resolve("brands", brandId)
    fun assetDir(assetId: String): Path = resolve("assets", assetId)
    fun campaignDir(campaignId: String): Path = resolve("campaigns", campaignId)
    fun documentFile(campaignId: String, productId: String, formatId: String, locale: String): Path =
        resolve("campaigns", campaignId, "documents", productId, formatId, "$locale.json")
    fun reviewFile(campaignId: String, productId: String, formatId: String, locale: String): Path =
        resolve("campaigns", campaignId, "reviews", productId, formatId, "$locale.json")
    fun runDir(campaignId: String, runId: String): Path = resolve("campaigns", campaignId, "runs", runId)
    fun exportDir(campaignId: String, exportId: String): Path = resolve("campaigns", campaignId, "exports", exportId)
    fun jobFile(jobId: String): Path = resolve("jobs", "$jobId.json")

    internal fun requireInside(path: Path): Path {
        val inside = path.toAbsolutePath().normalize()

        if (!inside.startsWith(root) || inside == root)
            throw UnsafePathException("path escapes the workspace: $path")

        return inside
    }

    /** The decoded file, or null when it does not exist. */
    fun <T> readJson(path: Path, serializer: KSerializer<T>, json: Json = studioJson): T? {
        val inside = requireInside(path)

        if (!Files.isRegularFile(inside))
            return null

        return json.decodeFromString(serializer, Files.readString(inside))
    }

    /**
     * The text of [value] as [json] writes it into a file, as bytes: what both the mirror and the folder receive, so
     * that they hold the same bytes. Text that is not valid Unicode (a lone surrogate) is refused with a
     * [CharacterCodingException], as writing it to a file always was, and is not changed to "?".
     */
    fun <T> encodeJson(value: T, serializer: KSerializer<T>, json: Json = pretty): ByteArray {
        val encoded = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(json.encodeToString(serializer, value)))

        return ByteArray(encoded.remaining()).also { encoded.get(it) }
    }

    /**
     * Writes [value] to [path] so a reader sees the old file or the new one, never half of it: the mirror is given the
     * bytes first, then a temporary file beside the target is written in full and moved over it. A move that fails is
     * retried three times, 50 ms apart; a refusal because the file is open elsewhere (an indexer or antivirus holding
     * it, or a reader) is not retried, as the default [replaceFile] waits it out for up to 2 seconds, see there.
     * Folders are created as needed.
     */
    fun <T> writeJsonAtomic(path: Path, value: T, serializer: KSerializer<T>, json: Json = pretty) =
        writeBytes(path, encodeJson(value, serializer, json))

    /**
     * Writes [bytes] to [path] as [writeJsonAtomic] does: the mirror first, then the file, whole or not at all. If the
     * mirror took the bytes and the file then cannot be written, the mirror is put back to what the folder holds for
     * [path] and the failure is thrown, so a save that failed is not kept.
     */
    fun writeBytes(path: Path, bytes: ByteArray) {
        val target = requireInside(path)
        mirror?.put(keyOf(target), bytes)

        try {
            writeLocal(target, bytes)
        } catch (e: Exception) {
            mirror?.let { restoreMirror(it, listOf(target)) }
            throw e
        }
    }

    /**
     * Writes [bytes] to a file that must not exist yet ([FileAlreadyExistsException] otherwise, before anything is
     * sent): a picture's original is never overwritten.
     */
    fun createBytes(path: Path, bytes: ByteArray) {
        val target = requireInside(path)

        if (Files.exists(target))
            throw FileAlreadyExistsException(target.toString())

        mirror?.put(keyOf(target), bytes)
        Files.createDirectories(target.parent)
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    }

    /**
     * Writes every file of [files] as one step: the mirror gets them all first (in the order given when [inOrder], else
     * a few at a time), and only then are the folder's files written. If the mirror refuses one, the ones it already
     * took are put back as they were (or removed) and the folder is not touched.
     */
    fun writeAll(files: List<Pair<Path, ByteArray>>, inOrder: Boolean = false) {
        val targets = files.map { (path, bytes) -> requireInside(path) to bytes }
        mirror?.let { remote ->
            val items = targets.map { (target, bytes) -> keyOf(target) to bytes }

            try {
                if (inOrder)
                    items.forEach { (key, bytes) -> remote.put(key, bytes) }
                else
                    remote.putAll(items)
            } catch (e: IOException) {
                restoreMirror(remote, targets.map { (target, _) -> target })
                throw e
            }
        }

        targets.forEach { (target, bytes) -> writeLocal(target, bytes) }
    }

    /**
     * Puts the mirror back to what the folder holds for [targets], as far as it can: a failed batch left some of them
     * changed there. Never throws.
     */
    private fun restoreMirror(mirror: WorkspaceMirror, targets: List<Path>) {
        targets.forEach { target ->
            try {
                if (Files.isRegularFile(target))
                    mirror.put(keyOf(target), Files.readAllBytes(target))
                else
                    mirror.delete(keyOf(target))
            } catch (_: Exception) {
                // The mirror cannot be reached: the next start makes the folder equal to the mirror either way.
            }
        }
    }

    /**
     * A queue of writes that run a few at a time while the caller goes on with its own work: [UploadBatch.finish] waits
     * for them.
     */
    fun uploads(parallelism: Int = UPLOAD_PARALLELISM): UploadBatch = UploadBatch(this, parallelism)

    /**
     * Makes [temp], a finished file beside [target], the new [target]: the mirror is given its bytes first, and the
     * move is the same as for a JSON file. For a file too large to hold in memory (an export's ZIP). If the mirror
     * refuses, [target] is not made and [temp] stays where it is: removing it is the caller's (the exporter removes the
     * whole export folder).
     */
    fun publish(temp: Path, target: Path) {
        val to = requireInside(target)
        mirror?.putFile(keyOf(to), requireInside(temp).also { Files.createDirectories(to.parent) })

        move(temp, to)
    }

    /** Removes the file at [path] (no error when it is not there): from the mirror first, then from the folder. */
    fun delete(path: Path) {
        val target = requireInside(path)
        mirror?.delete(keyOf(target))

        Files.deleteIfExists(target)
    }

    /**
     * Removes [dir] and everything under it, from the mirror first and then from the folder. The mirror removes the
     * folder's record file first and on its own (see [WorkspaceMirror.deleteFolder]), so a delete that is refused part
     * way leaves the folder unchanged here and absent at the next start.
     */
    fun deleteTree(dir: Path) {
        val folder = requireInside(dir)
        mirror?.deleteFolder(keyOf(folder))

        if (!Files.exists(folder))
            return

        Files.walk(folder).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    /**
     * Copies [from] and everything under it to [to]; a file that already exists at the target is an error. Each source
     * file is read once and the mirror gets those bytes first, a few at a time; if it refuses one, the keys it may have
     * taken are removed again and nothing is made on disk. The folder's copies are written from the same bytes, so the
     * bucket and the folder cannot differ.
     */
    fun copyTree(from: Path, to: Path) {
        val source = requireInside(from)
        val target = requireInside(to)

        if (!Files.isDirectory(source))
            return

        val entries = Files.walk(source).use { stream -> stream.toList() }
        val copies = entries
            .filter { Files.isRegularFile(it) }
            .map { target.resolve(source.relativize(it).toString()) to Files.readAllBytes(it) }
        copies
            .firstOrNull { (copy, _) -> Files.exists(copy) }
            ?.let { (copy, _) -> throw FileAlreadyExistsException(copy.toString()) }

        mirror?.let { remote ->
            try {
                remote.putAll(copies.map { (copy, bytes) -> keyOf(copy) to bytes })
            } catch (e: Exception) {
                copies.forEach { (copy, _) -> dropFromMirror(remote, copy) }
                throw e
            }
        }

        entries
            .filter { Files.isDirectory(it) }
            .forEach { Files.createDirectories(target.resolve(source.relativize(it).toString())) }
        copies.forEach { (copy, bytes) -> writeLocal(copy, bytes) }
    }

    /**
     * Removes the key of [target] from the mirror, if it is there; never throws, because it undoes a copy that has
     * already failed.
     */
    private fun dropFromMirror(mirror: WorkspaceMirror, target: Path) {
        try {
            mirror.delete(keyOf(target))
        } catch (_: Exception) {
            // The mirror cannot be reached: the copy is not on disk, so the next start makes the folder equal to the
            // mirror either way.
        }
    }

    /** The key of [path] in the mirror: its path inside the workspace, with forward slashes. */
    private fun keyOf(path: Path): String = root.relativize(path).joinToString("/") { it.toString() }

    /**
     * Writes [bytes] to a temporary file beside [target] and moves it over the target, retrying a failed move three
     * times (a refusal because the file is open elsewhere is not retried here, as [replaceFile] waits it out); the
     * temporary file never stays.
     */
    private fun writeLocal(target: Path, bytes: ByteArray) {
        Files.createDirectories(target.parent)
        val temp = target.resolveSibling("${target.fileName}.${UUID.randomUUID().toString().take(8)}.tmp")
        Files.write(temp, bytes)

        try {
            var attempt = 0

            while (true) {
                try {
                    move(temp, target)
                    return
                } catch (e: IOException) {
                    // A refusal because the file is open elsewhere was already waited out by replaceFile; another
                    // failure gets three more tries.
                    if (isOpenElsewhere(e) || ++attempt > 3)
                        throw e

                    Thread.sleep(50)
                }
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    inline fun <reified T> readJson(path: Path, json: Json = studioJson): T? = readJson(path, serializer<T>(), json)

    inline fun <reified T> writeJsonAtomic(path: Path, value: T, json: Json = studioJson) = writeJsonAtomic(
        path = path,
        value = value,
        serializer = serializer<T>(),
        json = Json(json) { prettyPrint = true }
    )

    /** The lock that serializes changes to one campaign. Not reentrant: do not take it again while holding it. */
    fun campaignLock(campaignId: String): Mutex = locks.computeIfAbsent(campaignId) { Mutex() }

    override suspend fun <T> withCampaignLock(campaignId: String, block: suspend () -> T): T = campaignLock(campaignId).withLock { block() }
}

/**
 * How long [replaceFile] keeps trying, in milliseconds on the monotonic clock, when Windows refuses a replace because
 * another handle is open on the file. A reader can lose the processor while it holds its handle, so on a loaded machine
 * this has to be seconds, not moments.
 */
const val REPLACE_PATIENCE_MS = 2_000L

/** Tries made one straight after the other (with a yield between) after the first refusal, before the pauses begin. */
private const val REPLACE_QUICK_TRIES = 100

/** The first pause between tries, and the longest one; the pause doubles from the first to the last. */
private const val REPLACE_FIRST_PAUSE_MS = 1L
private const val REPLACE_LONGEST_PAUSE_MS = 25L

/**
 * True for the refusal Windows gives to a replace of a file that another handle has open (a read in flight, or another
 * replace).
 */
private fun isOpenElsewhere(e: IOException): Boolean {
    if (e is AccessDeniedException)
        return true

    return e is FileSystemException && e.reason?.contains("another process", ignoreCase = true) == true
}

/**
 * THE one place that replaces a file atomically: every JSON write, the thumbnail the server makes again and the
 * export's ZIP use it. On Windows a replace is refused (AccessDeniedException) while any other handle is open on the
 * destination, whether a request reading the file or another replace of it, so a save that meets a read in flight would
 * fail with a 500. A refusal is therefore waited out, for up to [patienceMs] milliseconds of elapsed time (the
 * monotonic clock, so a busy machine does not shorten it). A try costs one system call and a reader holds its handle
 * only for a moment, so after a refusal it first tries again at once, many times, to slip in between two reads, and
 * then pauses between tries, from 1 ms growing to 25 ms. No try is made after the time is up; the first refusal (the
 * original failure) is thrown, without the later ones. Any other failure is thrown at once. A reader never sees half a
 * file either way.
 */
fun replaceFile(from: Path, to: Path, patienceMs: Long = REPLACE_PATIENCE_MS) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(patienceMs)
    var first: IOException? = null
    var tries = 0
    var pause = REPLACE_FIRST_PAUSE_MS

    while (true) {
        try {
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
            }

            return
        } catch (e: IOException) {
            if (!isOpenElsewhere(e))
                throw e

            val original = first ?: e.also { first = it }

            if (System.nanoTime() - deadline >= 0)
                throw original

            if (++tries <= REPLACE_QUICK_TRIES)
                Thread.yield()
            else {
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                Thread.sleep(minOf(pause, maxOf(remainingMs, 1L)))
                pause = minOf(pause * 2, REPLACE_LONGEST_PAUSE_MS)

                if (System.nanoTime() - deadline >= 0)
                    throw original
            }
        }
    }
}
