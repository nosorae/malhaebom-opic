# lipsync

원어민 캐릭터의 입 모양을 재생할 PCM 으로 정하는 라이브러리다. 플랫폼 코드와 다른 모듈 의존이 없다.

```kotlin
val lip = LipSync(profile)            // profile: 고른 원어민 목소리로 뽑은 모음 기준값
audio.play(pcm24k); lip.push(pcm24k)  // 재생 대기열에 넣는 PCM 을 그대로 넣는다
lip.mouthAt(playedSample + 720)       // 그릴 때마다 재생 위치 + 30ms 로 묻는다. VRM aa, ih, ou, ee, oh 에 그대로 건다
lip.flush(playedSample)               // 끼어들어 재생을 버리면 같이 비운다
```

- 10ms 마다 1024 표본(24kHz 에서 약 43ms) 창으로 MFCC 12개와 소리 크기를 잰다
- 모음은 기준값과의 거리로 비율을 낸다. 원어민 목소리가 하나로 고정이라 기준값 몇 개로 맞는다
- 40ms 로 열고 110ms 로 닫는다. 70ms 넘게 조용하면 말이 끊긴 것으로 보고 40ms 로 다문다
- 다섯 값의 합은 1 을 넘지 않는다. 넘으면 블렌드셰이프가 겹쳐 입이 찢어져 보인다
