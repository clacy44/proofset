package io.github.clacy44.creative.studio.workspace

import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoredObject
import io.github.clacy44.creative.pipeline.storage.impl.openS3ObjectStore
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

/**
 * The setting that turns S3 on: the name of the bucket. With no value the studio keeps its workspace in a folder on
 * this computer.
 */
const val S3_BUCKET_SETTING = "S3_BUCKET"

/** The setting for the folder inside the bucket that holds the workspace. */
const val S3_PREFIX_SETTING = "S3_PREFIX"

/** The prefix used when [S3_PREFIX_SETTING] is not set. */
const val DEFAULT_S3_PREFIX = "proofset"

/**
 * How many objects are sent or fetched at the same time by one batch: a production of 60 creatives does not wait for
 * them one after another.
 */
const val UPLOAD_PARALLELISM = 8

/**
 * The files that say a folder of the workspace exists: with one of these gone, the next start shows no such campaign,
 * asset, brand or export.
 */
private val recordFiles = setOf("campaign.json", "asset.json", "brand.json", "export.json")

/**
 * The studio cannot start because the bucket it was told to use cannot be used. The sentence says why; the studio never
 * falls back to the folder.
 */
class StorageStartException(message: String) : SeedException(message)

/**
 * Runs [block], which writes to the workspace while the studio starts. A refusal of the bucket stops the start with a
 * [StorageStartException] that names the location and says why, so that the server and the desktop word it as they word
 * any refusal to start. With no mirror nothing is caught.
 */
inline fun <T> Workspace.duringStart(block: () -> T): T =
    try {
        block()
    } catch (e: ObjectStoreException) {
        throw StorageStartException(
            "${mirror?.location ?: "The workspace"} could not be written during the start. ${e.message}"
        )
    }

/**
 * The record of the workspace in an object store: every file of the workspace is an object under [prefix], at the key
 * that is its path inside the workspace folder ("campaigns/summer/campaign.json" is
 * "proofset/campaigns/summer/campaign.json"). The folder is a working copy of this. All keys given to and returned by a
 * mirror are relative to the prefix, with forward slashes. A failure is an [ObjectStoreException].
 */
class WorkspaceMirror(
    private val store: ObjectStore,
    prefix: String,
    private val parallelism: Int = UPLOAD_PARALLELISM
) {
    /** The prefix, with no slash at either end. */
    val prefix: String = prefix.trim('/')

    /** Where the workspace is kept, for a person: "s3://bucket/prefix". */
    val location: String = if (this.prefix.isEmpty()) store.location else "${store.location}/${this.prefix}"

    private fun objectKey(key: String): String = if (prefix.isEmpty()) key else "$prefix/$key"

    /** Throws [ObjectStoreException] unless the bucket answers and may be used. */
    fun check() = store.check()

    /** Stores [bytes] at [key] (relative to the prefix), replacing what is there. */
    fun put(key: String, bytes: ByteArray) = store.put(objectKey(key), bytes)

    /** Stores the bytes of [file] at [key] without reading the whole file into memory. */
    fun putFile(key: String, file: Path) = store.putFile(objectKey(key), file)

    /** The bytes at [key], or null when nothing is there. */
    fun get(key: String): ByteArray? = store.get(objectKey(key))

    /** Removes [key]; a key that is not there is not an error. */
    fun delete(key: String) = store.delete(objectKey(key))

    /** Every object of the workspace, with its key relative to the prefix. Objects outside the prefix are not seen. */
    fun list(): List<StoredObject> {
        val base = if (prefix.isEmpty()) "" else "$prefix/"

        return store.list(base)
            .filter { it.key.startsWith(base) && it.key.length > base.length }
            .map { it.copy(key = it.key.removePrefix(base)) }
    }

    /**
     * Removes every object whose key starts with "[folder]/"; returns how many there were. The folder's record file
     * (campaign.json, asset.json, brand.json or export.json, when it has one) goes first and on its own, so that a
     * delete that is refused part way leaves a folder with no record, which the next start does not show, and not a
     * record with some of its files gone. The rest go a few at a time.
     */
    fun deleteFolder(folder: String): Int {
        val base = objectKey(folder) + "/"
        val keys = store.list(base).map { it.key }
        val record = keys.firstOrNull { it.removePrefix(base) in recordFiles }

        record?.let { store.delete(it) }
        inParallel(keys.filter { it != record }) { store.delete(it) }

        return keys.size
    }

    /**
     * Stores every (`key`, bytes) pair, at most [parallelism] at a time. The first failure stops the rest from starting
     * and is thrown once the ones under way have ended.
     */
    fun putAll(items: List<Pair<String, ByteArray>>) =
        inParallel(items) { (key, bytes) -> store.put(objectKey(key), bytes) }

    /**
     * Fetches every key of [keys], at most [parallelism] at a time; the bytes come back in the order of [keys], null
     * for an object that is not there.
     */
    fun getAll(keys: List<String>): List<ByteArray?> = inParallel(keys) { store.get(objectKey(it)) }

    /**
     * Runs [work] on every one of [items], at most [parallelism] at a time, and returns the results in the order of
     * [items]; the first failure is thrown. Blocking by contract, like the stores: callers are on Dispatchers.IO or the
     * start thread.
     */
    private fun <T, R> inParallel(items: List<T>, work: (T) -> R): List<R> {
        if (items.size <= 1) return items.map(work)

        return runBlocking(Dispatchers.IO.limitedParallelism(parallelism)) {
            items
                .map { async { work(it) } }
                .awaitAll()
        }
    }
}

