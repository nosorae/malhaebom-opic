#!/bin/bash
# Play 스토어 스크린샷을 에뮬레이터의 지금 화면에서 찍는다(F27.7, docs/release.md).
# 상태 표시줄을 데모 모드로 고정하고, 이름마다 화면을 하나 찍는다. 화면 이동은 사람이 하거나 tap 으로 넘긴다.
#
#   scripts/screenshots/store_android.sh start          # 데모 모드 켜기
#   scripts/screenshots/store_android.sh shot 1_talk    # 지금 화면을 phoneScreenshots/1_talk.png 로
#   scripts/screenshots/store_android.sh stop           # 데모 모드 끄기
set -euo pipefail
ADB="${ADB:-adb}"
OUT="$(cd "$(dirname "$0")/../.." && pwd)/fastlane/metadata/android/ko-KR/images/phoneScreenshots"
demo() { "$ADB" shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }

case "${1:-}" in
start)
    "$ADB" shell settings put global sysui_demo_allowed 1
    demo enter
    demo clock -e hhmm 0941
    demo battery -e level 100 -e plugged false
    demo network -e wifi show -e level 4
    demo notifications -e visible false
    ;;
shot)
    name="${2:?이름이 필요하다. 예: shot 1_talk}"
    mkdir -p "$OUT"
    "$ADB" exec-out screencap -p > "$OUT/$name.png"
    echo "$OUT/$name.png"
    ;;
stop) demo exit ;;
*) echo "start, shot <이름>, stop 중 하나" >&2; exit 1 ;;
esac
