#!/usr/bin/env python3
"""화면 스크린샷에 누를 곳마다 화살표와 짧은 설명을 단다.

쓰는 법: python3 scripts/screenshots/annotate.py 설명.json
설명.json 은 이미지 목록이다.
[
  {"in": "talk.png", "out": "talk_annotated.png", "title": "대화 탭",
   "marks": [{"x": 0.5, "y": 0.3, "text": "캐릭터를 누르면 대화 시작", "side": "left"}]}
]
- x, y 는 스크린샷 안의 위치를 0 에서 1 사이 비율로 쓴다. side 는 설명을 둘 쪽(left, right)이다
- 경로는 설명.json 이 있는 폴더 기준이다
- 한글 글꼴은 FONT 환경변수로 줄 수 있다. 없으면 macOS, Linux 의 흔한 위치에서 찾는다
"""

import json
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

FONTS = [
    "/System/Library/Fonts/AppleSDGothicNeo.ttc",
    "/usr/share/fonts/truetype/nanum/NanumGothic.ttf",
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
]
HEIGHT = 1400  # 스크린샷을 이 높이로 맞춘다
MARGIN = 520  # 좌우 설명 칸 너비
ACCENT = (226, 72, 36)
INK = (30, 30, 30)


def font(size):
    path = os.environ.get("FONT") or next((p for p in FONTS if os.path.exists(p)), None)
    if not path:
        sys.exit("한글 글꼴을 찾지 못했다. FONT 환경변수로 글꼴 파일을 준다")
    return ImageFont.truetype(path, size)


def wrap(draw, text, f, width):
    lines, line = [], ""
    for ch in text:
        if draw.textlength(line + ch, font=f) > width and line:
            lines.append(line)
            line = ch.lstrip()
        else:
            line += ch
    return lines + [line]


def arrow(draw, start, end):
    draw.line([start, end], fill=ACCENT, width=5)
    angle = math.atan2(end[1] - start[1], end[0] - start[0])
    head = [(end[0] - 26 * math.cos(angle + s), end[1] - 26 * math.sin(angle + s)) for s in (0.45, -0.45)]
    draw.polygon([end, *head], fill=ACCENT)
    draw.ellipse([end[0] - 12, end[1] - 12, end[0] + 12, end[1] + 12], outline=ACCENT, width=5)


def annotate(base, spec):
    shot = Image.open(os.path.join(base, spec["in"])).convert("RGB")
    shot = shot.resize((round(shot.width * HEIGHT / shot.height), HEIGHT))
    top = 110
    canvas = Image.new("RGB", (shot.width + 2 * MARGIN, HEIGHT + top + 40), "white")
    canvas.paste(shot, (MARGIN, top))
    draw = ImageDraw.Draw(canvas)
    draw.rectangle([MARGIN - 2, top - 2, MARGIN + shot.width + 1, top + HEIGHT + 1], outline=(200, 200, 200), width=2)
    draw.text((40, 30), spec.get("title", ""), font=font(52), fill=INK)
    body = font(36)
    for side in ("left", "right"):
        marks = sorted((m for m in spec["marks"] if m.get("side", "left") == side), key=lambda m: m["y"])
        floor = top
        for m in marks:
            point = (MARGIN + m["x"] * shot.width, top + m["y"] * shot.height)
            lines = wrap(draw, m["text"], body, MARGIN - 90)
            h = len(lines) * 48
            y = max(floor, point[1] - h / 2)
            x = 40 if side == "left" else MARGIN + shot.width + 50
            for i, line in enumerate(lines):
                draw.text((x, y + i * 48), line, font=body, fill=INK)
            anchor = (MARGIN - 30 if side == "left" else MARGIN + shot.width + 30, y + h / 2)
            arrow(draw, anchor, point)
            floor = y + h + 40
    canvas.save(os.path.join(base, spec["out"]))


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    path = sys.argv[1]
    for spec in json.load(open(path, encoding="utf-8")):
        annotate(os.path.dirname(os.path.abspath(path)), spec)


if __name__ == "__main__":
    main()
