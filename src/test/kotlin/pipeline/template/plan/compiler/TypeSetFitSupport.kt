package io.github.clacy44.creative.pipeline.template.plan.compiler

/**
 * [problems] as one line for each distinct sentence with how many times it came: the font, the brand and the language
 * are left out of where it happened, and the numbers of what went wrong are written as N. Short enough to read, and the
 * same lines every run.
 */
internal fun groupedProblems(problems: List<String>, limit: Int = 40): String =
    problems.groupingBy { problem ->
        val where = problem.substringBefore(": ").replace(Regex(" \\[[^]]*]"), "").replace(
            Regex(" (migasol|larkwell) (en|es-MX)"),
            ""
        )
        where + ": " + problem.substringAfter(": ", "").replace(Regex("[0-9]+(\\.[0-9]+)?"), "N")
    }.eachCount().entries.sortedByDescending { it.value }.take(limit).joinToString("\n") { "${it.value}x ${it.key}" }
