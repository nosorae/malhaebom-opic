package io.github.nosorae.aiopic.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// 컴포넌트 스크린샷 테스트가 그리는 견본. 화면 문구가 아니라 모양 확인용이다.

@Composable
internal fun ButtonSamples() = Samples {
    BomButtonSize.entries.forEach { size ->
        Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
            BomButton("녹음 시작", {}, size = size, leadingIcon = Res.drawable.icon_normal_microphone)
            BomButton("다시 듣기", {}, size = size, type = BomButtonType.Assistive)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        BomButton("기록 지우기", {}, type = BomButtonType.Negative)
        BomButton("보내기", {}, enabled = false)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        BomButton("문항 고르기", {}, variant = BomButtonVariant.Outlined)
        BomButton("건너뛰기", {}, variant = BomButtonVariant.Outlined, type = BomButtonType.Assistive)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        BomButton("확인", {}, variant = BomButtonVariant.Text)
        BomButton("취소", {}, variant = BomButtonVariant.Text, type = BomButtonType.Assistive)
    }
}

@Composable
internal fun IconButtonSamples() = Samples {
    Row {
        BomIconButton(Res.drawable.icon_normal_close, "닫기", {})
        BomIconButton(Res.drawable.icon_normal_setting, "설정", {})
        BomIconButton(Res.drawable.icon_normal_play, "재생", {}, enabled = false)
    }
}

@Composable
internal fun ChipSamples() = Samples {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        BomChip("영화 보기", {}, active = true)
        BomChip("공원 가기", {})
        BomChip("요리", {}, enabled = false)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(BomSpacing.spacing8)) {
        BomChip("음악 감상", {}, active = true, variant = BomChipVariant.Outlined)
        BomChip("조깅", {}, variant = BomChipVariant.Outlined)
    }
}

@Composable
internal fun TextFieldSamples() = Samples {
    BomTextField("", {}, title = "API 키", placeholder = "키를 붙여 넣으세요", description = "기기 안에만 저장합니다")
    BomTextField("abc", {}, title = "API 키", description = "키 형식이 맞지 않습니다", error = true)
    BomTextField("읽기 전용", {}, enabled = false)
}

@Composable
internal fun ProgressBarSamples() = Samples {
    BomProgressBar(0f)
    BomProgressBar(0.4f)
    BomProgressBar(1f)
}

@Composable
internal fun TopBarSamples() = Column {
    BomTopBar("기록")
    BomTopBar(
        title = "문항 7 / 15",
        actions = { BomIconButton(Res.drawable.icon_normal_close, "나가기", {}) },
    )
}

@Composable
internal fun AlertSamples() = Samples {
    BomAlertContent(
        "진행과 녹음은 저장되고 나가 있는 동안 40분 타이머가 멈춥니다. 모의고사 탭의 이어 보기로 여기서부터 이어서 할 수 있습니다.",
        "나가기",
        {},
        title = "모의고사를 나갈까요?",
        cancel = "취소",
        negative = true,
    )
    BomAlertContent("마이크 권한이 있어야 답변을 녹음할 수 있습니다.", "설정 열기", {})
}

@Composable
internal fun ListCellSamples() = Column {
    BomListCell("화면 모드", caption = "시스템 따라가기", chevron = true, onClick = {})
    BomListCell("라이트", selected = true, onClick = {})
    BomListCell("다크", onClick = {})
    BomListCell("음성 전송 동의", caption = "동의하지 않음", enabled = false)
}

@Composable
internal fun SelectionControlSamples() = Samples {
    Row {
        BomCheckbox(checked = true, onCheckedChange = {})
        BomCheckbox(checked = false, onCheckedChange = {})
        BomCheckbox(checked = true, onCheckedChange = {}, enabled = false)
        BomRadio(selected = true, onClick = {})
        BomRadio(selected = false, onClick = {})
        BomRadio(selected = false, onClick = {}, enabled = false)
    }
}

@Composable
private fun Samples(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.padding(BomSpacing.spacing20),
        verticalArrangement = Arrangement.spacedBy(BomSpacing.spacing12),
        content = content,
    )
}
