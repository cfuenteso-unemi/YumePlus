"""Original soundtrack + sound effects for the Yumeiro 2.7.0 promo, synthesized here from scratch (no samples, no
third-party audio). 112 BPM, A minor (Am - F - C - G): warm pad, plucked arpeggio, sub bass, kick/clap/hats,
a riser into the first drop and a filtered outro. SFX are placed from the video's cue sheet (cues.json):
whooshes on cuts, soft pops when type lands, impacts on the logo. Usage: python3 make_audio.py video_dir"""
import json, os, sys, wave
import numpy as np

D = sys.argv[1]
cues = json.load(open(os.path.join(D, "cues.json")))
SR = 48000
DUR = cues["total"] + 0.3  # the video ends on black after the outro fade
N = int(SR * DUR)
rng = np.random.default_rng(56)
BPM = 112
BEAT = 60 / BPM
DROP = cues["cuts"][0]  # first feature scene


def hz(m): return 440 * 2 ** ((m - 69) / 12)


def add(buf, at, y, gain=1.0):
    i = int(at * SR)
    if i >= len(buf) or i + len(y) <= 0: return
    j = max(0, -i); i = max(0, i)
    m = min(len(y) - j, len(buf) - i)
    buf[i:i + m] += y[j:j + m] * gain


def lp(x, k):  # one-pole low-pass, k in (0,1]
    y = np.empty_like(x); s = 0.0
    for i in range(len(x)):
        s += k * (x[i] - s); y[i] = s
    return y


def lp_fast(x, n):
    return np.convolve(x, np.ones(n) / n, mode="same")


CHORDS = [[57, 60, 64, 67, 71], [53, 57, 60, 64, 67], [48, 55, 60, 64, 67], [55, 59, 62, 67, 69]]  # Am9 Fmaj7 Cadd9 G6
BASS = [45, 41, 48, 43]


def chord_at(t): return int((t / (4 * BEAT * 2))) % 4  # two bars per chord


def pad(L, R):
    bar2 = 8 * BEAT
    k = 0; t = 0.0
    while t < DUR:
        ch = CHORDS[k % 4]; n = int((bar2 + 1.0) * SR); tt = np.arange(n) / SR
        env = np.minimum(1, tt / 0.8) * np.minimum(1, np.maximum(0, (bar2 + 1.0 - tt) / 1.0))
        for v, m in enumerate(ch):
            for det, pan in ((0.996, 0.8), (1.004, 0.2), (1.0, 0.5)):
                saw = 2 * ((hz(m) * det * tt + v * 0.13) % 1) - 1
                y = lp_fast(saw, 30) * env * 0.02
                y = y - lp_fast(y, 400)
                add(L, t, y * (1 - pan) * 2); add(R, t, y * pan * 2)
        t += bar2; k += 1


def pluck(L, R, start, end):
    step = BEAT / 4; t = start; i = 0
    pattern = [0, 2, 4, 2, 1, 3, 4, 3]
    while t < end:
        ch = CHORDS[chord_at(t)]
        m = ch[pattern[i % 8]] + (12 if pattern[i % 8] < 2 else 0)
        n = int(0.32 * SR); tt = np.arange(n) / SR
        y = (np.sin(2 * np.pi * hz(m) * tt) + 0.15 * np.sin(4 * np.pi * hz(m) * tt)) * np.exp(-tt * 11) * 0.035
        y = lp_fast(y, 5)
        pan = 0.5 + 0.35 * np.sin(i * 0.7)
        add(L, t, y * (1 - pan) * 2); add(R, t, y * pan * 2)
        # simple dotted-eighth echo
        add(L, t + BEAT * 0.75, y * 0.35 * pan * 2); add(R, t + BEAT * 0.75, y * 0.35 * (1 - pan) * 2)
        t += step; i += 1


def drums(M, start, end):
    n = int(0.4 * SR); tt = np.arange(n) / SR
    kick = np.sin(2 * np.pi * (50 * tt + 110 / 30 * (1 - np.exp(-tt * 30)))) * np.exp(-tt * 8) * 0.85
    click = rng.standard_normal(n); click = (click - lp_fast(click, 3)) * np.exp(-tt * 260) * 0.25
    kick = kick + click
    cn = int(0.25 * SR); ct = np.arange(cn) / SR
    clap = rng.standard_normal(cn) * (np.exp(-ct * 30) + 0.6 * np.exp(-((ct - 0.012) * 400) ** 2))
    clap = lp_fast(clap - lp_fast(clap, 8), 3) * 0.2
    hn = int(0.06 * SR); ht = np.arange(hn) / SR
    hat = rng.standard_normal(hn); hat = (hat - lp_fast(hat, 3)) * np.exp(-ht * 70) * 0.05
    b = 0; t = start
    while t < end:
        add(M, t, kick)
        if b % 2 == 1: add(M, t, clap)
        add(M, t + BEAT / 2, hat); add(M, t + BEAT / 4, hat, 0.4); add(M, t + 3 * BEAT / 4, hat, 0.5)
        t += BEAT; b += 1


