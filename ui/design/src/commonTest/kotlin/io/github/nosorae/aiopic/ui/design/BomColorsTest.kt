package io.github.nosorae.aiopic.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ADR 0058 의 강조색 표와 대비 기준을 색 상수로 다시 잰다. */
class BomColorsTest {
    private val light = BomLightColors
    private val dark = BomDarkColors

    @Test
    fun `강조색은 SEED 당근 주황이 아니라 우리 인디고다`() {
        assertEquals(Color(0xFF4F46E5), light.bgBrandSolid)
        assertEquals(Color(0xFF4F46E5), light.fgBrand)
        assertEquals(Color(0xFF7C7CF5), light.brandDecoration)
        assertEquals(Color(0xFFA5A0FF), dark.bgBrandSolid)
        assertEquals(Color(0xFFA5A0FF), dark.fgBrand)
        assertEquals(Color(0xFFA5A0FF), dark.brandDecoration)
    }

    @Test
    fun `중립 색은 SEED 값 그대로다`() {
        assertEquals(Color.White, light.bgLayerDefault)
        assertEquals(Color(0xFF1A1C20), light.fgNeutral)
        assertEquals(Color(0xFF16171B), dark.bgLayerDefault)
        assertEquals(Color(0xFFF3F4F5), dark.fgNeutral)
    }

    @Test
    fun `본문 글자는 두 테마 모두 4_5 대 1 이상이다`() {
        for (c in listOf(light, dark)) {
            assertAtLeast(4.5, c.fgNeutral, c.bgLayerDefault)
            assertAtLeast(4.5, c.fgNeutralMuted, c.bgLayerDefault)
            assertAtLeast(4.5, c.fgNeutralMuted, c.bgNeutralWeak)
            assertAtLeast(4.5, c.fgBrand, c.bgLayerDefault)
            assertAtLeast(4.5, c.fgBrand, c.bgLayerFloating)
            assertAtLeast(4.5, c.fgBrand, c.bgBrandWeak)
            assertAtLeast(4.5, c.fgCritical, c.bgLayerDefault)
            assertAtLeast(4.5, c.fgCritical, c.bgCriticalWeak)
            assertAtLeast(4.5, c.fgOnBrandSolid, c.bgBrandSolid)
        }
    }

    @Test
    fun `라이트 장식색은 그림 대비만 넘는다`() {
        val ratio = contrast(Color.White, light.brandDecoration)
        assertTrue(ratio in 3.0..4.5, "장식색 흰 글자 대비 $ratio 는 3:1 이상 4.5:1 미만이어야 한다")
    }

    @Test
    fun `다크 강조색 위에는 흰 글자가 모자라 검정 계열을 쓴다`() {
        assertTrue(contrast(Color.White, dark.bgBrandSolid) < 4.5)
        assertAtLeast(7.0, dark.fgOnBrandSolid, dark.bgBrandSolid)
    }

    private fun assertAtLeast(min: Double, fg: Color, bg: Color) {
        val ratio = contrast(fg, bg)
        assertTrue(ratio >= min, "대비 $ratio 가 $min 보다 낮다 (글자 $fg, 배경 $bg)")
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val a = fg.compositeOver(bg).luminance() + 0.05
        val b = bg.luminance() + 0.05
        return max(a, b) / min(a, b)
    }
}
