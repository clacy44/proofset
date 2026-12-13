package io.github.clacy44.creative.pipeline.template.plan.fill

/** [count] and the word [singular] in the number the count asks for: "1 column", "2 columns". */
internal fun counted(count: Int, singular: String): String = if (count == 1) "$count $singular" else "$count ${singular}s"
