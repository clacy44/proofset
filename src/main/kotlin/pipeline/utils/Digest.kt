package io.github.clacy44.creative.pipeline.utils

import java.security.MessageDigest
import java.util.HexFormat

/**
 * The SHA-256 of [bytes] in lower-case hex: the one form of digest that the studio stores, names files by and sends as
 * a validator.
 */
internal fun sha256Hex(bytes: ByteArray): String = HexFormat
    .of()
    .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
