#!/bin/sh
# 대화 탭 캐릭터의 샘플 VRM 을 Android assets 와 iOS 앱 폴더에 내려받는다. 10MB 라 저장소에 넣지 않는다(.gitignore).
# 없으면 대화 탭 캐릭터 자리는 빈 상자로 보인다. iOS 앱 폴더는 Xcode 가 폴더째 읽으므로 두기만 하면 번들에 들어간다.
# VRM1_Constraint_Twist_Sample: (c) 2022 pixiv Inc., VRM Public License 1.0. 상업 이용, 수정, 재배포가 된다.
set -eu
cd "$(dirname "$0")/../.."
OUT=apps/opic/androidApp/src/main/assets/avatar.vrm
IOS=apps/opic/iosApp/iosApp/avatar.vrm
if [ ! -f "$OUT" ]; then
  mkdir -p "$(dirname "$OUT")"
  curl -fL -o "$OUT" \
    "https://raw.githubusercontent.com/vrm-c/vrm-specification/master/samples/VRM1_Constraint_Twist_Sample/vrm/VRM1_Constraint_Twist_Sample.vrm"
fi
[ -f "$IOS" ] || cp "$OUT" "$IOS"
