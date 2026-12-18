#!/bin/sh
# 샘플 VRM 을 내려받고 macOS say 로 원어민 음성을 만든다. 결과는 커밋하지 않는다(.gitignore).
# VRM1_Constraint_Twist_Sample: (c) 2022 pixiv Inc., VRM Public License 1.0
set -eu
cd "$(dirname "$0")"
A=src/main/assets
mkdir -p "$A"
[ -f "$A/avatar.vrm" ] || curl -fL -o "$A/avatar.vrm" \
  "https://raw.githubusercontent.com/vrm-c/vrm-specification/master/samples/VRM1_Constraint_Twist_Sample/vrm/VRM1_Constraint_Twist_Sample.vrm"
i=0
while IFS= read -r line; do
  [ -n "$line" ] || continue
  i=$((i + 1))
  say -v Daniel -o "/tmp/avatar-$i.aiff" "$line"
  # 24kHz 16bit 모노, 헤더 없는 PCM. 앱이 AudioTrack 과 LipSync 에 그대로 넣는다.
  afconvert -f WAVE -d LEI16@24000 -c 1 "/tmp/avatar-$i.aiff" "/tmp/avatar-$i.wav"
  python3 -c 'import sys;d=open(sys.argv[1],"rb").read();i=d.index(b"data")+8;open(sys.argv[2],"wb").write(d[i:])' \
    "/tmp/avatar-$i.wav" "$A/line$i.pcm"
  printf '%s\n' "$line" > "$A/line$i.txt"
done < lines.txt
