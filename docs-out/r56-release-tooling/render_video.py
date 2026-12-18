"""Yumeiro 2.7.0 promo video (~45 s, 1920x1080, 30 fps). Built only from the real emulator captures:
each scene reuses the mockup layers (backdrop, decoration, framed devices, type) and animates them —
parallax drift, device rise, staggered type, light sweep — joined by whip-pan, zoom-punch and light-leak
transitions. Writes frames to ffmpeg and a cue sheet (cues.json) that make_audio.py scores to.
Usage: python3 render_video.py raw_dir out_dir"""
import json, math, os, subprocess, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import make_mockups as M
from features import FEATURES
from frames import backdrop, font

OUT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(M.HERE, "..", "video")
os.makedirs(OUT, exist_ok=True)
W, H, FPS = 1920, 1080, 30
PAD = 60
INK = (247, 242, 234)

# Scene order: (feature id, seconds). Intro / grid / outro are drawn separately.
ORDER = [("hero", 3.0), ("floating_bar", 2.3), ("add_website", 2.6), ("website_title", 2.2), ("cloud_download", 2.6),
         ("cloud_files", 2.4), ("cloud_settings", 2.2), ("telegram", 2.2), ("player_new", 2.6), ("time_by_speech", 2.2),
         ("translate_search", 2.2), ("up_next", 2.2), ("episode_art", 2.0), ("search_filters", 2.2), ("library", 2.0),
         ("reader_landscape", 2.0), ("manga_novels", 2.2), ("music", 2.0), ("tracking", 2.0), ("android_tv", 2.6)]
INTRO, GRID, OUTRO, XF = 3.2, 3.0, 4.0, 0.4  # XF = transition overlap
TRANS = ["whip", "zoom", "leak"]


def ease(x):
    x = min(1.0, max(0.0, x)); return 1 - (1 - x) ** 3


def ease_back(x):
    x = min(1.0, max(0.0, x)); c = 1.4; return 1 + (c + 1) * (x - 1) ** 3 + c * (x - 1) ** 2


def faded(im, a):
    if a >= 1: return im
    im = im.copy(); im.putalpha(im.split()[-1].point(lambda v: int(v * max(0, a)))); return im


def comp(c, im, x=0, y=0, a=1.0, scale=1.0, cx=None, cy=None):
    if a <= 0: return
    if scale != 1.0:
        cx = W // 2 if cx is None else cx; cy = H // 2 if cy is None else cy
        nw, nh = int(im.width * scale), int(im.height * scale)
        im = im.resize((nw, nh), Image.BILINEAR)
        x += int(cx - cx * scale); y += int(cy - cy * scale)
    c.alpha_composite(faded(im, a), (int(x), int(y))) if x >= 0 and y >= 0 else c.paste(faded(im, a), (int(x), int(y)), faded(im, a))


# ---------- feature scene ----------
class Scene:
    def __init__(self, n, f, dur):
        self.L = M.layers(n, f, pad=PAD)
        self.dur, self.acc = dur, self.L["accent"]
        self.static = self.L["deco"]

    def frame(self, t):
        L = self.L
        ox = PAD + 40 * math.sin(t * 0.5) - 20; oy = PAD + 24 * math.cos(t * 0.4) - 12
        c = L["bg"].crop((int(ox), int(oy), int(ox) + W, int(oy) + H)).convert("RGBA")
        comp(c, L["deco"], 0, 0, ease(t / 0.5), 1.0 + 0.03 * t / self.dur, 1330, 540)
        k = ease_back(t / 0.7)
        comp(c, L["dev"], int(60 * (1 - k)), int(140 * (1 - k)), ease(t / 0.35), 0.94 + 0.06 * k + 0.012 * t, 1330, 540)
        comp(c, L["head"], int(-70 * (1 - ease((t - 0.08) / 0.5))), 0, ease((t - 0.08) / 0.45))
        comp(c, L["body"], int(-50 * (1 - ease((t - 0.32) / 0.5))), 0, ease((t - 0.32) / 0.45))
        comp(c, L["brand"], 0, 0, 1.0)
        sweep(c, (t - 0.25) / 0.9, self.acc)
        return c


