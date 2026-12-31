package moe.shizuku.manager.app

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTextAdaptationTest {

    @Test
    fun `no adaptation outside glass pipeline or without custom background`() {
        for (bgDark in listOf(true, false)) {
            for (night in listOf(true, false)) {
                assertEquals(
                    GlassTextAdaptation.MODE_NONE,
                    GlassTextAdaptation.mode(false, true, bgDark, night),
                )
                assertEquals(
                    GlassTextAdaptation.MODE_NONE,
                    GlassTextAdaptation.mode(true, false, bgDark, night),
                )
            }
        }
    }

    @Test
    fun `light theme with dark wallpaper needs light text overlay`() {
        assertEquals(
            GlassTextAdaptation.MODE_ON_DARK_BACKGROUND,
            GlassTextAdaptation.mode(true, true, backgroundDark = true, nightMode = false),
        )
    }

    @Test
    fun `dark theme with light wallpaper needs dark text overlay`() {
        assertEquals(
            GlassTextAdaptation.MODE_ON_LIGHT_BACKGROUND,
            GlassTextAdaptation.mode(true, true, backgroundDark = false, nightMode = true),
        )
    }

    @Test
    fun `matching brightness needs no overlay`() {
        assertEquals(
            GlassTextAdaptation.MODE_NONE,
            GlassTextAdaptation.mode(true, true, backgroundDark = false, nightMode = false),
        )
        assertEquals(
            GlassTextAdaptation.MODE_NONE,
            GlassTextAdaptation.mode(true, true, backgroundDark = true, nightMode = true),
        )
    }
}
