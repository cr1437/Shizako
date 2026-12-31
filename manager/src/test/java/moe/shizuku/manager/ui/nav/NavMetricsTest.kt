package moe.shizuku.manager.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavMetricsTest {

    private val dimens = NavBarDimens(
        md3Height = 80,
        liquidHeight = 76,
        liquidMargin = 4,
        miuixHeight = 76,
        miuixMargin = 20,
        miuixBottomMargin = 12,
        glassComposeHeight = 92,
    )

    @Test
    fun `liquid glass host floats above the gesture bar`() {
        val m = NavMetrics.hostMetrics(dimens, NavBarStyle.LIQUID_GLASS, bottomInset = 24)
        assertEquals(76, m.height)
        assertEquals(4, m.marginStart)
        assertEquals(4, m.marginEnd)
        assertEquals(28, m.bottomMargin)
        assertEquals(92, m.composeHeight)
        assertEquals(76 + 28, NavMetrics.bottomSpace(dimens, NavBarStyle.LIQUID_GLASS, 24))
    }

    @Test
    fun `miuix host uses its own margins and no glass compose overflow`() {
        val m = NavMetrics.hostMetrics(dimens, NavBarStyle.MIUIX, bottomInset = 24)
        assertEquals(76, m.height)
        assertEquals(20, m.marginStart)
        assertEquals(20, m.marginEnd)
        assertEquals(36, m.bottomMargin)
        assertNull(m.composeHeight)
        assertEquals(76 + 36, NavMetrics.bottomSpace(dimens, NavBarStyle.MIUIX, 24))
    }

    @Test
    fun `md3 host fills bottom and folds gesture inset into its height`() {
        val m = NavMetrics.hostMetrics(dimens, NavBarStyle.MD3, bottomInset = 24)
        assertEquals(104, m.height)
        assertEquals(0, m.marginStart)
        assertEquals(0, m.marginEnd)
        assertEquals(0, m.bottomMargin)
        assertNull(m.composeHeight)
        assertEquals(104, NavMetrics.bottomSpace(dimens, NavBarStyle.MD3, 24))
    }

    @Test
    fun `bottom spacing always equals host height plus bottom margin`() {
        val insets = listOf(0, 16, 24, 48)
        for (style in NavBarStyle.values()) {
            for (inset in insets) {
                val m = NavMetrics.hostMetrics(dimens, style, inset)
                assertEquals(
                    "style=$style inset=$inset",
                    m.height + m.bottomMargin,
                    NavMetrics.bottomSpace(dimens, style, inset),
                )
            }
        }
    }

    @Test
    fun `miuix and liquid differ only in their margin tokens`() {
        val liquid = NavMetrics.hostMetrics(dimens, NavBarStyle.LIQUID_GLASS, 0)
        val miuix = NavMetrics.hostMetrics(dimens, NavBarStyle.MIUIX, 0)
        assertEquals(liquid.height, miuix.height)
        assertEquals(4, liquid.marginStart)
        assertEquals(20, miuix.marginStart)
        assertEquals(liquid.marginStart, liquid.bottomMargin)
        assertEquals(12, miuix.bottomMargin)
    }
}
