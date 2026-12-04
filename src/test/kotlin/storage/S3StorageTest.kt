package io.github.clacy44.creative.storage

import io.github.clacy44.creative.model.InvalidInputException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import software.amazon.awssdk.core.ResponseBytes
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectResponse
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectResponse
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectResponse
import software.amazon.awssdk.services.s3.model.S3Exception

/** A bucket held in memory, so no test reaches AWS. [failure] is thrown by every operation when it is set. */
private class FakeS3(var failure: S3Exception? = null) : S3Client {
    val bytesByKey = mutableMapOf<String, ByteArray>()
    val contentTypeByKey = mutableMapOf<String, String>()

    override fun serviceName() = "s3"

    override fun close() = Unit

    override fun headObject(request: HeadObjectRequest): HeadObjectResponse {
        failure?.let { throw it }
        if (request.key() !in bytesByKey) throw NoSuchKeyException.builder().message("not found").build()
        return HeadObjectResponse.builder().build()
    }

    override fun getObjectAsBytes(request: GetObjectRequest): ResponseBytes<GetObjectResponse> {
        failure?.let { throw it }
        val bytes = bytesByKey[request.key()] ?: throw NoSuchKeyException.builder().message("not found").build()
        return ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), bytes)
    }

    override fun putObject(request: PutObjectRequest, body: RequestBody): PutObjectResponse {
        failure?.let { throw it }
        bytesByKey[request.key()] = body.contentStreamProvider().newStream().readAllBytes()
        contentTypeByKey[request.key()] = request.contentType()
        return PutObjectResponse.builder().build()
    }
}

class S3StorageTest {
    private val bytes = byteArrayOf(1, 2, 3)
    private val fake = FakeS3()

    private fun storage(prefix: String = "campaigns") = S3Storage(fake, "my-bucket", prefix)

    @Test
    fun `write then exists and read round-trip`() {
        storage().write("a/b.png", bytes)
        assertTrue(storage().exists("a/b.png"))
        assertContentEquals(bytes, storage().read("a/b.png"))
    }

    @Test
    fun `exists is false for a missing key`() {
        assertFalse(storage().exists("a/b.png"))
    }

    @Test
    fun `the prefix is put in front of the key`() {
        storage("campaigns").write("a/b.png", bytes)
        storage("").write("a/b.png", bytes)
        assertEquals(setOf("campaigns/a/b.png", "a/b.png"), fake.bytesByKey.keys)
    }

    @Test
    fun `the content type comes from the extension`() {
        listOf(
            "x.png" to "image/png",
            "x.jpg" to "image/jpeg",
            "x.jpeg" to "image/jpeg",
            "x.json" to "application/json",
            "x.html" to "text/html; charset=utf-8",
            "x.bin" to "application/octet-stream",
            "noextension" to "application/octet-stream",
        ).forEach { (key, contentType) ->
            storage("").write(key, bytes)
            assertEquals(contentType, fake.contentTypeByKey[key], key)
        }
    }

    @Test
    fun `locationOf is the s3 address of the object`() {
        assertEquals("s3://my-bucket/campaigns/a/b.png", storage("campaigns").locationOf("a/b.png"))
        assertEquals("s3://my-bucket/a/b.png", storage("").locationOf("a/b.png"))
    }

    @Test
    fun `an S3 failure becomes an IOException naming the object`() {
        fake.failure = S3Exception.builder().statusCode(403).message("Access Denied").build() as S3Exception
        val failures = listOf(
            assertFailsWith<IOException> { storage().exists("a/b.png") },
            assertFailsWith<IOException> { storage().read("a/b.png") },
            assertFailsWith<IOException> { storage().write("a/b.png", bytes) },
        )
        failures.forEach {
            assertTrue(it.message.orEmpty().startsWith("s3://my-bucket/campaigns/a/b.png"), it.message)
            assertContains(it.message.orEmpty(), "Access Denied")
            assertTrue(it.cause is S3Exception)
        }
    }

    @Test
    fun `a blank key is rejected`() {
        assertFailsWith<IllegalArgumentException> { storage().exists(" ") }
        assertFailsWith<IllegalArgumentException> { storage().read("") }
        assertFailsWith<IllegalArgumentException> { storage().write("", bytes) }
    }

    @Test
    fun `parseS3Location splits the bucket from the prefix`() {
        assertEquals("bucket" to "", parseS3Location("s3://bucket"))
        assertEquals("bucket" to "some/prefix", parseS3Location("s3://bucket/some/prefix/"))
    }

    @Test
    fun `parseS3Location rejects an address with no bucket`() {
        listOf("s3://", "s3:///x").forEach { location ->
            val e = assertFailsWith<InvalidInputException> { parseS3Location(location) }
            assertContains(e.message.orEmpty(), "names no bucket")
        }
    }
}
