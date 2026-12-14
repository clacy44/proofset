package io.github.clacy44.creative.pipeline.render.text

import java.util.Properties

/** The system property with which a JDK chooses between its foreign-function and its JNI text shaping. */
const val FONT_LAYOUT_PROPERTY = "sun.font.layout.ffm"

/**
 * Selects the JNI text shaping instead of the foreign-function one, unless [FONT_LAYOUT_PROPERTY] is set already in [properties].
 * Since Java 22 the JDK shapes text by calling into HarfBuzz through the foreign-function API, which calls back into the JVM from native
 * code; a collection can unload the class such a call targets, and the next call ends the JVM (JDK-8337753). The JNI path has no such call.
 * Call it first in every main, before any java.awt or sun.font class is loaded: the JDK reads the property once.
 */
fun useJniFontLayout(properties: Properties = System.getProperties()) {
    if (properties.getProperty(FONT_LAYOUT_PROPERTY) == null)
        properties.setProperty(FONT_LAYOUT_PROPERTY, "false")
}
