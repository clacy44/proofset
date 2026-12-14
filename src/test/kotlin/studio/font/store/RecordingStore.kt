package io.github.clacy44.creative.studio.font.store

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.StoredObject
import java.util.concurrent.CopyOnWriteArrayList

/** A bucket that remembers what it was asked to put and delete, in order, and keeps the objects in [inner]. */
internal class RecordingStore(private val inner: ObjectStore) : ObjectStore {

    val calls = CopyOnWriteArrayList<String>()

    override val location: String get() = inner.location

    override fun check() = inner.check()

    override fun put(key: String, bytes: ByteArray) {
        calls += "put $key"
        inner.put(key, bytes)
    }

    override fun get(key: String): ByteArray? = inner.get(key)

    override fun delete(key: String) {
        calls += "delete $key"
        inner.delete(key)
    }

    override fun list(prefix: String): List<StoredObject> = inner.list(prefix)

    override fun exists(key: String): Boolean = inner.exists(key)
}
