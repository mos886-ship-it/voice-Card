#!/usr/bin/env python3
"""大D 角色貼圖：從範例圖產生 App 內建貼圖包（Dylan 2026-12-19 提供 sticker-examples-hermes.zip）。

來源：tools/sticker_examples_src/sticker-*.webp（15 張，Dylan 給的範例）
- 多格展示圖（daily／emotions／music，5 格一排）：切成 5 張單張貼圖，切掉底色→透明 PNG。
- 單張主題場景圖（12 張）：中心裁成正方形、512×512；白底圓形構圖（mazu／vietnam）切掉白角→透明。
輸出：app/src/main/assets/stickers/dylan_character/<pack>/<n>.png ＋ manifest.json（packs 陣列）。
物種規則（文件）：黑頭黑胸、金眼、紅嘴紅腳、藍灰腹、黑白相間長尾；不重畫（直接用範例圖）。

用法： python tools/build_character_stickers.py
需要 Pillow、numpy、scipy。
"""
from __future__ import annotations

import json
import os
import sys

import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "tools", "sticker_examples_src")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "stickers", "dylan_character")
SIZE = 512

# 多格展示圖：檔名、每格文字、去背底色（None＝自動取角落色）
SHEETS = {
    "daily": ("大D 日常", ["站立揮手", "夜市吃珍奶", "登山拿登山杖", "跳舞尾巴展開", "坐著看書"], None),
    "emotions": ("大D 情緒", ["愛心眼喜歡你", "哭哭求抱抱", "生氣鼓嘴", "加油握拳", "晚安蓋被子"], None),
    "music": ("大D 音樂", ["閃亮歡呼", "拿麥唱歌", "戴耳聽歌", "頭上問號", "閉眼睡覺"], None),
}
# 少數展示圖兩張黏在一起（daily 第4格展開的尾巴碰到第5格圓底）：指定切點 x（原圖座標）。
# 1318–1321 之間切：第4格尾巴完整保留、第5格只少一小段深藍圓底左弧。
CUTS = {"daily": [1331]}
# 單張主題場景圖：檔名、pack、標題、貼圖文字、模式（scene＝整張方形；circle＝白底圓形去背）
SINGLES = [
    ("spring", "spring", "大D 春櫻", "春櫻", "scene"),
    ("summer", "summer", "大D 夏天", "夏天海邊", "scene"),
    ("autumn", "autumn", "大D 秋天", "秋天", "scene"),
    ("winter", "winter", "大D 冬天", "冬天", "scene"),
    ("japan", "japan", "大D 日本", "日本", "scene"),
    ("korea", "korea", "大D 韓國", "韓國", "scene"),
    ("usa", "usa", "大D 美國", "美國", "scene"),
    ("vietnam", "vietnam", "大D 越南", "越南", "circle"),
    ("lake", "lake", "大D 湖光", "湖光", "scene"),
    ("mazu", "mazu", "大D 媽祖", "媽祖保庇", "circle"),
    ("wealth", "wealth", "大D 財運", "財運", "scene"),
    ("nightmarket", "nightmarket", "大D 夜市", "逛夜市", "scene"),
]


def cutout_color(img: Image.Image, tol: int = 12) -> Image.Image:
    """把與外圍相連的底色（角落顏色，容差 tol）變透明。"""
    a = np.asarray(img.convert("RGB"), dtype=np.int16)
    bg = np.concatenate([a[0:3].reshape(-1, 3), a[-3:].reshape(-1, 3),
                         a[:, 0:3].reshape(-1, 3), a[:, -3:].reshape(-1, 3)])
    key = np.median(bg, axis=0)
    near = np.abs(a - key).max(axis=2) <= tol
    labels, count = ndimage.label(near)
    edge = set(np.unique(np.concatenate([labels[0], labels[-1], labels[:, 0], labels[:, -1]])))
    keep = np.zeros(count + 1, dtype=bool)
    for lab in edge:
        if lab:
            keep[lab] = True
    alpha = np.where(keep[labels], 0, 255).astype(np.uint8)
    soft = Image.fromarray(alpha).filter(ImageFilter.GaussianBlur(0.7))
    out = img.convert("RGBA")
    out.putalpha(soft)
    return out