def bass(M, start, end):
    t = start
    while t < end:
        m = BASS[chord_at(t)] - 12
        n = int(BEAT * 0.9 * SR); tt = np.arange(n) / SR
        y = np.sin(2 * np.pi * hz(m) * tt) + 0.12 * np.sin(4 * np.pi * hz(m) * tt)
        env = np.minimum(1, tt / 0.03) * np.exp(-tt * 3.0)
        add(M, t + BEAT * 0.12, lp_fast(y, 6) * env * 0.2)  # sidechain-ish: starts just after the kick
        t += BEAT / 2


def riser(at, length):
    n = int(length * SR); tt = np.arange(n) / SR
    noise = rng.standard_normal(n)
    hi = noise - lp_fast(noise, 4)
    f = 200 + 1800 * (tt / length) ** 2
    tone = np.sin(2 * np.pi * np.cumsum(f) / SR) * 0.15
    y = (hi * 0.2 + tone) * (tt / length) ** 2
    return at, y


def whoosh(length=0.55):
    n = int(length * SR); x = np.linspace(0, 1, n)
    noise = rng.standard_normal(n)
    lo = lp_fast(noise, 30) * 3.0; hi = noise - lp_fast(noise, 5)
    y = lo * (1 - x) + hi * x * 0.7
    return lp_fast(y, 7) * np.sin(np.pi * x) ** 2 * 0.11


def pop(f=900):
    n = int(0.12 * SR); tt = np.arange(n) / SR
    return np.sin(2 * np.pi * f * (1 + 0.5 * np.exp(-tt * 40)) * tt) * np.exp(-tt * 40) * 0.12


def impact():
    n = int(2.2 * SR); tt = np.arange(n) / SR
    boom = np.sin(2 * np.pi * (34 * tt + 70 / 9 * (1 - np.exp(-tt * 9)))) * np.exp(-tt * 2.2)
    shim = sum(np.sin(2 * np.pi * f * tt) for f in (1318.5, 1760, 2637)) * np.exp(-tt * 2.0) * 0.05
    return (boom + shim + rng.standard_normal(n) * np.exp(-tt * 20) * 0.1) * 0.5


def reverb(x, seconds=1.1, seed=0):
    """Small hall: convolution with decaying, low-passed noise (one IR per channel for width)."""
    n = int(seconds * SR); tt = np.arange(n) / SR
    ir = lp_fast(np.random.default_rng(seed).standard_normal(n), 6) * np.exp(-tt * 5.5); ir /= np.sqrt(np.sum(ir ** 2))
    m = 1 << int(np.ceil(np.log2(len(x) + n)))
    return np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(ir, m), m)[: len(x)]


def write(path, L, R):
    st = np.stack([L, R], 1)
    peak = np.max(np.abs(st)) or 1
    st = np.tanh(st / peak * 0.7) / np.tanh(0.7) * 0.84
    with wave.open(path, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((st * 32767).astype("<i2").tobytes())


if __name__ == "__main__":
    L = np.zeros(N); R = np.zeros(N); Mo = np.zeros(N)
    end_beats = cues["cuts"][-1]  # outro starts
    pad(L, R)
    pluck(L, R, DROP - 4 * BEAT, end_beats + 2 * BEAT)
    drums(Mo, DROP, end_beats)
    bass(Mo, DROP, end_beats)
    at, y = riser(DROP - 2.6, 2.6); add(Mo, at, y)
    t = np.arange(N) / SR
    fade = np.minimum(1, t / 0.6) * np.clip((DUR - t) / 2.5, 0, 1)
    music_L = (L + Mo) * fade; music_R = (R + Mo) * fade
    sL = np.zeros(N); sR = np.zeros(N)
    for k, c in enumerate(cues["cuts"]):  # a whoosh on every other cut, a softer one between
        w = whoosh() * (1.0 if k % 2 == 0 else 0.45); add(sL, c - 0.3, w); add(sR, c - 0.3, w * 0.8)
    for c in cues["text"]:
        p = pop(560 + 80 * (int(c * 10) % 3)) * 0.5; add(sL, c + 0.05, p); add(sR, c + 0.05, p)
    for c in cues["logo"]:
        im = impact(); add(sL, c, im); add(sR, c, im)
    write(os.path.join(D, "music.wav"), music_L, music_R)
    write(os.path.join(D, "sfx.wav"), sL, sR)
    sendL = (L * fade) * 0.5 + sL * 0.6; sendR = (R * fade) * 0.5 + sR * 0.6
    wetL, wetR = reverb(sendL, seed=1), reverb(sendR, seed=2)
    mix_L = music_L * 0.85 + sL * 0.4 + wetL * 0.07; mix_R = music_R * 0.85 + sR * 0.4 + wetR * 0.07
    write(os.path.join(D, "mix.wav"), mix_L, mix_R)
    print("audio", round(DUR, 2), "s")
