#!/bin/sh
# 캐릭터 재질(ui/avatar/materials/*.mat)을 Filament 재질 파일(.filamat)로 컴파일해 Android assets 에 넣는다.
# .filamat 은 Filament 버전에 묶인다. libs.versions.toml 의 filament 를 올리면 이 스크립트를 다시 돌린다.
# matc 는 Filament 릴리스(mac)에서 받아 임시 폴더에 둔다. 저장소에는 넣지 않는다.
set -eu
cd "$(dirname "$0")/../.."
VERSION=$(sed -n 's/^filament = "\(.*\)"/\1/p' gradle/libs.versions.toml)
TOOLS="${TMPDIR:-/tmp}/filament-$VERSION"
if [ ! -x "$TOOLS/filament/bin/matc" ]; then
  mkdir -p "$TOOLS"
  curl -fsSL "https://github.com/google/filament/releases/download/v$VERSION/filament-v$VERSION-mac.tgz" | tar xz -C "$TOOLS" filament/bin/matc
fi
OUT=ui/avatar/src/androidMain/assets/materials
mkdir -p "$OUT"
MATC="$TOOLS/filament/bin/matc --platform mobile --api opengl"
for blending in opaque masked transparent; do
  $MATC -TBLENDING=$blending -o "$OUT/toon_$blending.filamat" ui/avatar/materials/toon.mat
done
$MATC -o "$OUT/outline.filamat" ui/avatar/materials/outline.mat
