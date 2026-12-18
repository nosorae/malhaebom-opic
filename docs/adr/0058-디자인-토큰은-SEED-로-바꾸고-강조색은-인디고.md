# 0058. 디자인 토큰은 SEED 로 바꾸고 강조색은 인디고로 한다

- 상태: 채택
- 날짜: 2026-12-18

## 배경

ADR 0018 에서 원티드 Montage v4.0.0 토큰과 컴포넌트를 `ui/design` 으로 옮겼다. 탭이 대화, 실수, 설정 셋으로 줄고 원어민 캐릭터가 화면 가운데에 서면서(ADR 0050, 0052) 화면이 채팅 앱에 가까워졌다. 회색이 푸른 기가 도는 Montage 중립색과 촘촘한 글자 스케일은 이 화면에서 딱딱하게 읽혔고, 주홍 강조색은 경고처럼 보였다. 상업적으로 쓸 수 있고 공개된 디자인 시스템으로 바꾼다.

## 후보

1. 당근 SEED Design(Apache-2.0): 2026년 7월에 다시 다듬었다. 토큰(`packages/rootage`)과 Figma 가 공개돼 있고 Compose 구현은 없다
2. Composables UI(MIT): Compose Multiplatform 컴포넌트 묶음. 무채색 기본형이라 색은 따로 입혀야 하고 화면 코드를 모두 바꿔 끼워야 한다
3. Material 3 Expressive(Apache-2.0): CMP 1.10 에 들어 있지만 실험 API 다. ADR 0018 에서 iOS 화면이 낯설어 뺐다
4. 토스 TDS: 앱인토스 안에서만 쓸 수 있어 제외했다
5. Montage 를 그대로 두고 값만 손본다

## 결정

1을 고른다. SEED 의 토큰 값만 옮기고 컴포넌트 코드는 지금 것을 살린다.

- 접두어는 `Montage` 대신 앱 이름에서 딴 `Bom` 이다. 당근 상호와 SEED 라는 이름을 코드 이름에 쓰지 않는다
- 역할 색 이름은 SEED 시맨틱 색을 따른다. 글자와 아이콘은 `fg`, 칠하는 면은 `bg`, 테두리와 구분선은 `stroke` 다. 화면이 실제로 쓰는 것만 옮긴다
- 글자는 SEED t1~t14 와 regular(400), medium(500), bold(700) 이다. 긴 영어 본문용 `t5Reading`(16sp, 줄 높이 26sp) 하나만 더한다. Pretendard SemiBold 는 쓰는 곳이 없어져 뺀다
- 버튼, 칩, 입력칸, 알림 대화상자의 높이와 모서리는 SEED action-button, chip, text-input, alert-dialog 값을 따른다
- 간격과 모서리 토큰은 값이 SEED dimension, radius 와 같아서 이름을 바꾸지 않는다
- 강조색은 SEED 의 당근 주황 대신 인디고다. 당근 로고, 상호, 캐릭터는 가져오지 않는다

| 쓰는 곳 | 라이트 | 다크 |
|---|---|---|
| 버튼, 글자, 선택 표시 | `#4F46E5` (흰 글자 대비 6.29:1) | `#A5A0FF` (`#16171B` 위 7.74:1, 위 글자는 검정 계열) |
| 그래프, 진행 막대 같은 장식 | `#7C7CF5` (흰 글자 대비 3.47:1, 글자 배경에 쓰지 않는다) | `#A5A0FF` |
| 옅은 면 | `#EEF0FF` | `#23233D` |

- 위험 글자색 라이트는 SEED red-700(`#FA342C`) 이 흰 바탕 대비 3.76:1 이라 red-800(`#CA1D13`, 5.68:1)을 쓴다

## 이유

SEED 는 한국어 앱을 기준으로 만든 토큰이라 Pretendard 와 글자 크기가 잘 맞고, 중립 회색이 따뜻해 채팅 화면이 부드럽게 읽힌다. 토큰만 옮기면 화면 코드는 이름만 바뀌고 동작은 그대로라 바꾸는 비용이 작다. 후보 2는 컴포넌트를 모두 바꿔 끼워야 해서 움직임 부품(ADR 0021)을 다시 만들어야 하고, 후보 3은 ADR 0018 에서 뺀 이유가 그대로 남는다. 후보 5는 화면이 딱딱하게 읽히는 문제를 풀지 못한다.

강조색 인디고는 당근 주황, 토스 파랑과 겹치지 않아 다른 앱으로 오인되지 않는다. 실수 탭의 맞음(초록), 틀림(빨강)과도 색상이 멀어 헷갈리지 않는다.

## 결과

ADR 0018 의 디자인 시스템 부분을 이 기록이 대체한다. 하단 탭과 뒤로가기를 네이티브로 그리는 결정은 0018 그대로다.

SEED 는 Compose 구현이 없어 토큰이 바뀌면 손으로 다시 옮긴다. 옮긴 커밋은 `THIRD_PARTY_LICENSES.md` 에 적는다. 앱 아이콘과 시작 화면 색은 강조색을 따라 같이 바꾼다.

## 근거

- [역할 색](../../ui/design/src/commonMain/kotlin/io/github/nosorae/aiopic/ui/design/BomColors.kt)
- [글자 스케일](../../ui/design/src/commonMain/kotlin/io/github/nosorae/aiopic/ui/design/BomTypography.kt)
- [대비 테스트](../../ui/design/src/commonTest/kotlin/io/github/nosorae/aiopic/ui/design/BomColorsTest.kt)
- [라이선스 고지](../../THIRD_PARTY_LICENSES.md)
