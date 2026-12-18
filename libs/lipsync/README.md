# lipsync

원어민 캐릭터의 입 모양을 재생할 PCM 으로 정하는 라이브러리다. 플랫폼 코드와 다른 모듈 의존이 없다.

```kotlin
val lip = LipSync(EnglishVowels)      // say 영어 목소리 7개로 맞춘 모음 기준값
audio.play(pcm24k); lip.push(pcm24k)  // 재생 대기열에 넣는 PCM 을 그대로 넣는다
lip.mouthAt(playedSample + 720)       // 그릴 때마다 재생 위치 + 30ms 로 묻는다. VRM aa, ih, ou, ee, oh 에 그대로 건다
lip.flush(playedSample)               // 끼어들어 재생을 버리면 같이 비운다
```

- 10ms 마다 1024 표본(24kHz 에서 약 43ms) 창으로 MFCC 12개와 소리 크기를 잰다
- 모음은 기준값과의 거리로 비율을 낸다. 기준값은 목소리마다 자기 MFCC 평균을 뺀 값이고, LipSync 도 지금 목소리의 평균을 1초 시상수로 따라가 빼고 잰다. 그래서 처음 듣는 목소리(Gemini 원어민)도 맞힌다
- 기준값 다시 만들기: `python3 scripts/lipsync/make_vowel_clips.py` 뒤에 `UPDATE_VOWELS=1 ./gradlew :libs:lipsync:testAndroidHostTest`. `say` 녹음은 `src/androidHostTest/fixtures/vowels/` 에 둔다
- 정확도(모음 다섯 개를 이어 말할 때 두 번째 차례): 기준값 목소리 97%, 기준값에 쓰지 않은 목소리 90%. 합성 기준값은 같은 녹음에서 56%, 40% 였다
- 40ms 로 열고 110ms 로 닫는다. 70ms 넘게 조용하면 말이 끊긴 것으로 보고 40ms 로 다문다
- 다섯 값의 합은 1 을 넘지 않는다. 넘으면 블렌드셰이프가 겹쳐 입이 찢어져 보인다

## 표정과 몸짓

```kotlin
val director = AvatarDirector()
director.setState(AvatarState.Speaking)   // 쉬기, 듣기, 생각, 말하기
director.onSpokenText(outputTranscript)   // 웃음, 놀람, 미안함 같은 말버릇과 물음표를 보고 표정을 띄운다
director.onUserLevel(audio.micLevel.value) // 들을 때 사용자가 멈추면 맞장구로 끄덕인다
val pose = director.update(frameTime, lip.mouthAt(played + 720))
pose.expressions                           // VRM 표정 이름 그대로: aa..oh, blink, happy, relaxed, surprised, sad, angry
pose.headYaw; pose.headPitch; pose.headRoll; pose.lookX; pose.lookY; pose.breath
```

- 2-6초마다 깜빡이고 다섯 번에 한 번은 두 번 연달아 깜빡인다. 말을 마치면 곧 깜빡인다
- 감정 표정은 0.3초에 오르고 1.5초 머문 뒤 3초에 걸쳐 내려간다. 말하는 중에는 입을 덮지 않게 0.6 까지만 건다
- 쉬거나 들을 때는 옅은 미소(0.15)를 둔다. 무표정은 화난 것처럼 보인다
- 말을 쉬었다 다시 시작하는 강세에 끄덕이고, 생각 중에는 위쪽 옆으로 시선을 비킨다
