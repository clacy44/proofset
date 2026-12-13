package io.github.clacy44.creative.pipeline.template.plan.concept

import kotlinx.serialization.serializer

/**
 * The word of an enum as the plan writes it, from the serial names of the enum, so that a text cannot name a word the
 * decoder does not take.
 */
internal inline fun <reified T : Enum<T>> T.wireWord(): String = serializer<T>().descriptor.getElementName(ordinal)
