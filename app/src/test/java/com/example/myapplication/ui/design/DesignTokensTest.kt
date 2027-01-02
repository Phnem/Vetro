package com.example.myapplication.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.redesign.Redesign
import com.example.myapplication.ui.shared.theme.DarkBackground
import com.example.myapplication.ui.shared.theme.DarkTextSecondary
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.LightBackground
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SheetStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.myapplication.ui.shared.theme.BrandOrange as ClassicBrandOrange

/** Правила, на которых стоит новый дизайн: следующий цвет, размер или отступ обязан их сохранить. */
class DesignTokensTest {
    private val both = listOf(DayTones, NightTones)

    private fun contrast(a: Color, b: Color): Float {
        val one = a.luminance() + .05f
        val two = b.luminance() + .05f
        return maxOf(one, two) / minOf(one, two)
    }

    @After
    fun back() {
        DesignSwitch.current = VetroDesign.Classic
        DesignSwitch.dark = true
    }

    @Test
    fun `text is readable in every role`() {
        for (tones in both) {
            for (ground in listOf(tones.page, tones.panel, tones.active))
                for (text in listOf(tones.ink, tones.inkSoft))
                    assertTrue("${tones.isDark} $text on $ground", contrast(text, ground) >= 4.5f)
            assertTrue(contrast(tones.onAction, tones.action) >= 4.5f)
            for (ground in listOf(tones.page, tones.panel))
                for (mark in listOf(tones.signal, tones.action, tones.success))
                    assertTrue("${tones.isDark} $mark on $ground", contrast(mark, ground) >= 4.5f)
        }
    }

    @Test
    fun `every scale goes evenly away from the paper`() {
        for (tones in both) {
            for (scale in listOf(tones.main, tones.accent, tones.text)) {
                val steps = (10..100 step 10).map { contrast(scale[it], tones.ground) }
                assertEquals(steps.sorted(), steps)
                assertEquals(10, steps.toSet().size)
            }
            assertNotEquals(Color.Black, tones.ink)
            assertNotEquals(Color.Black, tones.ground)
        }
    }

    @Test
    fun `there are four text sizes`() {
        val roles = TextRole.entries.map { it.size }.toSet()
        assertEquals(4, roles.size)
        assertEquals(roles, (8..60).map { textRole(it.sp).size }.toSet())
        val styles = with(nextTypography(FontFamily.Default)) {
            listOf(displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall, titleLarge, titleMedium,
                titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall)
        }
        assertEquals(roles, styles.map { it.fontSize }.toSet())
        val mixed = buildAnnotatedString {
            withStyle(SpanStyle(fontSize = 44.sp)) { append("132") }
            withStyle(SpanStyle(fontSize = 15.sp)) { append(" из 220") }
        }.onRoles()
        assertEquals(listOf(32.sp, 16.sp), mixed.spanStyles.map { it.item.fontSize })
    }

    @Test
    fun `gaps and corners stand on the grid`() {
        for (half in 0..160) {
            val size = (half / 2f).dp
            assertEquals("$size", 0f, size.onGrid().value % 8f, 0f)
            if (size >= 6.dp) assertTrue("$size", size.cornerOnGrid().value >= 8f && size.cornerOnGrid().value % 8f == 0f)
        }
        // Капсула остаётся капсулой, а закругление мелкой детали не раздувается в кружок.
        assertEquals(999.dp, 999.dp.cornerOnGrid())
        assertEquals(2.5.dp, 2.5.dp.cornerOnGrid())
    }

    @Test
    fun `the classic design keeps its own values`() {
        DesignSwitch.current = VetroDesign.Classic
        assertEquals(Color(0xFFE85002), ClassicBrandOrange)
        assertEquals(ClassicBrandOrange, BrandOrange)
        assertEquals(Color(0xFF141211), DarkBackground)
        assertEquals(10.dp, 10.dp.step())
        assertEquals(12.dp, 12.dp.corner(next = 8.dp))
        assertEquals(RoundedCornerShape(22.dp), androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
        assertEquals(.825f, MotionTokens.standardFloat.dampingRatio)
        assertEquals(.60f, MotionTokens.pressFloat.dampingRatio)
    }

    @Test
    fun `a corner inside a card is the card corner less the gap`() {
        DesignSwitch.current = VetroDesign.Next
        assertEquals(Redesign.RadiusCard.corner() - Redesign.CardPadding, Redesign.RadiusInner)
        assertEquals(IosDesign.GroupRadius.corner() - IosDesign.GroupPadding.step(), IosDesign.RadiusMd.corner())
        assertEquals(SheetStyle.FloatCorner - IosDesign.SheetSideInset.step(), IosDesign.RadiusMd.corner())
    }

    @Test
    fun `the switch changes form and motion and leaves the colours alone`() {
        val colours = { listOf(DarkBackground, DarkTextSecondary, LightBackground, BrandOrange, BrandSand, Chosen, OnChosen) }
        val before = colours()
        DesignSwitch.current = VetroDesign.Next
        assertEquals(before, colours())
        assertEquals(8.dp, 10.dp.step())
        assertEquals(16.dp, 18.dp.corner())
        assertEquals(8.dp, 12.dp.corner(next = 8.dp))
        assertEquals(.84f, MotionTokens.standardFloat.dampingRatio)
        // Плееры и читалки берут исходное имя: их новый дизайн не перекрашивает.
        assertEquals(Color(0xFFE85002), ClassicBrandOrange)
    }
}
