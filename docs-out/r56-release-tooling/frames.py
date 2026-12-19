"""Device frames drawn in code (no third-party frame assets) for Yumeiro mockups and the promo video."""
from PIL import Image, ImageDraw, ImageFilter, ImageFont

import os
FONT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "src", "main", "res", "font") + "/"


def font(name, size):
    return ImageFont.truetype(FONT + name, size)


def _mask(size, r):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), r, fill=255)
    return m


def _glass(w, h, r):
    """A soft diagonal reflection laid over the screen."""
    g = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(g)
    d.polygon([(0, 0), (int(w * 0.55), 0), (int(w * 0.15), h), (0, h)], fill=(255, 255, 255, 6))
    m = _mask((w, h), r)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(g, (0, 0), m)
    return out


def phone(shot, height=1800):
    """Modern flat phone: thin dark bezel, metal rim, punch-hole camera."""
    s = shot.convert("RGB")
    sh = int(height * 0.965)
    sw = int(sh * s.width / s.height)
    s = s.resize((sw, sh), Image.LANCZOS)
    bez = int(height * 0.0175)
    W, H = sw + bez * 2, sh + bez * 2
    R = int(W * 0.13)
    dev = Image.new("RGBA", (W + 8, H + 8), (0, 0, 0, 0))
    d = ImageDraw.Draw(dev)
    d.rounded_rectangle((0, 0, W + 7, H + 7), R + 4, fill=(122, 118, 126, 255))          # rim highlight
    d.rounded_rectangle((2, 2, W + 5, H + 5), R + 2, fill=(46, 44, 52, 255))            # rim
    d.rounded_rectangle((4, 4, W + 3, H + 3), R, fill=(8, 8, 10, 255))                 # bezel
    sr = R - bez
    dev.paste(s, (4 + bez, 4 + bez), _mask(s.size, sr))
    dev.alpha_composite(_glass(sw, sh, sr), (4 + bez, 4 + bez))
    dev.info["screen"] = (4 + bez, 4 + bez, sw, sh, sr)
    cx, cy, cr = 4 + bez + sw // 2, 4 + bez + int(sh * 0.018), max(6, int(sw * 0.014))
    d = ImageDraw.Draw(dev)
    d.ellipse((cx - cr, cy - cr, cx + cr, cy + cr), fill=(4, 4, 6, 255))
    d.ellipse((cx - cr // 3, cy - cr // 3, cx + cr // 3, cy + cr // 3), fill=(24, 30, 44, 255))
    # side buttons
    full = Image.new("RGBA", (dev.width + 8, dev.height), (0, 0, 0, 0))
    fd = ImageDraw.Draw(full)
    fd.rounded_rectangle((dev.width - 2, int(H * 0.2), dev.width + 5, int(H * 0.27)), 3, fill=(70, 68, 76, 255))
    fd.rounded_rectangle((dev.width - 2, int(H * 0.31), dev.width + 5, int(H * 0.36)), 3, fill=(70, 68, 76, 255))
    full.alpha_composite(dev, (0, 0))
    full.info["screen"] = dev.info["screen"]
    return full


def tablet(shot, width=1800):
    """Landscape tablet: even bezel, soft aluminium edge, camera on the long edge."""
    s = shot.convert("RGB")
    sw = int(width * 0.94)
    sh = int(sw * s.height / s.width)
    s = s.resize((sw, sh), Image.LANCZOS)
    bez = int(width * 0.03)
    W, H = sw + bez * 2, sh + bez * 2
    R = int(H * 0.06)
    dev = Image.new("RGBA", (W + 8, H + 8), (0, 0, 0, 0))
    d = ImageDraw.Draw(dev)
    d.rounded_rectangle((0, 0, W + 7, H + 7), R + 4, fill=(176, 172, 168, 255))
    d.rounded_rectangle((3, 3, W + 4, H + 4), R + 1, fill=(18, 18, 22, 255))
    sr = max(10, R // 3)
    dev.paste(s, (4 + bez, 4 + bez), _mask(s.size, sr))
    dev.alpha_composite(_glass(sw, sh, sr), (4 + bez, 4 + bez))
    dev.info["screen"] = (4 + bez, 4 + bez, sw, sh, sr)
    cx, cy, cr = 4 + W // 2, 4 + bez // 2, max(5, bez // 6)
    d.ellipse((cx - cr, cy - cr, cx + cr, cy + cr), fill=(34, 40, 54, 255))
    return dev


def tv(shot, width=1800, stand=True):
    """Slim TV: hairline bezel, chin, and a low centre stand."""
    s = shot.convert("RGB")
    bez = max(6, int(width * 0.008))
    sw = width - bez * 2
    sh = int(sw * s.height / s.width)
    s = s.resize((sw, sh), Image.LANCZOS)
    W, H = width, sh + bez * 2
    chin = int(H * 0.025)
    st = int(H * 0.09) if stand else 0
    dev = Image.new("RGBA", (W, H + chin + st), (0, 0, 0, 0))
    d = ImageDraw.Draw(dev)
    d.rounded_rectangle((0, 0, W - 1, H + chin), 10, fill=(20, 20, 24, 255))
    d.rounded_rectangle((0, H - 2, W - 1, H + chin), 8, fill=(36, 36, 42, 255))
    d.rectangle((W // 2 - 26, H + chin // 2 - 2, W // 2 + 26, H + chin // 2 + 2), fill=(90, 90, 98, 255))
    dev.paste(s, (bez, bez))
    dev.alpha_composite(_glass(sw, sh, 2), (bez, bez))
    dev.info["screen"] = (bez, bez, sw, sh, 2)
    if stand:
        d.polygon([(W // 2 - 30, H + chin), (W // 2 + 30, H + chin), (W // 2 + 22, H + chin + st - 14), (W // 2 - 22, H + chin + st - 14)], fill=(40, 40, 46, 255))
        d.rounded_rectangle((W // 2 - int(W * 0.17), H + chin + st - 16, W // 2 + int(W * 0.17), H + chin + st - 4), 6, fill=(52, 52, 58, 255))
    return dev


def drop_shadow(canvas, dev, xy, blur=50, alpha=170, offset=(0, 40)):
    a = dev.split()[-1].point(lambda v: alpha if v > 0 else 0)
    sh = Image.new("RGBA", dev.size, (0, 0, 0, 255))
    sh.putalpha(a)
    pad = blur * 3
    big = Image.new("RGBA", (dev.width + pad * 2, dev.height + pad * 2), (0, 0, 0, 0))
    big.alpha_composite(sh, (pad, pad))
    big = big.filter(ImageFilter.GaussianBlur(blur))
    canvas.alpha_composite(big, (xy[0] - pad + offset[0], xy[1] - pad + offset[1]))
    canvas.alpha_composite(dev, xy)


def backdrop(w, h, c1, c2, c3, grain=True):
    """Dark gradient with two soft colour glows and fine grain."""
    im = Image.new("RGB", (w, h), c1)
    glow = Image.new("RGB", (w, h), c1)
    d = ImageDraw.Draw(glow)
    d.ellipse((-w * 0.25, -h * 0.4, w * 0.7, h * 0.6), fill=c2)
    d.ellipse((w * 0.45, h * 0.35, w * 1.35, h * 1.4), fill=c3)
    glow = glow.filter(ImageFilter.GaussianBlur(min(w, h) // 4))
    im = Image.blend(im, glow, 0.6)
    if grain:
        import random
        n = Image.effect_noise((w // 2, h // 2), 18).resize((w, h)).convert("RGB")
        im = Image.blend(im, n, 0.035)
    return im.convert("RGBA")


def pill(d, xy, text, f, fg, bg, pad=(26, 12)):
    x, y = xy
    tw = d.textlength(text, font=f)
    a, b = f.getbbox("Ag")[1], f.getbbox("Ag")[3]
    d.rounded_rectangle((x, y, x + tw + pad[0] * 2, y + (b - a) + pad[1] * 2), (b - a + pad[1] * 2) // 2, fill=bg)
    d.text((x + pad[0], y + pad[1] - a), text, font=f, fill=fg)
    return x + tw + pad[0] * 2


def phone_land(shot, width=1500):
    """The same phone held sideways (player and reader in landscape)."""
    s = shot.convert("RGB").rotate(90, expand=True)
    dev = phone(s, width)
    x, y, w, h, r = dev.info["screen"]
    out = dev.rotate(-90, expand=True)
    W0 = dev.width
    out.info["screen"] = (dev.height - y - h, x, h, w, r)
    return out
