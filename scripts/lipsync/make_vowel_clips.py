#!/usr/bin/env python3
"""macOS `say` 영어 음성으로 모음 녹음을 만들어 libs/lipsync 테스트 자료로 둔다.

쓰는 법: python3 scripts/lipsync/make_vowel_clips.py
- 목소리마다 다섯 모음(aa ih ou ee oh)을 짧게 읽힌다. VRM 이름과 영어 소리는 아, 이, 우, 에, 오 순이다
- 가장 큰 200ms 를 잘라 24kHz 16bit 모노 WAV 로 libs/lipsync/src/androidHostTest/fixtures/vowels/ 에 쓴다
- 그다음 `UPDATE_VOWELS=1 ./gradlew :libs:lipsync:testAndroidHostTest` 가 이 녹음으로 calibrate() 를 돌려 EnglishVowels.kt 를 다시 쓴다. 다시 쓴 뒤 한 번 더 돌려야 새 값으로 컴파일돼 통과한다
- macOS 에서만 돈다(say, afconvert)
"""

import os
import struct
import subprocess
import sys
import tempfile
import wave

# 효과음 목소리(Albert, Bubbles 같은 것)는 사람 말소리와 멀어서 뺐다
VOICES = ["Samantha", "Kathy", "Daniel", "Fred", "Ralph", "Karen", "Rishi", "Junior", "Moira", "Tessa", "Aman"]
VOWELS = {"aa": "Ah.", "ih": "Ee.", "ou": "Ooh.", "ee": "Eh.", "oh": "Oh."}
RATE = 24_000
CLIP = RATE * 200 // 1000
OUT = os.path.join(os.path.dirname(__file__), "../../libs/lipsync/src/androidHostTest/fixtures/vowels")


def loudest(samples):
    """합이 가장 큰 CLIP 길이 구간."""
    energy = [s * s for s in samples]
    acc = sum(energy[:CLIP])
    best, at = acc, 0
    for i in range(CLIP, len(energy)):
        acc += energy[i] - energy[i - CLIP]
        if acc > best:
            best, at = acc, i - CLIP + 1
    return samples[at : at + CLIP]


def record(voice, text, tmp):
    aiff, wav = os.path.join(tmp, "a.aiff"), os.path.join(tmp, "a.wav")
    subprocess.run(["say", "-v", voice, "-o", aiff, text], check=True)
    subprocess.run(["afconvert", "-f", "WAVE", "-d", f"LEI16@{RATE}", "-c", "1", aiff, wav], check=True)
    with wave.open(wav) as w:
        raw = w.readframes(w.getnframes())
    return list(struct.unpack(f"<{len(raw) // 2}h", raw))


def main():
    if sys.platform != "darwin":
        sys.exit("macOS 의 say 가 필요하다")
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for voice in VOICES:
            for vowel, text in VOWELS.items():
                clip = loudest(record(voice, text, tmp))
                with wave.open(os.path.join(OUT, f"{voice.lower()}_{vowel}.wav"), "wb") as w:
                    w.setnchannels(1)
                    w.setsampwidth(2)
                    w.setframerate(RATE)
                    w.writeframes(struct.pack(f"<{len(clip)}h", *clip))


if __name__ == "__main__":
    main()
