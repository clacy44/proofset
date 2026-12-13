package io.github.clacy44.creative.studio.delivery

import okhttp3.Call
import okhttp3.EventListener

/**
 * How far one post got, so that a failure can be told truthfully: [built] is true once the request was made (a key that
 * cannot go into a header fails before), and [begun] once the client began to write it to the connection (a failure of the
 * secure connection before that sent nothing).
 */
internal class RequestProgress {
    @Volatile
    var built = false

    @Volatile
    var begun = false
}

/** Tells the [RequestProgress] carried by a request, as a tag, that its headers began to be written. */
internal object RequestProgressListener : EventListener() {
    override fun requestHeadersStart(call: Call) {
        call.request().tag(RequestProgress::class.java)?.begun = true
    }
}
