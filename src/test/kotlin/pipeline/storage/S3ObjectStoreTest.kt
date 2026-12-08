package io.github.clacy44.creative.pipeline.storage

import io.github.clacy44.creative.pipeline.storage.impl.S3_ATTEMPT_TIMEOUT_SECONDS
import io.github.clacy44.creative.pipeline.storage.impl.S3_CALL_TIMEOUT_SECONDS
import io.github.clacy44.creative.pipeline.storage.impl.S3ObjectStore
import io.github.clacy44.creative.pipeline.storage.impl.s3TimeoutSettings
import java.net.UnknownHostException
import java.time.Duration
import java.util.TreeMap
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import software.amazon.awssdk.awscore.exception.AwsErrorDetails
import software.amazon.awssdk.core.ResponseBytes
import software.amazon.awssdk.core.exception.ApiCallTimeoutException
import software.amazon.awssdk.core.exception.SdkClientException
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectResponse
import software.amazon.awssdk.services.s3.model.HeadBucketRequest
import software.amazon.awssdk.services.s3.model.HeadBucketResponse
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectResponse
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectResponse
import software.amazon.awssdk.services.s3.model.S3Exception
import software.amazon.awssdk.services.s3.model.S3Object

private const val ACCOUNT = "123456789012"
private const val ARN_TEXT = "arn:aws:iam::123456789012:user/demo"
private const val REQUEST_ID = "4442587FB7D0A2F9"
private const val EXTENDED_ID = "azQ3k2d9Pq0xYV7r5lFhJt1m8sW+uN4c6BgE0oA/iZ2yHnKfLvCwTb3dRe9XjUaM="

/**
 * A bucket held in memory behind the SDK's client interface; [failure] is thrown by every call when it is set; listings
 * come [pageSize] objects at a time.
 */
private class FakeBucketClient(
    var failure: SdkException? = null,
    val pageSize: Int = 1000
) : S3Client {
    val bytesByKey = TreeMap<String, ByteArray>()
    val contentTypeByKey = mutableMapOf<String, String>()

    override fun serviceName() = "s3"

    override fun close() = Unit

    override fun headBucket(request: HeadBucketRequest): HeadBucketResponse {
        failure?.let { throw it }
        return HeadBucketResponse.builder().build()
    }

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

    override fun deleteObject(request: DeleteObjectRequest): DeleteObjectResponse {
        failure?.let { throw it }
        bytesByKey.remove(request.key())
        return DeleteObjectResponse.builder().build()
    }

    override fun listObjectsV2(request: ListObjectsV2Request): ListObjectsV2Response {
        failure?.let { throw it }
        val after = request.continuationToken()
        val matching = bytesByKey.keys.filter { it.startsWith(request.prefix().orEmpty()) }.filter { after == null || it > after }
        val page = matching.take(pageSize)
        val more = matching.size > page.size
        return ListObjectsV2Response.builder()
            .contents(
                page.map {
                    S3Object.builder().key(it).size(bytesByKey.getValue(it).size.toLong()).eTag("\"etag-$it\"").build()
                }
            )
            .isTruncated(more).nextContinuationToken(if (more) page.last() else null).build()
    }
}

private fun service(status: Int, code: String, message: String): SdkException =
    S3Exception
        .builder()
        .statusCode(status)
        .awsErrorDetails(AwsErrorDetails.builder().errorCode(code).errorMessage(message).build())
        .message(message)
        .build() as SdkException

class S3ObjectStoreTest {
    private val fake = FakeBucketClient()
    private val store = S3ObjectStore(fake, "my-bucket")

