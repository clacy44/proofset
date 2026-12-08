package io.github.clacy44.creative.pipeline.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AwsRedactionTest {
    @Test
    fun `an ARN, an account number, a request id, an extended request id and an access key id are removed`() {
        val text = "User: arn:aws:iam::123456789012:user/demo is not authorized (Service: S3, Status Code: 403, Request ID: 4442587FB7D0A2F9, " +
            "Extended Request ID: azQ3k2d9Pq0xYV7r5lFhJt1m8sW+uN4c6BgE0oA/iZ2yHnKfLvCwTb3dRe9XjUaM=) key AKIAIOSFODNN7EXAMPLE account 210987654321."
        val clean = redactAws(text)
        listOf("123456789012", "arn:aws", "4442587FB7D0A2F9", "azQ3k2d9", "AKIAIOSFODNN7EXAMPLE", "210987654321").forEach { assertFalse(it in clean, "'$it' in: $clean") }
        assertEquals("User: [aws-arn] is not authorized (Service: S3, Status Code: 403, [aws-request-id], [aws-request-id]) key [aws-key] account [aws-account].", clean)
    }

    @Test
    fun `a twelve-digit number is an account number only where AWS puts one, and a request id only where it is given`() {
        assertEquals("in account [aws-account]", redactAws("in account 123456789012"))
        assertEquals("AccountId: [aws-account]", redactAws("AccountId: 123456789012"))
        assertEquals("arn-less user::[aws-account]:root", redactAws("arn-less user::123456789012:root"))
        assertEquals("[aws-request-id]", redactAws("Request ID 4442587FB7D0A2F9"))
        assertEquals("[aws-request-id]", redactAws("request-id=4442587FB7D0A2F9"))
    }

    @Test
    fun `the x-amz headers of a response are removed`() {
        assertEquals(
            "[aws-header] and [aws-header]",
            redactAws("x-amz-id-2: AbCdEf+gh/12= and x-amz-request-id: 0123456789ABCDEF")
        )
    }

    @Test
    fun `ordinary text, other numbers and ids of the studio are left as they are`() {
        listOf(
            "The creative hot-cake-mix/social-square/es-MX was saved at revision 12.",
            "ast_123456789012 is an asset id and 1765000000000 a time.",
            "It took 12345678901 bytes and the request identifier is shown elsewhere.",
            "s3://my-bucket/proofset/campaigns/summer/campaign.json",
            "Call 180012345678 today",
            "The request id should appear"
        ).forEach { assertEquals(it, redactAws(it)) }
    }
}
