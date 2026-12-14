package io.github.clacy44.creative.studio.font

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

/** The messages the studio's logger gets while this is open. */
internal class StudioLog : AutoCloseable {

    private val appender = ListAppender<ILoggingEvent>().also { it.start() }
    private val logger = LoggerFactory.getLogger("studio") as Logger

    init {
        logger.addAppender(appender)
    }

    /** Every message so far, with its level, as "LEVEL text". */
    val messages: List<String> get() = appender.list.toList().map { "${it.level} ${it.formattedMessage}" }

    override fun close() {
        logger.detachAppender(appender)
    }
}
