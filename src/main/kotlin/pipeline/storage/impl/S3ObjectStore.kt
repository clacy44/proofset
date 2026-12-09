package io.github.clacy44.creative.pipeline.storage.impl

import io.github.clacy44.creative.pipeline.storage.ObjectStore
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.storage.StoreProblem
import io.github.clacy44.creative.pipeline.storage.StoredObject
import java.io.IOException
import java.nio.file.Path
import java.time.Duration
import software.amazon.awssdk.awscore.exception.AwsServiceException
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException
import software.amazon.awssdk.core.exception.ApiCallTimeoutException
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.NoSuchKeyException

/**
 * How long one try of one call to S3 may take, in seconds, before the SDK gives up on that try (and tries again, within
 * [S3_CALL_TIMEOUT_SECONDS]).
 */
const val S3_ATTEMPT_TIMEOUT_SECONDS = 10L

/**
 * How long one call to S3 may take in all, tries and pauses included, in seconds: a network that stops answering fails
 * a save with "cannot be reached" after this, not after minutes.
 */
const val S3_CALL_TIMEOUT_SECONDS = 30L

/** The start of every address that names an S3 bucket. */
internal const val S3_SCHEME = "s3://"

private const val NOT_FOUND = 404
private const val FORBIDDEN = 403
private val signedOutCodes = setOf(
    "ExpiredToken",
    "ExpiredTokenException",
    "InvalidToken",
    "InvalidAccessKeyId",
    "InvalidClientTokenId",
    "SignatureDoesNotMatch",
    "TokenRefreshRequired",
    "RequestExpired",
    "MissingAuthenticationToken"
)
private val wrongRegionCodes = setOf(
    "PermanentRedirect",
    "AuthorizationHeaderMalformed",
    "IllegalLocationConstraintException"
)
private val safeCode = Regex("[A-Za-z0-9._-]{1,60}")

/**
 * An S3 bucket as an [ObjectStore]. Keys are whole object keys: the caller puts its own prefix in front. The client is
 * the SDK's blocking one; region and credentials come from the SDK's default chain. Every failure of the SDK is turned
 * into an [ObjectStoreException] whose sentence is written here from the kind of failure, so that nothing the SDK says
 * (an ARN, an account number, a request id) is passed on.
 */
class S3ObjectStore(
    private val s3: S3Client,
    private val bucket: String
) : ObjectStore {
    override val location: String = "$S3_SCHEME$bucket"

    override fun check() {
        inBucket(bucketLevel = true) { s3.headBucket { it.bucket(bucket) } }
    }

    override fun put(key: String, bytes: ByteArray) {
        inBucket {
            s3.putObject(
                { request ->
                    request
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentTypeOf(key))
                },
                RequestBody.fromBytes(bytes)
            )
        }
    }

    override fun putFile(key: String, file: Path) {
        inBucket {
            s3.putObject(
                { request ->
                    request
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentTypeOf(key))
                },
                RequestBody.fromFile(file)
            )
        }
    }

    override fun get(key: String): ByteArray? =
        try {
            inBucket { s3.getObjectAsBytes { it.bucket(bucket).key(key) }.asByteArray() }
        } catch (_: MissingObject) {
            null
        }

    override fun delete(key: String) {
        inBucket { s3.deleteObject { it.bucket(bucket).key(key) } }
    }

    override fun list(prefix: String): List<StoredObject> =
        inBucket(bucketLevel = true) {
            val found = ArrayList<StoredObject>()
            var token: String? = null

            do {
                val page = s3.listObjectsV2 { request ->
                    request
                        .bucket(bucket)
                        .prefix(prefix)
                        .continuationToken(token)
                }
                page.contents().forEach { entry ->
                    val size = entry.size() ?: 0L
                    val etag = entry.eTag()?.trim('"')
                    found += StoredObject(entry.key(), size, etag)
                }
                token = if (page.isTruncated == true) page.nextContinuationToken() else null
            } while (token != null)

            found.sortedBy { it.key }
        }

    override fun exists(key: String): Boolean =
        try {
            inBucket { s3.headObject { it.bucket(bucket).key(key) } }
            true
        } catch (_: MissingObject) {
            false
        }

    /** Raised inside [inBucket] for an object that is not there; [get] and [exists] answer it, nothing else sees it. */
    private class MissingObject : Exception()

    /**
     * Runs [action] and turns what the SDK throws into an [ObjectStoreException]; an object that is not there is a
     * [MissingObject].
     */
    private fun <T> inBucket(bucketLevel: Boolean = false, action: () -> T): T =
        try {
            action()
        } catch (_: NoSuchKeyException) {
            throw MissingObject()
        } catch (e: SdkException) {
            throw storeFailure(e, bucket, bucketLevel)
        }
}

/**
 * The client settings that bound a call: [S3_ATTEMPT_TIMEOUT_SECONDS] for one try and [S3_CALL_TIMEOUT_SECONDS] for the
 * whole call.
 */
internal fun s3TimeoutSettings(): ClientOverrideConfiguration =
    ClientOverrideConfiguration.builder()
        .apiCallAttemptTimeout(Duration.ofSeconds(S3_ATTEMPT_TIMEOUT_SECONDS))
        .apiCallTimeout(Duration.ofSeconds(S3_CALL_TIMEOUT_SECONDS))
        .build()

