package io.github.clacy44.creative.studio

import org.slf4j.LoggerFactory

/**
 * Where the details go that a client must not be told: stack traces and file system messages hold paths and names of
 * this machine.
 */
internal val serverLog = LoggerFactory.getLogger("studio")
