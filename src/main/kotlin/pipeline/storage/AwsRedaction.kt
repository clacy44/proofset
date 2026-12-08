package io.github.clacy44.creative.pipeline.storage

private val arn = Regex("arn:aws[a-z0-9-]*:[^\\s\"'<>)\\]},;]*", RegexOption.IGNORE_CASE)
private val accessKey = Regex("(?<![A-Za-z0-9])(?:AKIA|ASIA|AIDA|AROA|AGPA|ANPA)[A-Z0-9]{12,20}(?![A-Za-z0-9])")
private val requestId = Regex(
    "(?i)(?:extended\\s+)?request[ _-]?id\\b(?:\\s*[:=]\\s*|\\s+(?=[A-Za-z0-9+/=_-]*\\d))[A-Za-z0-9+/=_-]{6,}"
)
private val amzHeader = Regex("(?i)x-amz-[a-z0-9-]+\\s*[:=]\\s*[A-Za-z0-9+/=_.-]+")
private val accountNumber = Regex("(?i)\\b(account(?:[ _-]?(?:id|number))?\\s*[:=#]?\\s*)\\d{12}(?![\\w-])(?!\\.\\d)")
private val accountInArn = Regex("(?<=::)\\d{12}(?=:)")

/**
 * [text] with what AWS puts in its error texts that names an account or a call removed: ARNs (which hold the account
 * number), a twelve-digit number that follows the word "account" or sits between "::" and ":", request ids and extended
 * request ids (after a colon or an equals sign, or a code with a digit in it), x-amz headers and access key ids. Any
 * other twelve-digit number and any other use of the words "request id" are left as they are. The one place that knows
 * these shapes: the S3 store words its failures without them, and a studio that keeps its record in S3 passes every
 * message, job event and answer through here as well.
 */
fun redactAws(text: String): String =
    text.replace(arn, "[aws-arn]")
        .replace(accessKey, "[aws-key]")
        .replace(amzHeader, "[aws-header]")
        .replace(requestId, "[aws-request-id]")
        .replace(accountNumber) { it.groupValues[1] + "[aws-account]" }
        .replace(accountInArn, "[aws-account]")
