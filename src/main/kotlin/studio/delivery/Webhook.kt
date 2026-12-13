package io.github.clacy44.creative.studio.delivery

import okhttp3.HttpUrl

/**
 * The delivery webhook as it is set: the [address] that each post goes to and the [key] that goes with it in a header.
 * It is not a data class, so that no generated text (toString, copy, equals) can hold the address or the key; [host] is
 * what the page may be told, the address's host with its port when that is not the scheme's default.
 */
class Webhook(
    val address: HttpUrl,
    val key: String
) {

    val host: String = hostOf(address)

    override fun toString() = "Webhook(host=[hidden])"
}

/** The host of [address] as a person reads it: with the port when it is not the scheme's default, an IPv6 literal in brackets. */
private fun hostOf(address: HttpUrl): String {
    val name = if (':' in address.host) "[${address.host}]" else address.host

    return if (address.port == HttpUrl.defaultPort(address.scheme)) name else "$name:${address.port}"
}
