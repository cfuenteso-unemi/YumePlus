"""Yumeiro 2.7.0 (r56) feature mockups. Every app screen is a real emulator capture (CI device-check,
R56ReleaseShotsDeviceTest, R54MarketingShotsDeviceTest, MockupRealSourcesShotsDeviceTest): real app, real CloudStream extensions, real episodes, dark themes only
(Afterglow, Tsuki Night, Material You). Frames, backdrops, type and decoration are drawn here in code.
Usage: python3 make_mockups.py [raw_dir] [out_dir]"""
import glob, math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from frames import phone, phone_land, tv, drop_shadow, backdrop, font, pill
from features import FEATURES

HERE = os.path.dirname(os.path.abspath(__file__))
RAW = (sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "raw")) + "/"
OUT = (sys.argv[2] if len(sys.argv) > 2 else os.path.join(HERE, "..", "mockups")) + "/"
os.makedirs(OUT, exist_ok=True)
W, H = 1920, 1080
INK = (247, 242, 234)
MUTED = (204, 196, 188)
CJK = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"

THEMES = {  # base, glow 1, glow 2, accent, label
    "afterglow": ((12, 8, 6), (128, 54, 14), (76, 22, 38), (255, 150, 72), "Afterglow"),
    "materialyou": ((10, 12, 20), (40, 58, 116), (76, 40, 104), (172, 192, 255), "Material You"),
    "tsukinight": ((10, 9, 18), (90, 64, 22), (44, 30, 88), (238, 192, 102), "Tsuki Night"),
}


PREFIXES = ("r56z", "r54m")  # r56 release captures first, then the r54 marketing test (both run on the r56 head)


def find(form, name):
    """The capture for (form, name) in any allowed theme; never a Washi Day (light) capture.
    real_<form>_<name>.png (MockupRealSourcesShotsDeviceTest) is drawn with the Tsuki Night palette."""
    for pre in PREFIXES:
        for theme in THEMES:  # exact name match: "settings" must not pick up "reader_settings"
            p = f"{RAW}{pre}_{form}_{theme}_{name}.png"
            if os.path.exists(p):
                return Image.open(p), theme
    real = f"{RAW}real_{form}_{name}.png"
    if os.path.exists(real):
        return Image.open(real), "tsukinight"
    raise FileNotFoundError(f"{form}/{name}")


def wrap(d, text, f, width):
    out, cur = [], ""
    for w in text.split():
        t = (cur + " " + w).strip()
        if d.textlength(t, font=f) <= width:
            cur = t
        else:
            out.append(cur); cur = w
    out.append(cur)
    return out


