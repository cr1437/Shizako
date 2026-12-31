package moe.shizuku.manager.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {

    @Test
    fun `black and white have maximum contrast`() {
        assertEquals(21f, Contrast.ratio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, Contrast.ratio(Color.White, Color.White), 0.001f)
    }

    @Test
    fun `readableTextOn picks dark text on light background and light text on dark background`() {
        assertEquals(Color.Black, Contrast.readableTextOn(Color.White))
        assertEquals(Color.White, Contrast.readableTextOn(Color.Black))
    }

    @Test
    fun `readableTextOn keeps preferred color when it is already readable`() {
        val preferred = Color(0xFF7A0F1F)
        assertEquals(preferred, Contrast.readableTextOn(Color.White, preferred))
    }

    @Test
    fun `ensureReadable leaves compliant colors untouched`() {
        val fg = Color(0xFF16161C)
        val bg = Color(0xFFF7F7FA)
        assertEquals(fg, Contrast.ensureReadable(fg, bg))
    }

    @Test
    fun `ensureReadable lifts low contrast text above AA on both light and dark backgrounds`() {
        val backgrounds = listOf(
            Color(0xFFF7F7FA),
            Color(0xFFFFFFFF),
            Color(0xFFB8B8C0),
            Color(0xFF2A2030),
            Color(0xFF101014),
            Color(0xFF000000),
        )
        val foregrounds = listOf(
            Color(0xFF16161C),
            Color(0xFFF2F2F5),
            Color(0xFF9A9AA3),
            Color(0xFFFF9CA8),
            Color(0xFFB3261E),
            Color(0xFF6750A4),
        )
        for (bg in backgrounds) {
            for (fg in foregrounds) {
                val safe = Contrast.ensureReadable(fg, bg)
                val ratio = Contrast.ratio(safe, bg)
                assertTrue("fg=$fg bg=$bg -> $safe ratio=$ratio", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun `ensureReadable composites alpha foreground before measuring`() {
        val white60 = Color.White.copy(alpha = 0.6f)
        val dark = Color(0xFF101014)
        val safe = Contrast.ensureReadable(white60, dark)
        assertTrue(Contrast.ratio(safe, dark) >= 4.5f)
    }

    @Test
    fun `compositeOver blends tinted chip background correctly`() {
        val base = Color(0xFFF7F7FA)
        val tint = Color(0xFF1F1F28).copy(alpha = 0.18f)
        val blended = Contrast.flatten(tint, base)
        assertEquals(1f, blended.alpha, 0.0001f)
        assertTrue(blended.red > tint.red)
        assertTrue(blended.red < base.red)
    }

    @Test
    fun `ensureBackgroundContrast darkens light track for a fixed white thumb`() {
        val thumb = Color(0xFFFAFAFA)
        for (track in listOf(Color.White, Color(0xFFFF9CA8), Color(0xFFE3E3E3), Color(0xFFB8B8C0))) {
            val safe = Contrast.ensureBackgroundContrast(thumb, track, Contrast.MIN_RATIO_LARGE)
            assertTrue("track=$track -> $safe", Contrast.ratio(thumb, safe) >= Contrast.MIN_RATIO_LARGE)
        }
        // 已达标时原样返回，不改变深色主题的主色观感
        val darkTrack = Color(0xFF6750A4)
        assertEquals(darkTrack, Contrast.ensureBackgroundContrast(thumb, darkTrack, Contrast.MIN_RATIO_LARGE))
    }
}
