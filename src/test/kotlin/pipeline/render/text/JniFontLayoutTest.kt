package io.github.clacy44.creative.pipeline.render.text

import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

class JniFontLayoutTest {
    @Test
    fun `the JNI font layout is selected when the property is not set`() {
        val properties = Properties()

        useJniFontLayout(properties)

        assertEquals("false", properties.getProperty(FONT_LAYOUT_PROPERTY))
    }

    @Test
    fun `a value that is already set is left alone`() {
        val properties = Properties()
        properties.setProperty(FONT_LAYOUT_PROPERTY, "true")

        useJniFontLayout(properties)

        assertEquals("true", properties.getProperty(FONT_LAYOUT_PROPERTY))
    }

    @Test
    fun `every test JVM runs with the foreign-function font layout off`() {
        assertEquals(
            "false",
            System.getProperty(FONT_LAYOUT_PROPERTY),
            "The build must start each test JVM with -D$FONT_LAYOUT_PROPERTY=false."
        )
    }
}
