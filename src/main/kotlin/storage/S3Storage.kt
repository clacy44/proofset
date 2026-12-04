package io.github.clacy44.creative.storage

import io.github.clacy44.creative.model.InvalidInputException
import java.io.IOException
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.NoSuchKeyException

/** The start of every address that names an S3 bucket. */
internal const val S3_SCHEME = "s3://"

private const val MAX_REASON_LENGTH = 300

/**
 * Storage in an Amazon S3 bucket, with every key placed under [prefix] (empty for the top of the bucket).
 * The SDK's client is blocking, which matches the blocking [Storage] interface.
 * Each call passes a lambda that fills in the SDK's request builder; headObject fetches an object's metadata without its
 * bytes, so exists downloads nothing.
 */
class S3Storage(private val s3: S3Client, private val bucket: String, private val prefix: String) : Storage {
    override fun exists(key: String): Boolean =
        inStorage(key) {
            try {
                s3.headObject { it.bucket(bucket).key(objectKey(key)) }
                true
            } catch (e: NoSuchKeyException) {
                // NoSuchKeyException is also an SdkException, so it is caught here, before inStorage would report it
                // as a failure: "not there" is the answer this operation exists to give.
                false
            }
        }

    override fun read(key: String): ByteArray =
        inStorage(key) { s3.getObjectAsBytes { it.bucket(bucket).key(objectKey(key)) }.asByteArray() }

    override fun write(key: String, bytes: ByteArray) {
        inStorage(key) {
            // The content type is what lets a browser show the object instead of downloading it.
            s3.putObject({ it.bucket(bucket).key(objectKey(key)).contentType(contentTypeOf(key)) }, RequestBody.fromBytes(bytes))
        }
    }

    override fun locationOf(key: String): String = "$S3_SCHEME$bucket/${objectKey(key)}"

    private fun objectKey(key: String): String {
        require(key.isNotBlank()) { "storage key must not be blank" }
        return if (prefix.isEmpty()) key else "$prefix/$key"
    }

    // Turns the SDK's own exception type into the IOException the Storage interface promises, naming the object.
    private fun <T> inStorage(key: String, action: () -> T): T =
        try {
            action()
        } catch (e: SdkException) {
            throw IOException("${locationOf(key)}: ${e.message}", e)
        }

    private fun contentTypeOf(key: String): String =
        when (key.substringAfterLast('.').lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "json" -> "application/json"
            "html" -> "text/html; charset=utf-8"
            else -> "application/octet-stream"
        }
}

/**
 * Splits an s3://bucket/prefix address into the bucket and the prefix, with the slashes around the prefix trimmed.
 * Throws [InvalidInputException] when the address names no bucket.
 */
internal fun parseS3Location(location: String): Pair<String, String> {
    val rest = location.removePrefix(S3_SCHEME)
    val bucket = rest.substringBefore('/')
    if (bucket.isEmpty()) {
        throw InvalidInputException("storage location", listOf("\"$location\" names no bucket; expected s3://bucket/prefix"))
    }
    return bucket to rest.substringAfter('/', "").trim('/')
}

/**
 * Opens the S3 storage that an s3://bucket/prefix address names. Region and credentials come from the SDK's default chain:
 * environment variables, then the files in ~/.aws. The bucket is checked at once so that a wrong name, a wrong region or
 * missing credentials stops the run before any image is paid for.
 */
fun openS3Storage(location: String): S3Storage {
    val (bucket, prefix) = parseS3Location(location)
    try {
        val s3 = S3Client.create()
        s3.headBucket { it.bucket(bucket) }
        return S3Storage(s3, bucket, prefix)
    } catch (e: SdkException) {
        val reason = e.message.orEmpty().lines().first().take(MAX_REASON_LENGTH)
        val hint = "the region and credentials come from AWS_REGION, AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY, or from ~/.aws"
        throw InvalidInputException("storage location", listOf("cannot open $location: $reason", hint))
    }
}
