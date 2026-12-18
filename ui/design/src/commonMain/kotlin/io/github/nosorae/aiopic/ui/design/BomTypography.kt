package io.github.nosorae.aiopic.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * SEED Design 글자 스케일 t1~t14(packages/rootage 의 font-size, line-height). 크기마다 regular(400), medium(500), bold(700) 세 굵기가 있다.
 *
 * SEED 에 없는 [t5Reading] 하나만 더했다. 영어 스크립트와 교정처럼 여러 줄을 읽는 본문은 줄 간격이 넓어야 덜 지친다.
 */
@Immutable
class BomTypography internal constructor(family: FontFamily) {
    val t1 = BomTextStyles(family, 11, 15)
    val t2 = BomTextStyles(family, 12, 16)
    val t3 = BomTextStyles(family, 13, 18)
    val t4 = BomTextStyles(family, 14, 19)
    val t5 = BomTextStyles(family, 16, 22)
    val t5Reading = BomTextStyles(family, 16, 26)
    val t6 = BomTextStyles(family, 18, 24)
    val t7 = BomTextStyles(family, 20, 27)
    val t8 = BomTextStyles(family, 22, 30)
    val t9 = BomTextStyles(family, 24, 32)
    val t10 = BomTextStyles(family, 26, 35)
    val t11 = BomTextStyles(family, 28, 38)
    val t12 = BomTextStyles(family, 32, 42)
    val t13 = BomTextStyles(family, 40, 52)
    val t14 = BomTextStyles(family, 48, 60)
}

@Immutable
class BomTextStyles internal constructor(family: FontFamily, size: Int, lineHeight: Int) {
    private val base = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    val regular = base.copy(fontWeight = FontWeight.Normal)
    val medium = base.copy(fontWeight = FontWeight.Medium)
    val bold = base.copy(fontWeight = FontWeight.Bold)
}
