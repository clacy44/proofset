package io.github.clacy44.creative.pipeline.generate

/**
 * The kind of answer a layout call asks a model for, which decides the schema the provider is asked to answer to:
 * [PLAN] is a layout plan, [DIRECTION] is an art direction (a name, an idea and the direction) that the studio expands
 * into a plan, [CAST] is the cast of a request: a style and a cell for each candidate.
 */
enum class AnswerSchema {
    PLAN,
    DIRECTION,
    CAST
}
