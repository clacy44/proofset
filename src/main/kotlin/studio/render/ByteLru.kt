package io.github.clacy44.creative.studio.render

/**
 * A least-recently-used map bounded by the total weight of its values (bytes, not entries, because one 4096 px PNG
 * weighs as much as a thousand sprites). One value larger than the bound is not kept. Safe to share between threads.
 */
class ByteLru<V : Any>(
    private val maxBytes: Long,
    private val weight: (V) -> Long
) {

    private val entries = LinkedHashMap<String, V>(64, 0.75f, true)
    private var total = 0L

    @Synchronized
    fun get(key: String): V? = entries[key]

    @Synchronized
    fun put(key: String, value: V) {
        val size = weight(value)

        if (size > maxBytes)
            return

        entries.put(key, value)?.let { total -= weight(it) }
        total += size

        val iterator = entries.entries.iterator()

        while (total > maxBytes && iterator.hasNext()) {
            val oldest = iterator.next()

            if (oldest.key == key)
                continue

            total -= weight(oldest.value)
            iterator.remove()
        }
    }

    /** The bytes held now, for tests and the technical details. */
    @Synchronized
    fun size(): Long = total

    @Synchronized
    fun count(): Int = entries.size
}
