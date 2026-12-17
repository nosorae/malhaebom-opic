# 0051. 원어민 대화는 duplex Live Interactions 를 사용자 키로 바로 연다

- 상태: 채택
- 날짜: 2026-12-17

## 배경

원어민 대화(F21)는 사람과 통화하듯 말이 겹치고 끊겨도 자연스러워야 한다. 지금 Live 연결(`BidiGenerateContent`, `gemini-3.8-live`)은 서버가 말 끝을 판정해 한 턴씩 주고받는다. 사용자가 말을 멈추면 원어민이 답하고, 끼어들면 서버가 `interrupted` 를 보내 앱이 재생을 자른다. `gemini-live-duplex-1` 은 듣는 동안에도 말할 수 있는 모델이고 `BidiGenerateContent` 로는 열리지 않는다. 앱에는 서버가 없고 사용자가 자기 키를 넣는다.

## 후보

1. 지금 연결(`gemini-3.8-live`)을 그대로 쓰고 지시만 원어민으로 바꾼다
2. duplex 모델을 Live Interactions(만들기 요청과 WebSocket)로 사용자 키로 바로 연다
3. 서버를 두고 서버가 duplex 에 붙어 앱과 소리를 주고받는다

## 결정

2를 고른다.

- `libs/live-gemini` 에 `DuplexSession` 을 더한다. 만들기 요청과 WebSocket 모두 키를 `x-goog-api-key` 헤더로 보낸다. 기존 Ktor WebSocket 과 엔진을 그대로 쓴다
- 받은 것은 기존 `LiveEvent` 로 바꿔 내 엔진 쪽 코드가 연결 방식을 모르게 한다
- 서버가 다시 이어 달라고 하거나 망이 끊기면 라이브러리가 같은 id 로 3번까지 다시 연결한다
- 모델은 duplex 하나다. `gemini-3.8-live` 고르기를 두지 않는다
- 말이 없어도 마이크 조각을 계속 보낸다. 일시정지 중에는 0 PCM 을 보낸다. 60초 동안 보내지 않으면 서버가 연결을 끝낸다
- 앱은 원어민 재생을 스스로 자르지 않는다. duplex 에는 `interrupted` 신호가 없고 원어민이 스스로 말을 멈춘다
- 음성 명령(도구 호출)은 쓰지 않는다. duplex 가 함수 도구를 받는지 확인하지 못했다. 멈추기와 끝내기는 화면, 이어폰, 알림 버튼으로 한다
- 지시문은 연결 중에 바꿀 수 없어서 대화 전에 다 만든다

## 이유

후보 1은 턴을 주고받는 구조라 사용자가 말을 고르는 동안 원어민이 기다리거나, 짧은 침묵에 원어민이 끼어든다. 원어민 대화의 핵심인 자연스러운 겹침을 얻지 못한다.

후보 3은 서버 비용과 계정, 키 보관을 새로 만들어야 하고, 사용자 키로 서버 없이 도는 앱의 전제가 무너진다.

Live Interactions 는 WebSocket 을 공식으로 받아서 Android 와 iOS 에서 이미 쓰는 Ktor WebSocket 엔진(OkHttp, Darwin)을 그대로 쓴다. 이벤트를 기존 `LiveEvent` 로 바꾸면 소리 재생, 자막, 사용량을 다루는 코드를 두 벌 만들지 않는다.

## 결과

- 사용자 키로 앱에서 바로 붙어도 되는지, 화면이 꺼진 동안 연결이 버티는지, 스피커 에코, 무료 키의 하루 요청 수와 thinking 토큰은 실기기로만 확인한다. 사람 확인 노드 `duplex-trial` 로 남긴다
- 음성 명령이 사라져 손을 쓰지 않는 조작은 이어폰 버튼 한 번 누르기(일시정지, 다시 시작) 하나다. duplex 가 도구를 받는 것이 확인되면 음성 명령을 다시 더한다
- 재생 대기열이 길면 원어민이 멈춘 뒤에도 소리가 남는다. 실기기에서 재서 250ms 안팎을 넘으면 줄인다
- 말하기 연습(F16)의 Live 연결 코드는 지우지 않고 남는다

## 근거

- [duplex 연결 설계](../specs/design.md)
- [요구사항 F21](../specs/product.md)
- [지금 Live 연결](../../libs/live-gemini/src/commonMain/kotlin/io/github/nosorae/aiopic/libs/livegemini/LiveSession.kt)
