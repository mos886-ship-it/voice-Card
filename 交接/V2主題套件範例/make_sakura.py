"""從範本做櫻花主題套件：改 theme.json、把藍鵲圖示的藍換成櫻花粉、畫一張櫻花枝背景圖（純 Python 寫 PNG）。"""
import json, math, os, random, re, struct, sys, zipfile, zlib

src, out = sys.argv[1], sys.argv[2]
random.seed(7)

# ---- 背景圖：右上一枝櫻花、左下散落花瓣，透明底 ----
W, H = 540, 1200
px = bytearray(W * H * 4)

def blend(x, y, r, g, b, a):
    if 0 <= x < W and 0 <= y < H and a > 0:
        i = (y * W + x) * 4
        oa = px[i + 3] / 255
        na = a + oa * (1 - a)
        for k, c in enumerate((r, g, b)):
            px[i + k] = int((c * a + px[i + k] * oa * (1 - a)) / na) if na else 0
        px[i + 3] = int(na * 255)

def disc(cx, cy, rad, col, alpha):
    for y in range(int(cy - rad - 1), int(cy + rad + 2)):
        for x in range(int(cx - rad - 1), int(cx + rad + 2)):
            d = math.hypot(x - cx, y - cy)
            cov = max(0.0, min(1.0, rad - d + 0.5))
            blend(x, y, *col, alpha * cov)

def branch(points, width):
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        n = int(math.hypot(x1 - x0, y1 - y0))
        for s in range(n + 1):
            t = s / max(n, 1)
            disc(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, width * (1 - 0.35 * t), (92, 58, 52), 0.9)

def blossom(cx, cy, size, rot):
    for k in range(5):
        a = rot + k * 2 * math.pi / 5
        disc(cx + math.cos(a) * size * 0.55, cy + math.sin(a) * size * 0.55, size * 0.5, (244, 176, 196), 0.95)
    for k in range(5):
        a = rot + k * 2 * math.pi / 5
        disc(cx + math.cos(a) * size * 0.5, cy + math.sin(a) * size * 0.5, size * 0.28, (250, 208, 220), 0.9)
    disc(cx, cy, size * 0.22, (214, 84, 122), 1)
    disc(cx, cy, size * 0.1, (240, 196, 80), 1)

main = [(560, 40), (470, 110), (400, 150), (330, 230), (290, 330)]
branch(main, 9)
branch([(400, 150), (360, 90), (300, 60)], 5)
branch([(330, 230), (250, 240), (190, 280)], 4)
for (x, y) in [(470, 110), (420, 165), (360, 90), (300, 60), (340, 240), (250, 240), (190, 280), (295, 330), (505, 80), (380, 200)]:
    blossom(x + random.uniform(-8, 8), y + random.uniform(-8, 8), random.uniform(20, 30), random.uniform(0, 6.28))
for _ in range(26):                                   # 飄落花瓣，集中在下半部
    x, y = random.uniform(10, 530), random.uniform(620, 1190)
    rot = random.uniform(0, 6.28)
    for k in (-1, 1):
        disc(x + math.cos(rot) * 4 * k, y + math.sin(rot) * 4 * k, random.uniform(5, 8), (244, 176, 196), 0.85)
for (x, y) in [(70, 1080), (150, 1130), (470, 1120)]:
    blossom(x, y, 24, random.uniform(0, 6.28))

raw = b"".join(b"\x00" + bytes(px[y * W * 4:(y + 1) * W * 4]) for y in range(H))
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")

# ---- theme.json ----
spec = json.load(open(os.path.join(src, "theme.json"), encoding="utf-8"))
spec.update({
    "format": 1, "id": "sakura", "name": "櫻花", "base": "paper",
    "radiusScale": 1.3, "pillRadius": -1, "art": "none", "iconTone": "none",
    "background": "background.png",
})
spec["colors"].update({
    "ground": "#FFF3F5", "inset": "#FBE1E8", "navy": "#3A2328", "second": "#5A3A42", "muted": "#7E6068",
    "gold": "#D04A78", "cream": "#FFF8F0", "blue": "#B0436B", "red": "#C62F3B", "green": "#4E8A5E",
    "line": "#EBC3CF", "darkLine": "#D59AAE", "goldFrame": "#E07FA0", "blueFrame": "#D08AA6", "redFrame": "#CE5B64", "greenFrame": "#7FB08A",
    "card": "#FFFFFF", "sel": "#B0436B", "onSel": "#FFFFFF", "check": "#4E8A5E", "onCheck": "#FFFFFF",
    "action": "#D04A78", "onAction": "#FFFFFF",
    "shellInk": "#3A2328", "shellAccent": "#B0436B", "shellSoft": "#FBE1E8", "shellBg": "#FFF3F5", "shellNote": "#7E6068",
    "tagGold": "#FBE1E8", "tagGoldText": "#8E2E52", "tagBlue": "#F6E6EC",
})

# ---- 圖示：藍鵲的藍換成櫻花粉 ----
swap = {"#146C94": "#B0436B", "#1B87B5": "#D04A78", "#5E94AC": "#E58FAE", "#17779E": "#C2567F"}
pat = re.compile("|".join(re.escape(k) for k in swap), re.I)

with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("theme.json", json.dumps(spec, ensure_ascii=False, indent=2))
    z.writestr("background.png", png)
    for name in sorted(os.listdir(os.path.join(src, "icons"))):
        text = open(os.path.join(src, "icons", name), encoding="utf-8").read()
        z.writestr("icons/" + name, pat.sub(lambda m: swap[m.group(0).upper()], text))
print(out, os.path.getsize(out), "bytes")