def sweep(c, p, acc):
    """A soft diagonal light band that passes once over the devices."""
    if not 0 < p < 1: return
    band = Image.new("L", (W, H), 0)
    x = int(700 + p * 1500)
    ImageDraw.Draw(band).polygon([(x, 0), (x + 120, 0), (x - 260, H), (x - 380, H)], fill=60)
    band = band.filter(ImageFilter.GaussianBlur(40))
    light = Image.new("RGBA", (W, H), (255, 240, 220, 0)); light.putalpha(band)
    c.alpha_composite(light)


# ---------- intro / grid / outro ----------
def logo_layer(size, acc, sub=None, subsize=34):
    lay = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(lay)
    f = font("unbounded_800.ttf", size)
    tw = d.textlength("YUMEIRO", font=f)
    d.text(((W - tw) / 2, H / 2 - size * 0.75), "YUMEIRO", font=f, fill=INK)
    if sub:
        fs = font("manrope_semibold.ttf", subsize)
        sw = d.textlength(sub, font=fs)
        d.text(((W - sw) / 2, H / 2 + size * 0.55), sub, font=fs, fill=acc)
    return lay


class Intro:
    def __init__(self, dur):
        self.dur = dur
        c1, c2, c3, acc, _ = M.THEMES["afterglow"]
        self.acc = acc
        self.bg = backdrop(W + 2 * PAD, H + 2 * PAD, c1, c2, c3)
        self.logo = logo_layer(150, acc)
        self.sub = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(self.sub)
        fs = font("manrope_semibold.ttf", 40); s = "Everything new in Yumeiro 2.7"
        d.text(((W - d.textlength(s, font=fs)) / 2, H / 2 + 110), s, font=fs, fill=acc)
        fp = font("unbounded_600.ttf", 22); s2 = f"{len(M.available())} HIGHLIGHTS  ·  REAL CAPTURES  ·  PHONE & ANDROID TV"
        d.text(((W - d.textlength(s2, font=fp)) / 2, H / 2 + 185), s2, font=fp, fill=(196, 188, 180))

    def frame(self, t):
        ox = PAD + 30 * math.sin(t * 0.6)
        c = self.bg.crop((int(ox), PAD, int(ox) + W, PAD + H)).convert("RGBA")
        rings = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(rings)
        for i in range(4):
            r = 120 + (t * 260 + i * 160) % 700
            a = int(90 * (1 - r / 820))
            d.ellipse((W / 2 - r, H / 2 - r - 30, W / 2 + r, H / 2 + r - 30), outline=self.acc + (max(0, a),), width=3)
        c.alpha_composite(rings)
        k = ease((t - 0.15) / 0.9)
        comp(c, self.logo, 0, int(30 * (1 - k)), k, 1.25 - 0.25 * k)
        comp(c, self.sub, 0, int(20 * (1 - ease((t - 0.8) / 0.6))), ease((t - 0.8) / 0.5))
        sweep(c, (t - 0.9) / 1.1, self.acc)
        return c


