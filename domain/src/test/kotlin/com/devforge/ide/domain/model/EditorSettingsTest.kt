package com.devforge.ide.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorSettingsTest {
    @Test
    fun `out of range values are clamped`() {
        val settings = EditorSettings(fontSize = 4, tabSize = 3).normalized()
        assertEquals(EditorSettings.MIN_FONT_SIZE, settings.fontSize)
        assertEquals(4, settings.tabSize)
        assertEquals(EditorSettings.MAX_FONT_SIZE, EditorSettings(fontSize = 99).normalized().fontSize)
        assertEquals(2, EditorSettings(tabSize = 2).normalized().tabSize)
    }
}
