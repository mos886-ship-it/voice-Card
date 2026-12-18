#!/usr/bin/env python3
"""大D 角色貼圖素材產生器（Dylan 2026-12-19 貼圖整合）。

用 C1 資產（app/src/main/res/drawable-nodpi/v2_c1.png，不重畫）去背、裁切、縮放，再加上短句做成
512×512 透明貼圖，輸出到 app/src/main/assets/stickers/dylan_character/ 與 manifest.json。
物種規則（文件）：黑頭黑胸、金眼、紅嘴紅腳、藍灰腹、黑白相間長尾——C1 已符合，本腳本不改角色。

用法： python tools/make_character_stickers.py
需要 Pillow、numpy、scipy（開發機用 pythoncore）。
"""
from __future__ import annotations

import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "src", "main", "res", "drawable-nodpi", "v2_c1.png")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "stickers", "dylan_character")
FONT_CANDIDATES = [
    r"C:\Windows\Fonts\msjhbd.ttc",
    r"C:\Windows\Fonts\msjh.ttc",
    "/System/Library/Fonts/PingFang.ttc",
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
]
BG = np.array([250, 246, 235], dtype=np.int16)   # 米色底（v2_c1 四角）
CAPTIONS = ["早安", "謝謝", "好", "OK", "生日快樂", "辛苦了",
            "收到", "太棒了", "晚安", "加油", "對不起", "沒問題"]
SIZE = 512
INK = (31, 34, 51, 255)
PAPER = (255, 252, 243, 255)


def cutout(img: Image.Image) -> Image.Image:
    """去背：與邊界或中央空洞相連的米色像素 → 透明。"""
    from scipy import ndimage

    a = np.asarray(img.convert("RGB"), dtype=np.int16)
    cream = (np.abs(a - BG).max(axis=2) <= 26)
    labels, count = ndimage.label(cream)
    keep_bg = np.zeros(count + 1, dtype=bool)
    border = set(np.unique(np.concatenate([labels[0], labels[-1], labels[:, 0], labels[:, -1]])))
    h, w = cream.shape
    center = labels[h // 2, w // 2]
    for lab in border | {center}:
        if lab:
            keep_bg[lab] = True
    bg = keep_bg[labels]
    alpha = np.where(bg, 0, 255).astype(np.uint8)
    # 邊緣柔化 1px（只做小幅羽化，避免吃進白色尾段）
    soft = Image.fromarray(alpha).filter(ImageFilter.GaussianBlur(0.8))
    out = img.convert("RGBA")
    out.putalpha(soft)
    return out


def fit_character(cut: Image.Image, box: int = 400) -> Image.Image:
    bbox = cut.getbbox()
    trimmed = cut.crop(bbox)
    scale = min(box / trimmed.width, box / trimmed.height)
    new = (max(1, int(trimmed.width * scale)), max(1, int(trimmed.height * scale)))
    return trimmed.resize(new, Image.LANCZOS)


def font(size: int) -> ImageFont.FreeTypeFont:
    for path in FONT_CANDIDATES:
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    raise SystemExit("找不到中文字型（msjhbd.ttc / PingFang / Noto Sans CJK）")


def caption_layer(text: str) -> Image.Image:
    layer = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    size = 64 if len(text) <= 2 else (54 if len(text) <= 3 else 44)
    f = font(size)
    box = d.textbbox((0, 0), text, font=f, stroke_width=0)
    tw, th = box[2] - box[0], box[3] - box[1]
    x = (SIZE - tw) // 2 - box[0]
    y = SIZE - th - 34 - box[1]
    d.text((x, y), text, font=f, fill=INK, stroke_width=10, stroke_fill=PAPER)
    return layer


def main() -> int:
    if not os.path.exists(SRC):
        print(f"missing source: {SRC}")
        return 1
    src = Image.open(SRC)
    cut = cutout(src)
    char = fit_character(cut)
    os.makedirs(OUT, exist_ok=True)
    stickers = []
    for i, cap in enumerate(CAPTIONS, 1):
        canvas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
        x = (SIZE - char.width) // 2
        y = max(8, (SIZE - 118 - char.height) // 2)   # 下面留給字
        canvas.alpha_composite(char, (x, y))
        canvas.alpha_composite(caption_layer(cap))
        sid = f"s{i:02d}"
        canvas.save(os.path.join(OUT, sid + ".png"), optimize=True)
        stickers.append({"id": sid, "file": f"stickers/dylan_character/{sid}.png", "label": cap})
    manifest = {"format": "dylan.sticker-pack", "schemaVersion": 1,
                "pack": "dylan_character", "title": "大D 角色貼圖", "stickers": stickers}
    with open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print(f"wrote {len(stickers)} stickers to {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
