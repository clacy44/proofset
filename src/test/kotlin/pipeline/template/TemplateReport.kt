package io.github.clacy44.creative.pipeline.template

import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeMap

/**
 * build/template-report.txt: one section per test that reports, rewritten whole each time a section arrives, so the
 * file holds every section written so far in this run whichever test ran first.
 */
internal object TemplateReport {
    private val sections = TreeMap<String, String>()
    private val path = Path.of("build/template-report.txt")

    @Synchronized
    fun put(name: String, text: String) {
        sections[name] = text
        Files.createDirectories(path.parent)
        Files.writeString(path, sections.values.joinToString("\n"))
    }
}