class Grid:
    """Quick wall of the finished mockups."""
    def __init__(self, dur, mock_dir):
        self.dur = dur
        names = sorted(p for p in os.listdir(mock_dir) if p.endswith(".png"))[:12]
        tw, th = 600, 338
        self.tiles = [Image.open(os.path.join(mock_dir, p)).convert("RGBA").resize((tw, th), Image.LANCZOS) for p in names]
        c1, c2, c3, acc, _ = M.THEMES["tsukinight"]
        self.bg = backdrop(W, H, c1, c2, c3).convert("RGBA"); self.acc = acc
        y, x = np.ogrid[:H, :W]
        d = np.sqrt(((x - W / 2) / 700) ** 2 + ((y - H / 2) / 260) ** 2)
        a = (np.clip(1.25 - d, 0, 1) * 200).astype(np.uint8)
        self.scrim = Image.new("RGBA", (W, H), (8, 6, 14, 0)); self.scrim.putalpha(Image.fromarray(a))
        self.label = Image.new("RGBA", (W, H), (0, 0, 0, 0)); dl = ImageDraw.Draw(self.label)
        f1 = font("unbounded_800.ttf", 96); s1 = f"{len(M.available())} highlights"
        dl.text(((W - dl.textlength(s1, font=f1)) / 2, H / 2 - 90), s1, font=f1, fill=INK)
        f2 = font("manrope_semibold.ttf", 34); s2 = "Every screen captured from the real app"
        dl.text(((W - dl.textlength(s2, font=f2)) / 2, H / 2 + 40), s2, font=f2, fill=acc)

    def frame(self, t):
        c = self.bg.copy()
        wall = Image.new("RGBA", (3 * 640 + 400, 4 * 370), (0, 0, 0, 0))
        for i, tile in enumerate(self.tiles):
            r, q = divmod(i, 4)
            a = ease((t - 0.06 * i) / 0.35)
            m = Image.new("L", tile.size, 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, tile.width - 1, tile.height - 1), 18, fill=int(255 * a))
            wall.paste(tile, (q * 640 + (r % 2) * 200, r * 370), m)
        x = int(-220 - t * 90); y = int(-60 - t * 30)
        c.paste(wall, (x, y), wall)
        c.alpha_composite(self.scrim)
        k = ease((t - 0.3) / 0.5)
        comp(c, self.label, 0, int(30 * (1 - k)), k, 1.1 - 0.1 * k)
        return c


class Outro:
    def __init__(self, dur):
        self.dur = dur
        c1, c2, c3, acc, _ = M.THEMES["afterglow"]
        self.acc = acc
        self.bg = backdrop(W + 2 * PAD, H + 2 * PAD, c1, c2, c3)
        self.logo = logo_layer(130, acc, "Anime, films, live TV, manga & novels — phone and Android TV")
        self.chips = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(self.chips)
        fp = font("unbounded_600.ttf", 22)
        items = ["Afterglow", "Tsuki Night", "Material You"]
        widths = [d.textlength(s, font=fp) + 56 for s in items]
        x = (W - sum(widths) - 24 * 2) / 2
        for s, w in zip(items, widths):
            d.rounded_rectangle((x, H / 2 + 180, x + w, H / 2 + 236), 28, outline=acc, width=2)
            d.text((x + 28, H / 2 + 193), s, font=fp, fill=INK); x += w + 24

    def frame(self, t):
        ox = PAD + 30 * math.sin(t * 0.5)
        c = self.bg.crop((int(ox), PAD, int(ox) + W, PAD + H)).convert("RGBA")
        k = ease(t / 0.8)
        comp(c, self.logo, 0, int(40 * (1 - k)), k, 0.9 + 0.1 * k)
        comp(c, self.chips, 0, int(20 * (1 - ease((t - 0.6) / 0.5))), ease((t - 0.6) / 0.5))
        sweep(c, (t - 0.5) / 1.2, self.acc)
        if t > self.dur - 0.6:
            c.alpha_composite(Image.new("RGBA", (W, H), (0, 0, 0, int(255 * ease((t - self.dur + 0.6) / 0.6)))))
        return c


# ---------- transitions ----------
def arr(im): return np.asarray(im.convert("RGB"), dtype=np.float32)


