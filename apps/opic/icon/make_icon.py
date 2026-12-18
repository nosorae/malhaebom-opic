"""app-icon.svg 에서 플랫폼별 PNG 아이콘을 만든다. 벡터 드로어블(ic_launcher_*.xml)은 손으로 옮겨 두고
scripts/test_store_assets.py 가 원본과 같은 호인지 본다.

그림: OPIc 의 O. 오른쪽 위가 열려 있고 그 틈으로 소리 물결이 퍼진다. 색은 ui/design 의 인디고 강조색 토큰이다.

실행(저장소 루트에서): python3 apps/opic/icon/make_icon.py
필요: rsvg-convert(librsvg), Pillow
"""

import subprocess
import tempfile
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent.parent
APP_ICON_SET = ROOT / "apps/opic/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset"
PLAY_ICON = ROOT / "fastlane/metadata/android/ko-KR/images/icon.png"

NEUTRAL, DARK_PRIMARY = "#171719", "#A5A0FF"
BACKGROUND = '<rect width="1024" height="1024" fill="url(#g)"/>'


def render(svg_text, size=1024):
    with tempfile.TemporaryDirectory() as tmp:
        src, out = Path(tmp, "icon.svg"), Path(tmp, "icon.png")
        src.write_text(svg_text)
        subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), str(src), "-o", str(out)], check=True)
        return Image.open(out).convert("RGBA")


def main():
    source = (HERE / "app-icon.svg").read_text()
    assert BACKGROUND in source, "원본 SVG 의 배경 사각형이 바뀌었다. 다크와 틴트 변형을 다시 맞춘다"
    light = render(source)
    # 다크: 어두운 바탕에 다크 테마 강조색 글자. 틴트: 시스템이 색을 입히는 흑백 그림이라 검은 바탕에 흰 글자
    dark = render(source.replace(BACKGROUND, f'<rect width="1024" height="1024" fill="{NEUTRAL}"/>').replace('stroke="#fff"', f'stroke="{DARK_PRIMARY}"'))
    tinted = render(source.replace(BACKGROUND, '<rect width="1024" height="1024" fill="#000"/>')).convert("L")

    light.convert("RGB").save(APP_ICON_SET / "app-icon-1024.png")
    dark.convert("RGB").save(APP_ICON_SET / "app-icon-1024-dark.png")
    tinted.save(APP_ICON_SET / "app-icon-1024-tinted.png")

    PLAY_ICON.parent.mkdir(parents=True, exist_ok=True)
    light.resize((512, 512), Image.LANCZOS).convert("RGB").save(PLAY_ICON)


if __name__ == "__main__":
    main()
