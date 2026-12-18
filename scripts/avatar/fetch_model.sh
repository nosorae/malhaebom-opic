#!/bin/sh
# 대화 탭 원어민 캐릭터 VRM 을 만들어 Android assets 와 iOS 앱 폴더에 둔다. 20MB 라 저장소에 넣지 않는다(.gitignore).
# 없으면 대화 탭 캐릭터 자리는 빈 상자로 보인다. iOS 앱 폴더는 Xcode 가 폴더째 읽으므로 두기만 하면 번들에 들어간다.
# 원본: VRoid 프로젝트(pixiv)의 VRoid Studio 샘플 「桜田史利矢」(VRM 0.x). 파일 안 라이선스가 누구나 이용, 상업 이용, 수정, 재배포를 허용하고
# 크레딧을 요구하지 않는다. OpenGameArt 의 CC0 묶음에서 받는다. vrm0_to_vrm1.py 가 VRM 1.0 으로 바꾸고 머리를 실버 라벤더로 칠한다.
# 돌릴 때마다 다시 만든다. 변환 스크립트를 고치면 이 스크립트만 다시 돌리면 된다. Pillow 가 필요하다.
set -eu
cd "$(dirname "$0")/../.."
OUT=apps/opic/androidApp/src/main/assets/avatar.vrm
IOS=apps/opic/iosApp/iosApp/avatar.vrm
CACHE=build/avatar
SRC="$CACHE/Sakurada Fumiriya.vrm"
if [ ! -f "$SRC" ]; then
  mkdir -p "$CACHE"
  curl -fL -o "$CACHE/sakurada_fumiriya.zip" "https://opengameart.org/sites/default/files/sakurada_fumiriya.zip"
  unzip -qo "$CACHE/sakurada_fumiriya.zip" -d "$CACHE"
fi
mkdir -p "$(dirname "$OUT")"
python3 scripts/avatar/vrm0_to_vrm1.py "$SRC" "$OUT"
cp "$OUT" "$IOS"