/** The bucket names a studio can use as a folder name: what S3 allows, which Windows can also create. */
private val bucketNamePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,254}")

/** The names between slashes in a prefix: plain names, as the workspace itself allows. */
private val prefixNamePattern = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,99}")

/** What is added to the name of the workspace folder to name the folder that only S3 mode uses. */
const val S3_FOLDER_SUFFIX = "-s3"

/**
 * The folder where the working copy of [bucket] and [prefix] lives: "<workspace>-s3/<bucket>/<prefix>", beside the
 * workspace folder [root] and not in it. S3 mode never reads, changes or removes anything in the folder of local mode,
 * and a working copy of one bucket and prefix never meets that of another.
 */
fun workingCopyOf(root: Path, bucket: String, prefix: String): Path {
    val base = root.toAbsolutePath().normalize()
    val folder = if (isWindowsDeviceName(bucket)) "$bucket-bucket" else bucket

    return base
        .resolveSibling((base.fileName?.toString() ?: "workspace") + S3_FOLDER_SUFFIX)
        .resolve(folder)
        .resolve(prefix)
}

/**
 * The workspace for [root] as the settings say: with [S3_BUCKET_SETTING] unset (or blank) it is the plain folder
 * [root], as it always was, and nothing calls an object store. With a bucket set, the bucket is checked at once and the
 * workspace keeps its record in it ([S3_PREFIX_SETTING], default [DEFAULT_S3_PREFIX]); its folder on this computer is
 * then a working copy in [workingCopyOf], never [root]. A bucket that cannot be used stops the start with a
 * [StorageStartException] that says why: there is no fallback to the folder. [openStore] makes the store for a bucket
 * name; tests replace it.
 */
fun openWorkspace(
    root: Path,
    settings: Map<String, String>,
    openStore: (bucket: String) -> ObjectStore = ::openS3ObjectStore
): Workspace {
    val bucket = settings[S3_BUCKET_SETTING]?.trim().orEmpty()
    if (bucket.isEmpty()) return Workspace(root)

    if (!bucketNamePattern.matches(bucket)) {
        throw StorageStartException(
            "The setting $S3_BUCKET_SETTING (\"${bucket.take(60)}\") is not a bucket name. Use the name of the " +
                "bucket, with letters, digits, dots and dashes."
        )
    }

    val prefix = settings[S3_PREFIX_SETTING]
        ?.trim()
        ?.trim('/')
        ?.takeIf { it.isNotEmpty() }
        ?: DEFAULT_S3_PREFIX
    if (prefix.split('/').any { !prefixNamePattern.matches(it) || it.endsWith('.') || isWindowsDeviceName(it) }) {
        throw StorageStartException(
            "The setting $S3_PREFIX_SETTING (\"${prefix.take(60)}\") is not a plain folder name inside the bucket. " +
                "Use letters, digits, dots, dashes and underscores, with slashes between names."
        )
    }

    val mirror = try {
        WorkspaceMirror(openStore(bucket), prefix).also { it.check() }
    } catch (e: ObjectStoreException) {
        throw StorageStartException(
            "$S3_BUCKET_SETTING is set to $bucket, so everything is kept in Amazon S3, but the bucket cannot be " +
                "used. ${e.message} Proofset does not fall back to a folder on this computer."
        )
    }

    return Workspace(workingCopyOf(root, bucket, prefix), mirror)
}
