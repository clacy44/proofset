package io.github.clacy44.creative.pipeline.template.plan.variety

/** [this] as a list in words: "a", "a and b", "a, b and c". */
internal fun List<String>.inWords(): String = if (size < 2) joinToString() else dropLast(1).joinToString(", ") + " and " + last()
