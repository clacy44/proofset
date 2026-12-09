package io.github.clacy44.creative.pipeline.storage.impl

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoredObject
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * A bucket held in memory, so that no test reaches AWS. It records every call ([calls]), can be made to refuse
 * ([refusing]: a function from the operation and key to the failure, or null to let it through) and measures how many
 * puts ran at the same moment ([mostAtOnce]).
 */
class MemoryObjectStore(override val location: String = "s3://test-bucket") : ObjectStore {
    private val objects = ConcurrentHashMap<String, ByteArray>()
    val calls = CopyOnWriteArrayList<String>()

    /** Decides, for each call ("put", "get", "delete", "list", "exists", "check") and key, whether it fails. */
    @Volatile var refusing: (operation: String, key: String) -> ObjectStoreException? = { _, _ -> null }

    /** How long each put, get and delete takes, in milliseconds, so that calls overlap in time. */
    @Volatile var delayMs = 0L

    /**
     * False gives every object an ETag that is not an MD5 (as a multipart upload or a bucket with its own encryption
     * key does).
     */
    @Volatile var plainEtags = true
    private val now = AtomicInteger()

    /** The most put, get and delete calls that were running at the same moment. */
    @Volatile var mostAtOnce = 0
        private set

    val keys: Set<String> get() = objects.keys.toSortedSet()

    fun bytes(key: String): ByteArray? = objects[key]

    /** Puts an object without recording a call: for a test that sets the bucket up. */
    fun seed(key: String, bytes: ByteArray) { objects[key] = bytes }

    private fun enter(operation: String, key: String) {
        calls += "$operation $key"
        refusing(operation, key)?.let { throw it }
    }

    private fun <T> timed(action: () -> T): T {
        val running = now.incrementAndGet()
        synchronized(this) { if (running > mostAtOnce) mostAtOnce = running }

        try {
            if (delayMs > 0)
                Thread.sleep(delayMs)

            return action()
        } finally {
            now.decrementAndGet()
        }
    }

    override fun check() = enter("check", "")

    override fun put(key: String, bytes: ByteArray) {
        enter("put", key)
        timed { objects[key] = bytes }
    }

    override fun get(key: String): ByteArray? {
        enter("get", key)
        return timed { objects[key] }
    }

    override fun delete(key: String) {
        enter("delete", key)
        timed { objects.remove(key) }
    }

    override fun list(prefix: String): List<StoredObject> {
        enter("list", prefix)

        return objects.entries.asSequence()
            .filter { it.key.startsWith(prefix) }
            .sortedBy { it.key }
            .map { StoredObject(it.key, it.value.size.toLong(), if (plainEtags) md5(it.value) else md5(it.value) + "-2") }
            .toList()
    }

    override fun exists(key: String): Boolean {
        enter("exists", key)
        return objects.containsKey(key)
    }

    fun md5(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes))
}