def mblur_x(a, amount):
    """Horizontal box blur of width `amount` px (motion blur for the whip pan)."""
    k = int(amount)
    if k < 3: return a
    c = np.cumsum(np.pad(a, ((0, 0), (k // 2 + 1, k - k // 2), (0, 0)), mode="edge"), axis=1, dtype=np.float32)
    return (c[:, k:k + a.shape[1]] - c[:, :a.shape[1]]) / k


def transition(kind, a_img, b_img, p):
    A, B = arr(a_img), arr(b_img)
    if kind == "whip":
        e = ease(p) if p > 0 else 0
        e = 3 * p * p - 2 * p ** 3
        sh = int(e * W)
        out = np.concatenate([A[:, sh:], B[:, :sh]], axis=1) if sh > 0 else A
        out = mblur_x(out, 220 * math.sin(math.pi * p))
    elif kind == "zoom":
        s = 1 + 0.35 * math.sin(math.pi * p)
        src = a_img if p < 0.5 else b_img
        z = src.resize((int(W * s), int(H * s)), Image.BILINEAR)
        l, t = (z.width - W) // 2, (z.height - H) // 2
        Z = arr(z.crop((l, t, l + W, t + H)))
        mix = min(1, max(0, (p - 0.35) / 0.3))
        out = Z * (1 - mix) + B * mix if p < 0.5 else Z
        flash = 0.35 * math.sin(math.pi * p) ** 4
        out = out * (1 - flash) + 255 * flash
    else:  # light leak
        m = 3 * p * p - 2 * p ** 3
        out = A * (1 - m) + B * m
        g = np.linspace(0, 1, W)[None, :, None]
        leak = np.exp(-((g - (1.2 - 1.4 * p)) ** 2) / 0.05) * np.array([255, 170, 90])[None, None, :]
        out = out + leak * 0.7 * math.sin(math.pi * p) ** 2
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))


def vignette():
    y, x = np.ogrid[:H, :W]
    d = np.sqrt(((x - W / 2) / (W / 2)) ** 2 + ((y - H / 2) / (H / 2)) ** 2)
    return np.clip(1 - 0.28 * np.clip(d - 0.55, 0, None) ** 1.6, 0, 1)[..., None].astype(np.float32)


def main():
    raw = sys.argv[1]
    M.RAW = raw.rstrip("/") + "/"
    mock_dir = sys.argv[3] if len(sys.argv) > 3 else os.path.join(M.HERE, "..", "mockups")
    avail = {f["id"]: (n, f) for n, f in M.available()}
    scenes = [Intro(INTRO)]
    for fid, d in ORDER:
        if fid in avail:
            scenes.append(Scene(*avail[fid], d))
        else:
            print("skip", fid)
    scenes.insert(len(scenes) - 1, Grid(GRID, mock_dir))
    scenes.append(Outro(OUTRO))
    starts, t0 = [], 0.0
    for s in scenes:
        starts.append(t0); t0 += s.dur - XF
    total = t0 + XF
    cues = {"total": total, "cuts": [st for st in starts[1:]], "logo": [0.15, starts[-1] + 0.1],
            "text": [st + 0.1 for st in starts[1:-1]], "scenes": [type(s).__name__ for s in scenes]}
    json.dump(cues, open(os.path.join(OUT, "cues.json"), "w"), indent=1)
    vig = vignette()
    path = os.path.join(OUT, "silent.mp4")
    ff = subprocess.Popen(["ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS),
                           "-i", "-", "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p", path], stdin=subprocess.PIPE)
    nframes = int(total * FPS)
    for fi in range(nframes):
        t = fi / FPS
        i = max(k for k, st in enumerate(starts) if st <= t)
        if i > 0 and t < starts[i] + XF:  # the previous scene hands over to this one
            p = (t - starts[i]) / XF
            img = transition(TRANS[i % len(TRANS)], scenes[i - 1].frame(t - starts[i - 1]), scenes[i].frame(t - starts[i]), p)
        else:
            img = scenes[i].frame(t - starts[i]).convert("RGB")
        a = arr(img) * vig
        grain = np.random.default_rng(fi).normal(0, 3.0, (H // 2, W // 2, 1)).astype(np.float32).repeat(2, 0).repeat(2, 1)
        ff.stdin.write(np.clip(a + grain, 0, 255).astype(np.uint8).tobytes())
        if fi % 150 == 0: print(f"frame {fi}/{nframes}", flush=True)
    ff.stdin.close(); ff.wait()
    print("total", round(total, 2), "s ->", path)


if __name__ == "__main__":
    main()
