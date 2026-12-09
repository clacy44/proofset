package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.StoredObject
import io.github.clacy44.creative.studio.serverLog
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/**
 * What bringing the folder level with the bucket did: files fetched, files that already matched, local files removed
 * and bucket objects that cannot be files here.
 */
data class SyncReport(
    val downloaded: Int,
    val unchanged: Int,
    val removed: Int,
    val skipped: Int
)

private val md5Etag = Regex("[0-9a-f]{32}")
private val windowsForbidden = Regex("[<>:\"|?*\\\\\u0000-\u001f]")

/**
 * Makes the workspace folder equal to the bucket's record, for the start of a studio that keeps its record in S3: files
 * the bucket holds and the folder lacks or holds with other content are fetched (a few at a time), and files only the
 * folder has are removed, with the folders they leave empty. A file is the same when its size and its MD5 are those of
 * the object; an object whose ETag is not an MD5 (a multipart upload, or server-side encryption with a key of the
 * account) cannot be compared, so it is fetched again. Nothing is done with no mirror. The folder is a working copy
 * that only S3 mode uses (see [workingCopyOf]), so it is always leveled: an empty bucket gives an empty folder, which
 * is a first start.
 *
 * Refused with a [StorageStartException], and nothing changed, when the bucket holds objects but no workspace.json: a
 * first start in it was not finished, because that file is written last. A bucket that cannot be read, or an object
 * that cannot be fetched, is refused with the reason.
 */
fun fillFromBucket(ws: Workspace): SyncReport? {
    val mirror = ws.mirror ?: return null
    val remote = try {
        mirror.list()
    } catch (e: ObjectStoreException) {
        throw StorageStartException("The workspace in ${mirror.location} cannot be read. ${e.message}")
    }
    val (usable, unusable) = remote.partition { safeKey(ws.root, it.key) != null }
    unusable.forEach {
        serverLog.warn(
            "Skipped the object {} in {}: its name cannot be a file in the workspace.",
            it.key.take(80),
            mirror.location
        )
    }

    val wanted = usable.associateBy { it.key }
    if (remote.isNotEmpty() && WORKSPACE_MARKER !in wanted) throw unfinishedFirstStart(mirror)

    val local = localFiles(ws.root)
    val extras = local.keys.filter { it !in wanted }
    extras.forEach { Files.deleteIfExists(local.getValue(it)) }
    removeEmptyFolders(ws.root)

    val stale = wanted.values.filter { differs(it, local[it.key]) }
    val fetched = try {
        fetch(ws, stale)
    } catch (e: ObjectStoreException) {
        throw StorageStartException(
            "The workspace in ${mirror.location} cannot be copied to this computer. ${e.message}"
        )
    }

    return SyncReport(
        downloaded = fetched,
        unchanged = wanted.size - stale.size,
        removed = extras.size,
        skipped = unusable.size
    ).also {
        serverLog.info(
            "The workspace is level with {}: {} fetched, {} already the same, {} removed from this computer.",
            mirror.location,
            it.downloaded,
            it.unchanged,
            it.removed
        )
    }
}

/**
 * The refusal for a bucket that holds objects but no workspace.json: a first start in it did not finish, and the two
 * ways out are named.
 */
private fun unfinishedFirstStart(mirror: WorkspaceMirror) = StorageStartException(
    "${mirror.location} holds files but no workspace.json, so a first start in it was not finished, and the studio " +
        "will not seed into it. Use another $S3_PREFIX_SETTING, or remove the objects under ${mirror.location}."
)

/** The name of the file whose presence says that a first start finished. */
private const val WORKSPACE_MARKER = "workspace.json"

/**
 * The path of [key] under [root] when it can be a file there (no empty, "." or ".." name, nothing Windows cannot
 * create, no name that leaves the root), else null.
 */
private fun safeKey(root: Path, key: String): Path? {
    val names = key.split('/')
    val unsafe = names.any {
        it.isEmpty() || it == "." || it == ".." || windowsForbidden.containsMatchIn(it) ||
            it.endsWith(".") || it.endsWith(" ") || isWindowsDeviceName(it)
    }
    if (unsafe) return null

    val path = try {
        root.resolve(key).normalize()
    } catch (_: InvalidPathException) {
        return null
    }

    return path.takeIf { it.startsWith(root) && it != root }
}

/** Every regular file under [root], by its key (path inside the root, forward slashes). */
private fun localFiles(root: Path): Map<String, Path> {
    if (!Files.isDirectory(root)) return emptyMap()

    return Files.walk(root).use { stream ->
        stream
            .filter { Files.isRegularFile(it) }
            .toList()
            .associateBy { root.relativize(it).joinToString("/") { name -> name.toString() } }
    }
}

/** Removes every folder under [root] that holds nothing, the deepest first; [root] itself stays. */
private fun removeEmptyFolders(root: Path) {
    if (!Files.isDirectory(root)) return

    val folders = Files.walk(root).use { stream ->
        stream
            .filter { Files.isDirectory(it) && it != root }
            .sorted(Comparator.reverseOrder())
            .toList()
    }
    folders.forEach { folder ->
        val isEmpty = Files.list(folder).use { !it.findAny().isPresent }
        if (isEmpty) Files.deleteIfExists(folder)
    }
}

/**
 * True when the file [local] is not the object [remote]: it is missing, or its size differs, or its MD5 is not the
 * object's (an ETag that is no MD5 always differs).
 */
private fun differs(remote: StoredObject, local: Path?): Boolean {
    if (local == null || Files.size(local) != remote.size) return true

    val etag = remote.etag?.lowercase()
    return etag == null || !md5Etag.matches(etag) || md5Of(local) != etag
}

/** The MD5 of the bytes of [file], as lower-case hex: the form of an S3 ETag. */
private fun md5Of(file: Path): String = HexFormat
    .of()
    .formatHex(MessageDigest.getInstance("MD5").digest(Files.readAllBytes(file)))

/**
 * How many objects are held in memory at once while the working copy is filled: the files are written as each group
 * arrives.
 */
private const val FETCH_GROUP = 64

/**
 * Fetches [objects] a few at a time, in groups so that memory stays bounded, and writes each as a file under the root;
 * returns how many were written.
 */
private fun fetch(ws: Workspace, objects: List<StoredObject>): Int {
    val mirror = ws.mirror ?: return 0

    objects.chunked(FETCH_GROUP).forEach { group ->
        mirror.getAll(group.map { it.key }).forEachIndexed { index, bytes ->
            val stored = group[index]
            if (bytes == null) {
                throw ObjectStoreException(
                    StoreProblem.OTHER,
                    "The object ${stored.key.take(80)} was in the listing but is gone."
                )
            }

            val target = safeKey(ws.root, stored.key)!!
            Files.createDirectories(target.parent)
            Files.write(target, bytes)
        }
    }

    return objects.size
}
