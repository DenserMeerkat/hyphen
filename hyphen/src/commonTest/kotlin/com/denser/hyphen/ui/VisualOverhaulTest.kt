package com.denser.hyphen.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.denser.hyphen.ui.style.DividerLineStyle
import com.denser.hyphen.ui.style.HyphenStyleConfig
import com.denser.hyphen.ui.style.PillStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class VisualOverhaulTest {

    @Test
    fun `style config presets and DSL produce expected themed defaults and overrides`() {
        val light = HyphenStyleConfig.light()
        val dark = HyphenStyleConfig.dark()

        assertNotEquals(light.headings.h1.color, dark.headings.h1.color)
        assertNotEquals(light.link.color, dark.link.color)
        assertNotNull(light.code.inlinePill)
        assertNotNull(light.inline.highlightPill)
        assertNull(light.mentions.defaultPill)
        assertEquals(Color.Gray.copy(alpha = 0.08f), light.blockquote.backgroundColor)
        assertEquals(Color.Gray.copy(alpha = 0.4f), light.blockquote.barColor)

        val custom = HyphenStyleConfig.dark {
            code = code.copy(inlinePill = PillStyle(backgroundColor = Color.Red))
            mentions = mentions.copy(defaultPill = PillStyle(backgroundColor = Color.Blue))
            indentSpaces = 4
            divider = divider.copy(
                color = Color.Green,
                lineStyle = DividerLineStyle.Dashed,
                horizontalInset = 12.dp,
            )
        }

        assertEquals(Color.Red, custom.code.inlinePill?.backgroundColor)
        assertEquals(Color.Blue, custom.mentions.defaultPill?.backgroundColor)
        assertEquals(4, custom.indentSpaces)
        assertEquals(Color.Green, custom.divider.color)
        assertEquals(DividerLineStyle.Dashed, custom.divider.lineStyle)
        assertEquals(12.dp, custom.divider.horizontalInset)
    }
}