def decorate(c, acc, glyph, rng):
    """Dot grid, a large translucent kanji, thin orbit lines and sparkles."""
    layer = Image.new("RGBA", c.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for gx in range(60, W, 48):
        for gy in range(60, H, 48):
            fade = max(0.0, 1 - math.hypot(gx - 1300, gy - 540) / 1100)
            if fade > 0.05:
                d.ellipse((gx - 1.5, gy - 1.5, gx + 1.5, gy + 1.5), fill=(255, 255, 255, int(26 * fade)))
    if glyph:
        f = ImageFont.truetype(CJK, 620)
        d.text((1010, 150), glyph, font=f, fill=acc + (20,))
    for r, a in ((430, 46), (520, 26)):
        d.ellipse((1330 - r, 540 - r, 1330 + r, 540 + r), outline=acc + (a,), width=2)
    for _ in range(26):
        x, y = rng.randint(760, W - 40), rng.randint(40, H - 120)
        s = rng.choice((1, 1, 2, 3))
        d.ellipse((x - s, y - s, x + s, y + s), fill=(255, 255, 255, rng.randint(60, 160)))
    c.alpha_composite(layer)
    glow = Image.new("RGBA", c.size, (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse((1330 - 360, 540 - 330, 1330 + 360, 540 + 330), fill=acc + (70,))
    c.alpha_composite(glow.filter(ImageFilter.GaussianBlur(140)))


def text_column(d, f, acc, n, d2=None):
    """Draws the head (badge, kicker, title) on d and the body + bullets on d2 (or d)."""
    d2 = d2 or d
    x, y, width = 100, 190, 660
    pill(d, (x, y), f"2.7  ·  {n:02d}", font("unbounded_600.ttf", 18), (20, 14, 10), acc, pad=(20, 10))
    y += 72
    d.text((x, y), f["kicker"].upper(), font=font("unbounded_600.ttf", 21), fill=acc)
    y += 48
    size = f.get("tsize", 62)
    ft = font("unbounded_700.ttf", size)
    for ln in f["title"].split("\n"):
        d.text((x, y), ln, font=ft, fill=INK)
        y += int(size * 1.2)
    y += 20
    d = d2
    fb = font("manrope_medium.ttf", 29)
    for ln in wrap(d, f["body"], fb, width):
        d.text((x, y), ln, font=fb, fill=MUTED)
        y += 43
    y += 26
    fbul = font("manrope_semibold.ttf", 26)
    for it in f.get("bullets", []):
        d.rounded_rectangle((x, y + 9, x + 22, y + 31), 7, fill=acc)
        d.line((x + 6, y + 20, x + 10, y + 25, x + 17, y + 14), fill=(20, 14, 10), width=3)
        for k, ln in enumerate(wrap(d, it, fbul, width - 44)):
            d.text((x + 40, y + k * 36), ln, font=fbul, fill=INK)
        y += 36 * len(wrap(d, it, fbul, width - 44)) + 16


def brand(d, acc, theme_label, credit=None):
    d.line((100, H - 96, W - 100, H - 96), fill=(255, 255, 255, 24), width=1)
    if credit:
        fc = font("manrope_regular.ttf", 15)
        d.text((100, H - 38), credit, font=fc, fill=(140, 132, 126))
    d.text((100, H - 74), "YUMEIRO", font=font("unbounded_700.ttf", 24), fill=acc)
    f = font("manrope_medium.ttf", 20)
    t = f"Real emulator captures  ·  Yumeiro 2.7.0  ·  Theme: {theme_label}"
    d.text((W - 100 - d.textlength(t, font=f), H - 70), t, font=f, fill=(160, 152, 146))


def callout(c, xy, text, acc, size=23):
    d = ImageDraw.Draw(c)
    f = font("manrope_bold.ttf", size)
    tw = d.textlength(text, font=f)
    x, y = xy
    w, h = int(tw + 76), int(size * 2.3)
    layer = Image.new("RGBA", c.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).rounded_rectangle((x, y, x + w, y + h), h // 2, fill=(20, 16, 24, 228), outline=acc + (190,), width=2)
    c.alpha_composite(layer.filter(ImageFilter.GaussianBlur(0.4)))
    d.ellipse((x + 24, y + h // 2 - 7, x + 38, y + h // 2 + 7), fill=acc)
    d.text((x + 52, y + (h - size * 1.3) // 2), text, font=f, fill=INK)


def place(c, shots):
    """Puts the device(s) on the right half. shots: list of (kind, image)."""
    kinds = [k for k, _ in shots]
    if kinds == ["phone"]:
        p = phone(shots[0][1], 860); drop_shadow(c, p, (1330 - p.width // 2, 90))
    elif kinds == ["phone", "phone"]:
        a = phone(shots[0][1], 800); b = phone(shots[1][1], 800)
        drop_shadow(c, a, (930, 150)); drop_shadow(c, b, (1350, 90))
    elif kinds == ["land"]:
        p = phone_land(shots[0][1], 1000); drop_shadow(c, p, (1320 - p.width // 2, 500 - p.height // 2))
    elif kinds == ["land", "phone"]:
        p = phone_land(shots[0][1], 900); drop_shadow(c, p, (800, 330))
        q = phone(shots[1][1], 760); drop_shadow(c, q, (1480, 100))
    elif kinds == ["tv"]:
        t = tv(shots[0][1], 1060); drop_shadow(c, t, (1330 - t.width // 2, 220))
    elif kinds == ["tv", "phone"]:
        t = tv(shots[0][1], 980); drop_shadow(c, t, (820, 210))
        p = phone(shots[1][1], 600); drop_shadow(c, p, (1570, 350))
    elif kinds == ["tv", "land"]:
        t = tv(shots[0][1], 960); drop_shadow(c, t, (800, 150))
        p = phone_land(shots[1][1], 640); drop_shadow(c, p, (1240, 600))
    elif kinds == ["tv", "tv"]:
        a = tv(shots[0][1], 780); drop_shadow(c, a, (760, 100))
        b = tv(shots[1][1], 700); drop_shadow(c, b, (1150, 500))
    else:
        raise ValueError(kinds)


def layers(n, f, pad=0):
    """Separate layers (also used by the promo video): bg, deco, devices, head, body, brand, accent."""
    shots, theme = [], None
    for kind, form, name in f["shots"]:
        im, th = find(form, name)
        theme = theme or th
        shots.append((kind, im))
    c1, c2, c3, acc, label = THEMES[theme]
    L = {"accent": acc, "theme": theme, "label": label}
    L["bg"] = backdrop(W + 2 * pad, H + 2 * pad, c1, c2, c3)
    L["deco"] = Image.new("RGBA", (W, H), (0, 0, 0, 0)); decorate(L["deco"], acc, f.get("glyph"), random.Random(n))
    L["dev"] = Image.new("RGBA", (W, H), (0, 0, 0, 0)); place(L["dev"], shots)
    for (x, y, t) in f.get("callouts", []):
        callout(L["dev"], (x, y), t, acc)
    L["head"] = Image.new("RGBA", (W, H), (0, 0, 0, 0)); L["body"] = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    text_column(ImageDraw.Draw(L["head"]), f, acc, n, ImageDraw.Draw(L["body"]))
    L["brand"] = Image.new("RGBA", (W, H), (0, 0, 0, 0)); brand(ImageDraw.Draw(L["brand"]), acc, label, f.get("credit"))
    return L


def render(n, f):
    L = layers(n, f)
    c = L["bg"].convert("RGBA")
    for k in ("deco", "dev", "head", "body", "brand"):
        c.alpha_composite(L[k])
    name = f"{n:02d}_{f['id']}"
    c.convert("RGB").save(OUT + name + ".png", optimize=True)
    return name


def available():
    """(number, feature) for every feature whose captures exist, numbered in order."""
    out = []
    for f in FEATURES:
        try:
            [find(form, name) for _, form, name in f["shots"]]
        except FileNotFoundError:
            continue
        out.append((len(out) + 1, f))
    return out


if __name__ == "__main__":
    only = set(sys.argv[3:])
    done, skipped, n = [], [], 0
    for f in FEATURES:  # numbered in order among the features whose captures exist
        try:
            [find(form, name) for _, form, name in f["shots"]]
        except FileNotFoundError as e:
            skipped.append(f"{f['id']}: missing {e}"); continue
        n += 1
        if only and f["id"] not in only:
            continue
        done.append(render(n, f))
    print("wrote", len(done)); [print("  ", x) for x in done]
    print("skipped", len(skipped)); [print("  ", x) for x in skipped]
