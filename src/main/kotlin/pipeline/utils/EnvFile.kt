package io.github.clacy44.creative.pipeline.utils

import io.github.clacy44.creative.pipeline.model.readInputFile
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads NAME=value lines from a settings file, the usual ".env", so a key does not have to be typed into every
 * terminal. Empty lines, lines starting with "#" and lines with no "=" are skipped. A file that does not exist gives no
 * settings.
 */
fun readEnvFile(file: Path): Map<String, String> {
    if (!Files.isRegularFile(file)) return emptyMap()
    return readInputFile("settings file", file)
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line -> line.substringBefore("=").trim() to unquote(line.substringAfter("=").trim()) }
}

/** Removes one pair of surrounding double or single quotes from a value, so KEY="abc" is read as abc. */
private fun unquote(value: String): String {
    val quoted = value.length >= 2 && (value.first() == '"' || value.first() == '\'') && value.last() == value.first()
    return if (quoted) value.substring(1, value.length - 1) else value
}

/**
 * The settings for a run: the file's values, overridden by any environment variable of the same name, so a key set in
 * the terminal always wins. A variable that is set but empty is ignored, so it cannot hide the file's value.
 */
fun settingsFrom(file: Path, environment: Map<String, String>): Map<String, String> =
    readEnvFile(file) + environment.filterValues { it.isNotBlank() }
