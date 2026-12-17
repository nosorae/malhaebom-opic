# avatar-filament (#313)

원어민 캐릭터를 Android 에서 Filament 로 그리고, 원어민 말소리에 맞춰 입, 표정, 눈, 머리를 움직여 본다. 판정과 수치는 `result.json` 에 있다.

에뮬레이터(Pixel 7, API 36)에서 말하는 동안 프레임 간격 평균 16.7ms, 95퍼센타일 16.7ms 로 60fps 를 지켰다. 한 프레임에 메인 스레드가 쓰는 시간은 평균 0.8~1.1ms 다.

## 무엇을 만들었나

| 파일 | 내용 |
|---|---|
| `MainActivity.kt` | Filament 엔진, TextureView 투명 배경, Choreographer 매 프레임. 표정을 모프에, 머리와 눈을 뼈에 건다 |
| `Vrm.kt` | glb JSON 청크에서 `VRMC_vrm` 의 표정, humanoid 뼈, lookAt, aim 제약을 읽는다 |
| `Performance.kt` | 원어민 대화 흉내. 말하기, 듣기, 생각하기를 섞고 AudioTrack 으로 재생한다. 문장마다 LipSync 를 미리 분석한다 |
| `lines.txt` | 원어민이 말하는 문장. 감정 낱말과 물음표를 섞었다 |
| `fetch_assets.sh` | 샘플 VRM 을 내려받고 macOS `say` 로 문장을 24kHz 16bit 모노 PCM 으로 만든다 |
| `screenshots/` | 20초 화면 녹화(소리 없음)와 대표 장면 |

립싱크와 몸짓은 `libs/lipsync` 의 `LipSync`, `AvatarDirector` 를 소스째 끌어다 쓴다. 모음 기준값은 테스트처럼 합성 모음으로 맞췄다.

## 왜 빌드에 넣지 않았나

`settings.gradle.kts` 를 따로 둔 독립 빌드다. 저장소 빌드에 넣으면 실험 코드도 `./gradlew check` 의 층 검사, ktlint, Lint 대상이 된다. 제품 코드는 다음 노드에서 플랫폼 렌더러 모듈로 다시 짠다.

## 다시 돌리는 법

```
spikes/avatar-filament/fetch_assets.sh
./gradlew -p spikes/avatar-filament installDebug
adb shell am start -n io.github.nosorae.aiopic.spike.avatarfilament/io.github.nosorae.aiopic.spikes.avatarfilament.MainActivity
adb logcat -s AvatarFilament
```

`fetch_assets.sh` 는 macOS 에서만 돈다(`say`, `afconvert`). 결과는 `src/main/assets/` 에 생기고 커밋하지 않는다. 프레임 시간은 말을 시작한 뒤 1200 프레임마다 `AVATAR_STATS` 로그로 나온다.

샘플 모델은 vrm-c/vrm-specification 의 `VRM1_Constraint_Twist_Sample` 이다. (c) 2022 pixiv Inc., VRM Public License 1.0. 상업 이용, 수정, 재배포가 되고 표기 의무는 없다.

## 확인한 것

- gltfio 는 VRM 1.0 을 그대로 읽는다. `VRMC_*` 확장은 `extensionsRequired` 에 없어서 무시되고, 재질은 `KHR_materials_unlit` 폴백으로 그려진다
- VRM 1.0 뼈는 축이 정규화돼 있지 않다(이 샘플의 head 는 처음부터 100도 넘게 돌아가 있다). 그래서 머리 회전을 부모의 처음 월드 회전 기준으로 바꿔 bind pose 위에 곱한다(`MainActivity.kt` 의 `Bone`)
- 뼈를 움직인 뒤 `Animator.updateBoneMatrices()` 를 불러야 스키닝에 반영된다
- VRoid 계열 모델의 감정 표정(`Fcl_ALL_Joy` 등)은 입 모양까지 바꾼다. 말하는 중에 그대로 걸면 웃는 입이 립싱크를 덮는다. 입이 열린 만큼 같은 감정의 `Fcl_EYE_`, `Fcl_BRW_` 모프로 옮겨 걸었다. VRM 의 `overrideMouth` 를 따르면 오히려 립싱크가 꺼진다
- gltfio 재질은 처음 그릴 때 셰이더 변형을 만든다. 에뮬레이터에서 1.6~1.8초 한 번 멈췄고, 말하는 도중에 걸리면 첫 문장의 입이 얼었다. `Material.compile(..., ALL, ...)` 로 미리 만들고 끝난 뒤 말을 시작한다. 실제 앱도 첫 화면에서 미리 만들어 둬야 한다
- 이 샘플은 팔 비틀기와 소매를 `VRMC_node_constraint` 로 움직인다. T 자세에서 팔만 내리면 소매가 그대로 떠 있다. 아래팔을 바라보는 aim 제약 노드에 팔과 같은 회전을 줘서 맞췄다. 제약 전체 구현은 다음 노드다
- 처음 LipSync 값은 VRoid 입 모프에 작아서 렌더러에 배율 1.8 을 뒀었다. #330 에서 LipSync 가 음절마다 입을 다물고 중간 크기 소리에도 충분히 열게 바뀌어 배율을 뺐다
- 처음에는 TextureView 에 그렸는데, 에뮬레이터 녹화(`screenrecord`, `adb emu screenrecord` 둘 다)에서 듣는 동안 화면이 멈춘 채 찍혔다. SurfaceView 를 `setZOrderOnTop` 으로 투명하게 얹으니 그대로 찍힌다. 뒤 배경의 그라데이션 블러는 렌더러 안에서 그리기로 해서 SurfaceView 여도 된다
- TransformManager 인스턴스 번호는 오래 들고 있으면 안 된다. 로드 직후 받은 head 번호가 첫 프레임 뒤 다른 노드를 가리켜서, 끄덕임 값과 행렬은 바뀌는데 화면의 머리는 그대로였다. 뼈는 엔티티를 들고 쓸 때마다 `getInstance` 로 번호를 묻는다(`Bone`)

## 눈으로 본 인상

- 입: 음절마다 열고 닫힌다. "아" 처럼 큰 모음에서 크게, 나머지는 작게 연다. 입이 과하게 벌어지지는 않는다
- 깜빡임: 2~6초마다, 가끔 두 번 연달아. 자연스럽다
- 끄덕임: 들을 때 맞장구로 고개를 숙였다 드는 게 화면에서 바로 보인다. 말의 첫 강세에도 작게 끄덕인다
- 표정: 웃음, 아쉬움, 놀람이 문장 낱말에 맞춰 눈과 눈썹에 뜬다. 생각할 때는 시선을 옆 위로 돌린다
- 녹화(`screenshots/avatar-20s.mp4`)는 에뮬레이터 녹화(`adb emu screenrecord`)라 원어민 소리가 함께 담겼다. 에뮬레이터 소리가 작게 잡혀 28dB 키웠다

## 다음 노드가 할 일

- MToon 툰 셰이딩과 외곽선
- VRMC_springBone(머리카락), VRMC_node_constraint
- 실제 원어민 목소리 기준값을 6번 캐릭터 모델로 다시 맞추기
- 실기기 프레임 시간

## 스크린샷

| 말하기(인사) | 듣기 | 생각(시선 돌림) | 웃으며 말하기 | 아쉬워하며 말하기 |
|---|---|---|---|---|
| ![](screenshots/01-말하기-인사.png) | ![](screenshots/02-듣기.png) | ![](screenshots/03-생각-시선-돌림.png) | ![](screenshots/04-웃으며-말하기.png) | ![](screenshots/05-아쉬워하며-말하기.png) |
