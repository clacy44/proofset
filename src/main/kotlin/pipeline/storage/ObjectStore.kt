package io.github.clacy44.creative.pipeline.storage

import java.nio.file.Files
import java.nio.file.Path

/**
 * One object a store holds: its [key], its [size] in bytes and its [etag] (the store's fingerprint of the bytes), or
 * null when the store gives none.
 */
data class StoredObject(
    val key: String,
    val size: Long,
    val etag: String? = null
)

/**
 * A flat bucket of named objects, addressed by key: a path with forward slashes, such as
 * "proofset/campaigns/summer/campaign.json". This is the small part of an object store that the studio's copy of its
 * workspace needs: put, get, delete, list and exists, and one check that the store can be used at all. [Storage] is the
 * pipeline's smaller view of the same idea (no list, no delete). Every operation throws [ObjectStoreException] when the
 * store cannot do what was asked, with a reason written for a person.
 */
interface ObjectStore {
    /** Where the store is, written for a person: "s3://my-bucket". Used only in messages. */
    val location: String

    /**
     * Throws [ObjectStoreException] unless the store answers and may be used: the bucket is there and this sign-in may
     * reach it.
     */
    fun check()

    /** Stores [bytes] under [key], replacing anything already there. The object is whole or not there at all. */
    fun put(key: String, bytes: ByteArray)

    /**
     * Stores the bytes of [file] under [key]; a store that can send a file without reading it into memory overrides
     * this.
     */
    fun putFile(key: String, file: Path) = put(key, Files.readAllBytes(file))

    /** The bytes stored under [key], or null when there is nothing there. */
    fun get(key: String): ByteArray?

    /** Removes [key]. Removing a key that is not there is not an error. */
    fun delete(key: String)

    /** Every object whose key starts with [prefix], in key order, however many there are. */
    fun list(prefix: String): List<StoredObject>

    /** True when something is stored under [key]. */
    fun exists(key: String): Boolean
}
