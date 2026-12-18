# 0059. 디자인 시스템은 SEED 구조에 애플 색과 IBM Plex Sans KR 을 얹는다

- 상태: 채택
- 날짜: 2026-12-18

## 배경

ADR 0018 에서 원티드 Montage v4.0.0 토큰과 컴포넌트를 `ui/design` 으로 옮겼다. 탭이 대화, 실수, 설정 셋으로 줄고 원어민 캐릭터가 화면 가운데에 서면서(ADR 0050, 0052) 화면이 채팅 앱에 가까워졌다. 푸른 기가 도는 Montage 회색과 주홍 강조색은 이 화면에서 딱딱하고 경고처럼 읽혔다. 상업적으로 쓸 수 있고 공개된 디자인 시스템을 바탕으로 더 현대적인 화면으로 바꾼다.

## 후보

디자인 시스템:

1. 당근 SEED Design(Apache-2.0): 토큰(`packages/rootage`)과 Figma 가 공개돼 있고 Compose 구현은 없다
2. Composables UI(MIT): Compose Multiplatform 컴포넌트 묶음. 화면 코드를 모두 바꿔 끼워야 한다
3. Material 3 Expressive(Apache-2.0): CMP 에서 아직 실험 API 이고, ADR 0018 에서 iOS 화면이 낯설어 뺐다
4. 토스 TDS: 앱인토스 안에서만 쓸 수 있어 제외했다

색은 인디고, 파랑, 풀잎색, 애플 스타일(iOS 시스템 색)을 미리보기로 비교했다. 글꼴은 Pretendard, Wanted Sans, SUIT, IBM Plex Sans KR 을 비교했다. 애플의 SF 글꼴은 애플 기기 밖에서 쓸 수 없는 라이선스라 후보에 넣지 않았다.

## 결정

SEED 의 토큰 구조와 크기 값에 애플 스타일 색과 IBM Plex Sans KR 을 얹는다. 컴포넌트 코드는 지금 것을 살린다.

- 접두어는 `Montage` 대신 앱 이름에서 딴 `Bom` 이다. 당근 상호와 SEED 라는 이름을 코드 이름에 쓰지 않는다
- 역할 색 이름은 SEED 시맨틱 색을 따른다. 글자와 아이콘은 `fg`, 칠하는 면은 `bg`, 테두리와 구분선은 `stroke` 다. 화면이 실제로 쓰는 것만 둔다
- 색 값은 iOS 시스템 색이다. 라이트는 흰 바탕에 `#F2F2F7` 회색 면, 다크는 검정 바탕에 `#1C1C1E`, `#2C2C2E` 면이다. 글자는 `#1D1D1F`, `#6E6E73`(다크 `#F5F5F7`, `#98989D`)
- 글자 크기는 SEED t1~t14 와 regular(400), medium(500), bold(700) 이다. 긴 영어 본문용 `t5Reading`(16sp, 줄 높이 26sp) 하나만 더한다
- 글꼴은 IBM Plex Sans KR Regular, Medium, Bold 다
- 버튼, 칩, 입력칸, 알림 대화상자의 높이와 모서리는 SEED action-button, chip, text-input, alert-dialog 값을 따른다
- 간격과 모서리 토큰은 값이 SEED dimension, radius 와 같아서 이름을 바꾸지 않는다

| 쓰는 곳 | 라이트 | 다크 |
|---|---|---|
| 버튼 면(위 글자 흰색) | `#0071E3` (흰 글자 대비 4.7:1) | `#0071E3` |
| 강조 글자, 선택 표시 | `#0066CC` (흰 바탕 5.57:1, 회색 면 4.99:1) | `#409CFF` (검정 바탕 7.42:1) |
| 그래프, 진행 막대 같은 장식 | `#007AFF` (흰 글자 대비 4.02:1, 글자 배경에 쓰지 않는다) | `#0A84FF` |
| 옅은 면 | `#E8F1FD` | `#0A2540` |

## 이유

SEED 는 한국어 앱을 기준으로 만든 토큰이라 글자 크기 단계와 컴포넌트 크기가 한글 화면에 맞는다. 토큰만 옮기면 화면 코드는 이름만 바뀌고 동작은 그대로라 바꾸는 비용이 작다. Composables UI 는 움직임 부품(ADR 0021)까지 다시 만들어야 하고, Material 3 Expressive 는 ADR 0018 에서 뺀 이유가 그대로 남는다.

색은 사용자가 미리보기를 보고 애플 스타일을 골랐다. iOS 사용자에게 익숙하고 채팅 화면이 메시지 앱처럼 깔끔하게 읽힌다. 애플 파랑 `#007AFF` 는 흰 바탕 글자 대비가 4.02:1 이라 글자에는 한 단계 진한 `#0066CC` 를 쓴다. 다크 버튼도 `#0A84FF` 위 흰 글자가 3.65:1 이라 라이트와 같은 `#0071E3` 을 쓴다.

글꼴은 사용자가 미리보기에서 IBM Plex Sans KR 을 골랐다. 획이 단정해 영어 문장과 한글이 섞인 화면에서 차분하게 읽히고, I, l, 1 과 O, 0 이 잘 구분된다.

## 결과

ADR 0018 의 디자인 시스템 부분을 이 기록이 대체한다. 하단 탭과 뒤로가기를 네이티브로 그리는 결정은 0018 그대로다.

- SEED 는 Compose 구현이 없어 토큰이 바뀌면 손으로 다시 옮긴다. 옮긴 커밋은 `THIRD_PARTY_LICENSES.md` 에 적는다
- IBM Plex Sans KR 은 npm 패키지에 woff2 만 있어 글리프를 건드리지 않고 ttf 로 형식만 바꿔 넣었다. 글꼴 세 벌이 Pretendard 보다 약 2.7MB 크다
- 앱 아이콘, 시작 화면, iOS AccentColor, 위젯 색을 같은 파랑과 회색으로 바꿨다
- Android 에서도 iOS 색을 쓰므로 Android 화면이 iOS 앱처럼 보인다. 하단 탭과 뒤로가기는 여전히 플랫폼 것이다

## 근거

- [역할 색](../../ui/design/src/commonMain/kotlin/io/github/nosorae/aiopic/ui/design/BomColors.kt)
- [글자 스케일](../../ui/design/src/commonMain/kotlin/io/github/nosorae/aiopic/ui/design/BomTypography.kt)
- [대비 테스트](../../ui/design/src/commonTest/kotlin/io/github/nosorae/aiopic/ui/design/BomColorsTest.kt)
- [라이선스 고지](../../THIRD_PARTY_LICENSES.md)
