// 이름과 역할은 SEED Design(Apache-2.0, Copyright 2025 주식회사 당근마켓) 의 시맨틱 색을 따른다.
// 값은 iOS 시스템 색(라벨, 배경, 구분선, 파랑)에 맞췄다(ADR 0058).
package io.github.nosorae.aiopic.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 역할 색. 이름은 SEED 시맨틱 색을 따른다. fg 는 글자와 아이콘, bg 는 칠하는 면, stroke 는 테두리와 구분선이다.
 * 값은 애플 스타일이다. 라이트는 흰 바탕에 회색 면, 다크는 검정 바탕에 짙은 회색 면이다. 두 테마 값이 다르면 다크 값, 라이트 값 순서로 적는다.
 *
 * - 강조 파랑은 둘로 나눈다. 칠하는 면(`bgBrandSolid`)은 `#0071E3`, 글자(`fgBrand`)는 회색 면 위에서도 4.5:1 을 넘게 라이트 `#0066CC` 다.
 * - `brandDecoration`: 등급 그래프, 진행 막대 같은 장식용 강조색. 라이트 값은 흰 글자 대비가 4.5:1 에 못 미쳐 글자 배경에 쓰지 않는다.
 */
@Immutable
class BomColors internal constructor(dark: Boolean) {
    val fgNeutral = if (dark) Color(0xFFF5F5F7) else Color(0xFF1D1D1F)
    val fgNeutralMuted = if (dark) Color(0xFF98989D) else Color(0xFF6E6E73)
    val fgNeutralSubtle = Color(0xFF8E8E93)
    val fgPlaceholder = if (dark) Color(0xFF636366) else Color(0xFFAEAEB2)
    val fgDisabled = if (dark) Color(0xFF48484A) else Color(0xFFC7C7CC)
    val fgBrand = if (dark) Color(0xFF409CFF) else Color(0xFF0066CC)
    val fgOnBrandSolid = Color.White
    val fgCritical = if (dark) Color(0xFFFF453A) else Color(0xFFD70015)
    val fgWarning = if (dark) Color(0xFFFF9F0A) else Color(0xFFB25000)
    val fgPositive = if (dark) Color(0xFF30D158) else Color(0xFF248A3D)
    val fgInformative = if (dark) Color(0xFF409CFF) else Color(0xFF0066CC)

    val bgLayerDefault = if (dark) Color.Black else Color.White
    val bgLayerBasement = if (dark) Color.Black else Color(0xFFF2F2F7)
    val bgLayerFloating = if (dark) Color(0xFF1C1C1E) else Color.White
    val bgNeutralWeak = if (dark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    val bgNeutralMuted = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    val bgDisabled = if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val bgBrandSolid = Color(0xFF0071E3)
    val bgBrandWeak = if (dark) Color(0xFF0A2540) else Color(0xFFE8F1FD)
    val bgBrandWeakPressed = if (dark) Color(0xFF0D3157) else Color(0xFFD6E6FB)
    val bgCriticalWeak = if (dark) Color(0xFF2A1215) else Color(0xFFFDEDEE)
    val bgOverlay = Color(0x66000000)

    val strokeNeutralWeak = if (dark) Color(0xA6545458) else Color(0x493C3C43)
    val strokeNeutralMuted = if (dark) Color(0x66545458) else Color(0x2E3C3C43)
    val strokeNeutralSubtle = if (dark) Color(0x40545458) else Color(0x1F3C3C43)
    val strokeBrandWeak = if (dark) Color(0xFF123F6E) else Color(0xFFB3D3F7)

    val brandDecoration = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
}

internal val BomLightColors = BomColors(dark = false)

internal val BomDarkColors = BomColors(dark = true)
