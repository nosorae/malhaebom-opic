// 중립, 위험, 경고, 성공, 정보 색은 SEED Design(Apache-2.0, Copyright 2025 주식회사 당근마켓) 의
// packages/rootage/color.yaml 값이다. brand 계열만 이 앱의 인디고로 바꿨다(ADR 0058).
package io.github.nosorae.aiopic.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 역할 색. 이름은 SEED 시맨틱 색을 따른다. fg 는 글자와 아이콘, bg 는 칠하는 면, stroke 는 테두리와 구분선이다.
 * 두 테마 값이 다르면 다크 값, 라이트 값 순서로 적는다.
 *
 * - `fgCritical` 라이트는 SEED 의 red-700 이 흰 바탕 대비 3.8:1 이라 한 단계 진한 red-800 을 쓴다.
 * - `brandDecoration`: 등급 그래프, 진행 막대 같은 장식용 강조색. 라이트 값은 흰 글자 대비가 4.5:1 에 못 미쳐 글자 배경에 쓰지 않는다.
 * - `fgOnBrandSolid`: brand 면 위 글자와 아이콘 색. 다크 인디고 위에는 흰 글자 대비가 모자라 검정 계열을 쓴다.
 */
@Immutable
class BomColors internal constructor(dark: Boolean) {
    val fgNeutral = if (dark) Color(0xFFF3F4F5) else Color(0xFF1A1C20)
    val fgNeutralMuted = if (dark) Color(0xFFDCDEE3) else Color(0xFF555D6D)
    val fgNeutralSubtle = if (dark) Color(0xFFB0B3BA) else Color(0xFF868B94)
    val fgPlaceholder = if (dark) Color(0xFF868B94) else Color(0xFFB0B3BA)
    val fgDisabled = if (dark) Color(0xFF5B606A) else Color(0xFFD1D3D8)
    val fgBrand = if (dark) Color(0xFFA5A0FF) else Color(0xFF4F46E5)
    val fgOnBrandSolid = if (dark) Color(0xFF16171B) else Color.White
    val fgCritical = if (dark) Color(0xFFFF6E60) else Color(0xFFCA1D13)
    val fgWarning = if (dark) Color(0xFFCA901C) else Color(0xFF9B7821)
    val fgPositive = if (dark) Color(0xFF22B27F) else Color(0xFF079171)
    val fgInformative = if (dark) Color(0xFF41A2F9) else Color(0xFF217CF9)

    val bgLayerDefault = if (dark) Color(0xFF16171B) else Color.White
    val bgLayerBasement = if (dark) Color.Black else Color(0xFFF3F4F5)
    val bgLayerFloating = if (dark) Color(0xFF1D2025) else Color.White
    val bgNeutralWeak = if (dark) Color(0xFF2B2E35) else Color(0xFFF3F4F5)
    val bgNeutralMuted = if (dark) Color(0xFF1D2025) else Color(0xFFF7F8F9)
    val bgDisabled = if (dark) Color(0xFF2B2E35) else Color(0xFFF3F4F5)
    val bgBrandSolid = if (dark) Color(0xFFA5A0FF) else Color(0xFF4F46E5)
    val bgBrandWeak = if (dark) Color(0xFF23233D) else Color(0xFFEEF0FF)
    val bgBrandWeakPressed = if (dark) Color(0xFF2F2E55) else Color(0xFFE0E3FF)
    val bgCriticalWeak = if (dark) Color(0xFF322323) else Color(0xFFFDF0F0)
    val bgOverlay = Color(0x74000000)

    val strokeNeutralWeak = if (dark) Color(0x46D0DEFF) else Color(0x23000F33)
    val strokeNeutralMuted = if (dark) Color(0x17FFFFFF) else Color(0x10000000)
    val strokeNeutralSubtle = if (dark) Color(0x0DFFFFFF) else Color(0x0C000000)
    val strokeBrandWeak = if (dark) Color(0xFF3D3A80) else Color(0xFFC7CBFF)

    val brandDecoration = if (dark) Color(0xFFA5A0FF) else Color(0xFF7C7CF5)
}

internal val BomLightColors = BomColors(dark = false)

internal val BomDarkColors = BomColors(dark = true)