def split_sheet(im: Image.Image, n: int = 5, cuts: list[int] | None = None) -> list[Image.Image]:
    """把一排 n 張的展示圖拆成 n 張透明貼圖。

    用連通元件分離；若兩張相鄰貼圖黏在一起（尾巴碰尾巴），在黏著的窄頸（投影最小的 x）切開，
    避免等分硬切切到角色。小元件（文字、裝飾）分給最近的那張。
    """
    a = np.asarray(im.convert("RGB"), dtype=np.int16)
    H, W = a.shape[:2]
    edge = np.concatenate([a[0:3].reshape(-1, 3), a[-3:].reshape(-1, 3),
                           a[:, 0:3].reshape(-1, 3), a[:, -3:].reshape(-1, 3)])
    key = np.median(edge, axis=0)
    mask = np.abs(a - key).max(axis=2) > 20
    labels, count = ndimage.label(mask, structure=np.ones((3, 3), dtype=int))
    areas = ndimage.sum(np.ones_like(labels), labels, index=range(1, count + 1))
    objs = ndimage.find_objects(labels)
    big = [i + 1 for i in range(count)
           if areas[i] > (H * W) * 0.02 and (objs[i][0].stop - objs[i][0].start) > H * 0.25]
    # 每塊主要貼圖一個 piece（布林遮罩）
    pieces = []
    for lab in big:
        sl = objs[lab - 1]
        m = np.zeros((H, W), dtype=bool)
        m[sl] = labels[sl] == lab
        pieces.append(m)
    # 指定切點優先
    if cuts:
        for cut in cuts:
            for i, mm in enumerate(pieces):
                xs = np.where(mm)[1]
                if xs.min() < cut - 5 and xs.max() > cut + 5:
                    left = mm.copy(); left[:, cut:] = False
                    right = mm.copy(); right[:, :cut] = False
                    # 交界帶（切點左 30px）裡，顏色屬於右邊那格圓底色的像素改給右邊（保住右格圓底弧線）
                    band = np.zeros_like(mm); band[:, max(0, cut - 30):cut] = mm[:, max(0, cut - 30):cut]
                    if band.any():
                        near = right[:, cut:cut + 8]
                        cols_r = a[:, cut:cut + 8][near]
                        if len(cols_r):
                            keyc = np.median(cols_r, axis=0)
                            by, bx = np.where(band)
                            d = np.abs(a[by, bx] - keyc).max(axis=1)
                            sel = d <= 20
                            left[by[sel], bx[sel]] = False
                            right[by[sel], bx[sel]] = True
                    pieces[i:i + 1] = [left, right]
                    break
    # 太少 → 切開最寬且黏著的
    while len(pieces) < n and not cuts:
        idx = max(range(len(pieces)), key=lambda k: int(np.ptp(np.where(pieces[k])[1])))
        m = pieces.pop(idx)
        ys, xs = np.where(m)
        x0, x1 = xs.min(), xs.max()
        if x1 - x0 < W / n * 0.8:
            pieces.append(m)
            break
        cand = np.arange(x0 + int((x1 - x0) * 0.3), x0 + int((x1 - x0) * 0.7))
        cuts = m[:, cand].sum(axis=0)
        cut = int(cand[int(np.argmin(cuts))])
        left = m.copy(); left[:, cut:] = False
        right = m.copy(); right[:, :cut] = False
        pieces.extend([left, right])
    # 切點旁被帶進來的另一格小碎片（例如第5格圓底左弧）：只留貼圖本體
    if cuts:
        for cut in cuts:
            for mm in pieces:
                xs = np.where(mm)[1]
                if xs.size == 0 or not (xs.min() - 3 <= cut <= xs.max() + 3):
                    continue
                lab2, n2 = ndimage.label(mm, structure=np.ones((3, 3), dtype=int))
                if n2 <= 1:
                    continue
                ar = ndimage.sum(np.ones_like(lab2), lab2, index=range(1, n2 + 1))
                mx = max(ar)
                for k in range(1, n2 + 1):
                    if ar[k - 1] < mx * 0.15:
                        ys2, xs2 = np.where(lab2 == k)
                        if np.abs(xs2 - cut).min() <= 4:      # 貼著切線的才算殘片
                            mm[lab2 == k] = False
    # 依 x 中心排序
    centers = [float(np.where(m)[1].mean()) for m in pieces]
    order = np.argsort(centers)
    pieces = [pieces[i] for i in order]
    centers = [centers[i] for i in order]
    # 小元件分配
    colw = W / n
    for lab in range(1, count + 1):
        if lab in big:
            continue
        sl = objs[lab - 1]
        if sl is None:
            continue
        mx = (sl[1].start + sl[1].stop) / 2.0
        gi = min(range(len(centers)), key=lambda k: abs(mx - centers[k]))
        ys, xs = np.where(pieces[gi])
        top, bot = ys.min(), ys.max()
        if abs(mx - centers[gi]) <= colw * 0.85 and sl[0].start >= top - H * 0.35 and sl[0].stop <= bot + H * 0.30:
            sub = labels[sl] == lab
            pieces[gi][sl] |= sub
    out = []
    for m in pieces:
        ys, xs = np.where(m)
        y0, y1 = max(0, ys.min() - 6), min(H, ys.max() + 7)
        x0, x1 = max(0, xs.min() - 6), min(W, xs.max() + 7)
        sub = m[y0:y1, x0:x1]
        rgba = np.dstack([a[y0:y1, x0:x1].astype(np.uint8), (sub * 255).astype(np.uint8)])
        out.append(Image.fromarray(rgba, "RGBA"))
    return out