/**
 * Opens the bucket named [bucket] with the SDK's client, whose region and credentials come from the default chain and
 * whose calls are bounded by [s3TimeoutSettings]; a client that cannot be made (no region, say) is an
 * [ObjectStoreException].
 */
fun openS3ObjectStore(bucket: String): S3ObjectStore {
    try {
        val client = S3Client
            .builder()
            .overrideConfiguration(s3TimeoutSettings())
            .build()

        return S3ObjectStore(client, bucket)
    } catch (e: SdkException) {
        throw storeFailure(e = e, bucket = bucket, bucketLevel = true)
    }
}

/**
 * What went wrong with [e], as a [StoreProblem]. A failure of a call about the whole bucket ([bucketLevel]) that says
 * "not found" means the bucket is not there.
 */
internal fun problemOf(e: SdkException, bucketLevel: Boolean): StoreProblem {
    if (e is AwsServiceException) {
        val code = e.awsErrorDetails()?.errorCode().orEmpty()

        return when {
            e is NoSuchBucketException || code == "NoSuchBucket" || (bucketLevel && e.statusCode() == NOT_FOUND) -> {
                StoreProblem.NO_BUCKET
            }
            code in wrongRegionCodes || e.statusCode() in 301..308 -> StoreProblem.WRONG_REGION
            code in signedOutCodes -> StoreProblem.SIGNED_OUT
            e.statusCode() == FORBIDDEN || code == "AccessDenied" -> StoreProblem.DENIED
            else -> StoreProblem.OTHER
        }
    }

    val text = e.message.orEmpty()

    return when {
        e is ApiCallTimeoutException || e is ApiCallAttemptTimeoutException || causedByNetwork(e) -> {
            StoreProblem.OFFLINE
        }
        text.contains("load region", ignoreCase = true) -> StoreProblem.NO_REGION
        text.contains("load credentials", ignoreCase = true) || text.contains("expired", ignoreCase = true) -> {
            StoreProblem.SIGNED_OUT
        }
        else -> StoreProblem.OTHER
    }
}

/** True when [e] or one of its first eight causes is an [IOException]: the request did not get through. */
private fun causedByNetwork(e: Throwable): Boolean {
    var cause: Throwable? = e
    var depth = 0

    while (cause != null && depth++ < 8) {
        if (cause is IOException) return true
        cause = cause.cause?.takeIf { it !== cause }
    }

    return false
}

/**
 * The [ObjectStoreException] for [e]: the sentence of its [StoreProblem], written here. Only a failure of the service
 * that fits no problem carries anything of what the SDK said, and then only the service's error code (when it is a
 * plain name) and status, which hold no names. A failure inside the client has a sentence of ours and none of the
 * client's text. The SDK's exception is not kept as the cause.
 */
internal fun storeFailure(e: SdkException, bucket: String, bucketLevel: Boolean): ObjectStoreException {
    val problem = problemOf(e, bucketLevel)

    val sentence = when (problem) {
        StoreProblem.NO_BUCKET -> "The bucket $bucket was not found. Check the bucket name (S3_BUCKET) and the region."
        StoreProblem.WRONG_REGION -> {
            "The bucket $bucket is in another region than the one in use. " +
                "Set the AWS_REGION environment variable to the region of the bucket, or set that region in " +
                "~/.aws/config."
        }
        StoreProblem.SIGNED_OUT -> {
            "There is no valid AWS sign-in: it is missing or it has expired. Sign in again (run aws login) and " +
                "try again."
        }
        StoreProblem.NO_REGION -> {
            "No AWS region is set. Set the AWS_REGION environment variable, or set a region in ~/.aws/config."
        }
        StoreProblem.DENIED -> {
            "AWS did not allow this. The signed-in identity may not use the bucket $bucket: it needs to list the " +
                "bucket and to read, write and delete objects under the prefix."
        }
        StoreProblem.OFFLINE -> "AWS cannot be reached. Check the network connection and try again."
        StoreProblem.OTHER -> otherSentence(e)
    }

    return ObjectStoreException(problem, sentence)
}

/**
 * The sentence for a failure that fits no other problem: the service's error code and status, or, for a failure inside
 * the client, one sentence of ours with none of the client's text.
 */
private fun otherSentence(e: SdkException): String {
    if (e is AwsServiceException) {
        val code = e.awsErrorDetails()?.errorCode()?.takeIf { safeCode.matches(it) }
        val detail = code?.let { " (error $it, status ${e.statusCode()})" } ?: " (status ${e.statusCode()})"

        return "Amazon S3 refused the request$detail."
    }

    return CLIENT_FAILURE_SENTENCE
}

/** What a person is told when the AWS client itself fails in a way that has no sentence of its own. */
private const val CLIENT_FAILURE_SENTENCE = "Amazon S3 could not be used because of a problem in the AWS client."

/**
 * The content type an object is stored with, from the extension of its [key]: it is what lets a browser show the object
 * instead of downloading it.
 */
internal fun contentTypeOf(key: String): String =
    when (key.substringAfterLast('.').lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "json" -> "application/json"
        "html" -> "text/html; charset=utf-8"
        "zip" -> "application/zip"
        "ttf" -> "font/ttf"
        else -> "application/octet-stream"
    }