    @Test
    fun `put, get, exists, delete and list work on whole keys`() {
        store.put("proofset/a/b.json", byteArrayOf(1, 2, 3))
        store.put("proofset/a/c.png", byteArrayOf(4))
        store.put("other/x.json", byteArrayOf(5))
        assertContentEquals(byteArrayOf(1, 2, 3), store.get("proofset/a/b.json"))
        assertTrue(store.exists("proofset/a/c.png"))
        assertEquals(listOf("proofset/a/b.json", "proofset/a/c.png"), store.list("proofset/").map { it.key })
        assertEquals(listOf(3L, 1L), store.list("proofset/").map { it.size })
        assertEquals(
            "etag-proofset/a/b.json",
            store.list("proofset/").first().etag,
            "the quotes around an ETag are removed"
        )
        assertEquals("application/json", fake.contentTypeByKey["proofset/a/b.json"])
        assertEquals("image/png", fake.contentTypeByKey["proofset/a/c.png"])
        store.delete("proofset/a/b.json")
        assertFalse(store.exists("proofset/a/b.json"))
        assertNull(store.get("proofset/a/b.json"))
        assertEquals("s3://my-bucket", store.location)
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
            "noextension" to "application/octet-stream"
        ).forEach { (key, contentType) ->
            store.put(key, byteArrayOf(1, 2, 3))
            assertEquals(contentType, fake.contentTypeByKey[key], key)
        }
    }

    @Test
    fun `a listing that comes in several pages is returned whole and in order`() {
        val paged = FakeBucketClient(pageSize = 2)
        (1..5).forEach { paged.bytesByKey["p/k$it"] = ByteArray(it) }
        assertEquals((1..5).map { "p/k$it" }, S3ObjectStore(paged, "b").list("p/").map { it.key })
    }

    @Test
    fun `a missing object is not an error for get and exists`() {
        assertNull(store.get("nothing"))
        assertFalse(store.exists("nothing"))
    }

    private fun failing(failure: SdkException, call: () -> Unit): ObjectStoreException {
        fake.failure = failure
        return assertFailsWith<ObjectStoreException> { call() }
    }

    private fun assertNoAwsNames(e: Throwable) {
        val seen = e.message.orEmpty()
        listOf(ACCOUNT, ARN_TEXT, "arn:aws", REQUEST_ID, EXTENDED_ID, "AKIA").forEach { assertFalse(it in seen, "'$it' in: $seen") }
        assertNull(e.cause, "the SDK's exception is not kept as the cause, so its text cannot reach a log with a stack trace")
        assertEquals(seen, redactAws(seen), "the sentence is already free of what redactAws removes")
    }

    @Test
    fun `a refusal says that the sign-in may not use the bucket, and holds no ARN, account number or request id`() {
        val text = "User: $ARN_TEXT is not authorized to perform: s3:PutObject on resource: arn:aws:s3:::my-bucket/x (Service: S3, Status Code: 403, Request ID: $REQUEST_ID, Extended Request ID: $EXTENDED_ID)"
        val e = failing(service(403, "AccessDenied", text)) { store.put("x", byteArrayOf(1)) }
        assertEquals(StoreProblem.DENIED, e.problem)
        assertContains(e.message.orEmpty(), "my-bucket")
        assertNoAwsNames(e)
    }

    @Test
    fun `each kind of failure has its own sentence`() {
        val noBucket = failing(
            NoSuchBucketException
                .builder()
                .statusCode(404)
                .message("The specified bucket does not exist: $ARN_TEXT")
                .build() as SdkException
        ) { store.check() }
        assertEquals(StoreProblem.NO_BUCKET, noBucket.problem)
        assertContains(noBucket.message.orEmpty(), "my-bucket was not found")
        assertNoAwsNames(noBucket)
        assertEquals(StoreProblem.NO_BUCKET, failing(service(404, "NotFound", "")) { store.list("p/") }.problem, "not found on a call about the whole bucket is a missing bucket")
        assertEquals(StoreProblem.SIGNED_OUT, failing(service(400, "ExpiredToken", "The provided token has expired. $REQUEST_ID")) { store.put("x", byteArrayOf()) }.problem)
        assertEquals(StoreProblem.SIGNED_OUT, failing(SdkClientException.builder().message("Unable to load credentials from any of the providers in the chain AwsCredentialsProviderChain").build()) { store.check() }.problem)
        assertEquals(StoreProblem.NO_REGION, failing(SdkClientException.builder().message("Unable to load region from any of the providers in the chain").build()) { store.check() }.problem)
        assertEquals(StoreProblem.OFFLINE, failing(SdkClientException.builder().message("Unable to execute HTTP request: my-bucket.s3.amazonaws.com").cause(UnknownHostException("my-bucket.s3.amazonaws.com")).build()) { store.check() }.problem)
        assertEquals(StoreProblem.OFFLINE, failing(ApiCallTimeoutException.builder().message("timed out").build()) { store.put("x", byteArrayOf()) }.problem)
        assertEquals(StoreProblem.WRONG_REGION, failing(service(301, "PermanentRedirect", "The bucket you are attempting to access must be addressed using the specified endpoint.")) { store.check() }.problem)
    }

    @Test
    fun `a failure that fits no kind carries the service's error code and status only, and a failure of the client carries our own sentence and none of its text`() {
        val slow = failing(
            service(503, "SlowDown", "Please reduce your request rate. $REQUEST_ID $EXTENDED_ID $ARN_TEXT")
        ) { store.put("x", byteArrayOf()) }
        assertEquals(StoreProblem.OTHER, slow.problem)
        assertEquals("Amazon S3 refused the request (error SlowDown, status 503).", slow.message)
        val odd = failing(
            SdkClientException
                .builder()
                .message("Something odd with $ARN_TEXT in account $ACCOUNT, Request ID: $REQUEST_ID")
                .build()
        ) { store.get("x") }
        assertEquals(StoreProblem.OTHER, odd.problem)
        assertNoAwsNames(odd)
        assertEquals("Amazon S3 could not be used because of a problem in the AWS client.", odd.message)
        assertFalse("Something odd" in odd.message.orEmpty(), "nothing of the client's text is passed on")
    }

    @Test
    fun `the sentences about the region name the environment variable and the AWS settings file, not a line of the env file`() {
        val noRegion = failing(
            SdkClientException.builder().message("Unable to load region from any of the providers in the chain").build()
        ) { store.check() }
        assertContains(noRegion.message.orEmpty(), "AWS_REGION environment variable")
        assertContains(noRegion.message.orEmpty(), "~/.aws/config")
        val wrongRegion = failing(
            service(301, "PermanentRedirect", "The bucket must be addressed using the specified endpoint.")
        ) { store.check() }
        assertContains(wrongRegion.message.orEmpty(), "AWS_REGION environment variable")
        assertContains(wrongRegion.message.orEmpty(), "~/.aws/config")
    }

    @Test
    fun `the client is opened with a timeout for one try and one for the whole call`() {
        val settings = s3TimeoutSettings()
        assertEquals(Duration.ofSeconds(S3_ATTEMPT_TIMEOUT_SECONDS), settings.apiCallAttemptTimeout().get())
        assertEquals(Duration.ofSeconds(S3_CALL_TIMEOUT_SECONDS), settings.apiCallTimeout().get())
        assertTrue(settings.apiCallAttemptTimeout().get() < settings.apiCallTimeout().get())
    }
}