def on_canvas(img: Image.Image, box: int = 472) -> Image.Image:
    """透明圖放進 512×512 透明畫布，等比縮到 box 內、置中。"""
    bbox = img.getbbox()
    if bbox:
        img = img.crop(bbox)
    scale = min(box / img.width, box / img.height)
    new = (max(1, int(img.width * scale)), max(1, int(img.height * scale)))
    img = img.resize(new, Image.LANCZOS)
    canvas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((SIZE - img.width) // 2, (SIZE - img.height) // 2))
    return canvas


def square(img: Image.Image, box: int = SIZE) -> Image.Image:
    w, h = img.size
    s = min(w, h)
    left = (w - s) // 2
    top = (h - s) // 2
    return img.crop((left, top, left + s, top + s)).resize((box, box), Image.LANCZOS)


def main() -> int:
    os.makedirs(OUT, exist_ok=True)
    allst: dict[str, dict] = {}   # pack -> {id,file,label}
    for name, (title, labels, _bg) in SHEETS.items():
        src_path = os.path.join(SRC, f"sticker-{name}.webp")
        im = Image.open(src_path).convert("RGB")
        stickers = []
        cells = split_sheet(im, len(labels), CUTS.get(name))
        for i, label in enumerate(labels):
            canvas = on_canvas(cells[i])
            d = os.path.join(OUT, name)
            os.makedirs(d, exist_ok=True)
            fn = f"{name}_{i + 1}.png"
            canvas.save(os.path.join(d, fn), optimize=True)
            stickers.append({"id": f"{name}_{i + 1}", "file": f"stickers/dylan_character/{name}/{fn}", "label": label})
        for st in stickers:
            allst[st["id"]] = st
        print(f"{name}: {len(stickers)} stickers")
    for fname, pack, title, label, mode in SINGLES:
        im = Image.open(os.path.join(SRC, f"sticker-{fname}.webp")).convert("RGB")
        if mode == "circle":
            canvas = on_canvas(cutout_color(square(im), tol=14))
        else:
            canvas = square(im).convert("RGBA")
        d = os.path.join(OUT, pack)
        os.makedirs(d, exist_ok=True)
        fn = f"{pack}_1.png"
        canvas.save(os.path.join(d, fn), optimize=True)
        sid = f"{pack}_1"
        allst[sid] = {"id": sid, "file": f"stickers/dylan_character/{pack}/{fn}", "label": label}
        print(f"{pack}: 1 sticker ({title})")
    # Dylan 2026-12-19：「貼圖數量統一規定 8 的倍數（一排 4 個）」→ 每包 8 張。
    # 27 張範例圖重組成 3 包 × 8＝24 張；其餘 3 張（頭上問號、閉眼睡覺、湖光）暫不入包（圖檔留著，第 4 包湊滿 8 張再放）。
    PACK_GROUPS = [
        ("daily", "大D 日常・台灣", ["daily_1", "daily_2", "daily_3", "daily_4", "daily_5",
                                   "nightmarket_1", "wealth_1", "mazu_1"]),
        ("mood", "大D 心情・音樂", ["emotions_1", "emotions_2", "emotions_3", "emotions_4", "emotions_5",
                                  "music_1", "music_2", "music_3"]),
        ("travel", "大D 四季旅行", ["spring_1", "summer_1", "autumn_1", "winter_1",
                                  "japan_1", "korea_1", "usa_1", "vietnam_1"]),
    ]
    packs = []
    for pid, ptitle, ids in PACK_GROUPS:
        assert len(ids) % 8 == 0 and len(ids) == 8, (pid, len(ids))
        packs.append({"pack": pid, "title": ptitle, "stickers": [allst[i] for i in ids]})
    manifest = {"format": "dylan.sticker-pack", "schemaVersion": 1,
                "title": "大D 角色貼圖", "packs": packs}
    with open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print(f"packs={len(packs)} stickers={sum(len(p['stickers']) for p in packs)} -> {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
