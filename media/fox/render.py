#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
«روباه زرنگ» — a 30 second Persian story short.

Renders 1920x1080 @ 30fps motion-graphics: generated storybook art with a
virtual camera (ken-burns + punch/shake), dust particles, light sweeps,
kinetic Persian typography (shaped with arabic_reshaper + bidi), synced
subtitles, a progress bar, plus a synthesised score under the narration.

usage:
    python render.py                 # full render -> out/robah-zarang-30s.mp4
    python render.py preview 1.5 7.2 # dump a few PNG frames into preview/
"""
import os
import sys
import math
import wave
import random
import subprocess

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

import arabic_reshaper
from bidi.algorithm import get_display
import imageio_ffmpeg

BASE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS = 1920, 1080, 30
DUR = 30.0
NF = int(round(DUR * FPS))
SR = 48000

FF = imageio_ffmpeg.get_ffmpeg_exe()
FONTS = os.path.join(BASE, "fonts")
RAW = os.path.join(BASE, "raw")
VOICE = os.path.join(BASE, "voice")
OUT = os.path.join(BASE, "out")
PREVIEW = os.path.join(BASE, "preview")
os.makedirs(OUT, exist_ok=True)

RESHAPER = arabic_reshaper.ArabicReshaper(
    configuration={"delete_harakat": False, "support_zwj": True}
)

# palette
CREAM = (255, 244, 224, 255)
AMBER = (255, 186, 96, 255)
AMBER_DEEP = (240, 148, 56, 255)
INK = (38, 26, 18, 255)
DARK = (16, 12, 10, 255)


# ---------------------------------------------------------------- text utils
def shape(t):
    return get_display(RESHAPER.reshape(t))


_fcache = {}


def font(name, size):
    key = (name, size)
    if key not in _fcache:
        _fcache[key] = ImageFont.truetype(
            os.path.join(FONTS, "Vazirmatn-%s.ttf" % name), size
        )
    return _fcache[key]


def text_img(text, fname, size, fill=CREAM, pad=24, line_gap=14):
    """Shaped, centred multiline text -> RGBA image."""
    f = font(fname, size)
    lines = shape(text).split("\n")
    meas = ImageDraw.Draw(Image.new("RGBA", (8, 8)))
    boxes = [meas.textbbox((0, 0), ln, font=f) for ln in lines]
    widths = [b[2] - b[0] for b in boxes]
    heights = [b[3] - b[1] for b in boxes]
    tw = int(max(widths) + pad * 2)
    th = int(sum(heights) + line_gap * (len(lines) - 1) + pad * 2)
    img = Image.new("RGBA", (tw, th), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    y = pad
    for ln, w, h in zip(lines, widths, heights):
        d.text((tw / 2, y + h / 2), ln, font=f, fill=fill, anchor="mm")
        y += h + line_gap
    return img


def with_glow(img, radius=22, color=(255, 160, 60), strength=0.9):
    a = img.split()[3].filter(ImageFilter.GaussianBlur(radius))
    a = a.point(lambda v: int(min(255, v * strength)))
    glow = Image.new("RGBA", img.size, color)
    glow.putalpha(a)
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    out.alpha_composite(glow)
    out.alpha_composite(img)
    return out


def with_shadow(img, blur=18, off=(0, 10), color=(0, 0, 0), strength=0.55):
    pad = blur * 2 + max(abs(off[0]), abs(off[1]))
    canvas = Image.new("RGBA", (img.width + pad * 2, img.height + pad * 2), (0, 0, 0, 0))
    a = Image.new("L", canvas.size, 0)
    a.paste(img.split()[3], (pad + off[0], pad + off[1]))
    a = a.filter(ImageFilter.GaussianBlur(blur)).point(lambda v: int(v * strength))
    sh = Image.new("RGBA", canvas.size, color)
    sh.putalpha(a)
    canvas.alpha_composite(sh)
    canvas.alpha_composite(img, (pad, pad))
    return canvas, pad


def paste_clipped(dst, src, x, y, alpha=None):
    if alpha is not None and alpha < 1.0:
        a = src.split()[3].point(lambda v: int(v * alpha))
        src = src.copy()
        src.putalpha(a)
    x, y = int(round(x)), int(round(y))
    sx0, sy0 = max(0, -x), max(0, -y)
    dx0, dy0 = max(0, x), max(0, y)
    w = min(src.width - sx0, dst.width - dx0)
    h = min(src.height - sy0, dst.height - dy0)
    if w <= 0 or h <= 0:
        return
    dst.alpha_composite(src.crop((sx0, sy0, sx0 + w, sy0 + h)), (dx0, dy0))


def put_scaled(dst, img, cx, cy, scale=1.0, alpha=1.0):
    if scale <= 0.01 or alpha <= 0.01:
        return
    if abs(scale - 1.0) > 0.002:
        nw, nh = max(1, int(img.width * scale)), max(1, int(img.height * scale))
        img = img.resize((nw, nh), Image.Resampling.LANCZOS)
    paste_clipped(dst, img, cx - img.width / 2, cy - img.height / 2, alpha)


def ease_out(t):
    t = max(0.0, min(1.0, t))
    return 1 - (1 - t) ** 3


def ease_io(t):
    t = max(0.0, min(1.0, t))
    return 0.5 - 0.5 * math.cos(math.pi * t)


def clamp01(t):
    return max(0.0, min(1.0, t))


def window(t, a, b, fade=0.25):
    """1.0 inside [a,b] with soft edges."""
    if t < a or t > b:
        return 0.0
    return clamp01((t - a) / fade) * clamp01((b - t) / fade)


# ---------------------------------------------------------------- story data
SCENES = [
    dict(file="scene1.png", z=(1.03, 1.17), cx=(0.40, 0.56), cy=(0.50, 0.47)),
    dict(file="scene2.png", z=(1.24, 1.04), cx=(0.55, 0.50), cy=(0.44, 0.52)),
    dict(file="scene3.png", z=(1.05, 1.21), cx=(0.50, 0.51), cy=(0.62, 0.42)),
    dict(file="scene4b.png", z=(1.20, 1.05), cx=(0.53, 0.50), cy=(0.50, 0.46)),
    dict(file="scene5.png", z=(1.09, 1.22), cx=(0.47, 0.52), cy=(0.46, 0.42)),
]

NARR = [
    ("s1.mp3", "یک روز گرم، روباه زرنگی به یک چاه قدیمی رسید.",
     ["یک روز گرم،", "روباه زرنگی به یک چاه قدیمی رسید."]),
    ("s2.mp3", "یک قدم اشتباه… و افتاد ته چاه!",
     ["یک قدم اشتباه…", "و افتاد ته چاه!"]),
    ("s3.mp3", "به جای ناله، فکری کرد و گفت: اینجا بهشت است!",
     ["به جای ناله، فکری کرد", "و گفت: اینجا بهشت است!"]),
    ("s4.mp3", "بز ساده‌لوحی حرفش را باور کرد و پرید داخل.",
     ["بز ساده‌لوحی حرفش را باور کرد", "و پرید داخل."]),
    ("s5.mp3", "روباه از پشت بز بالا رفت و بیرون آمد. درس؟ زرنگی بدون فریب.",
     ["روباه از پشت بز بالا رفت و بیرون آمد.", "درس؟ زرنگی بدون فریب."]),
]

INTRO = 1.30
VOICE_OFFSET = 0.10
GAPS = [0.55, 0.45, 0.60, 0.50, 0.0]


# ---------------------------------------------------------------- audio
def ff_dur(path):
    p = subprocess.run([FF, "-i", path], capture_output=True, text=True)
    txt = (p.stderr or "") + (p.stdout or "")
    import re

    m = re.search(r"Duration:\s*(\d+):(\d+):(\d+\.\d+)", txt)
    if not m:
        raise RuntimeError("cannot read duration: " + path)
    return int(m.group(1)) * 3600 + int(m.group(2)) * 60 + float(m.group(3))


def ff_decode(path):
    p = subprocess.run(
        [FF, "-v", "quiet", "-i", path, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"],
        capture_output=True,
    )
    return np.frombuffer(p.stdout, dtype=np.float32).astype(np.float64)


def build_timeline():
    durs = [ff_dur(os.path.join(VOICE, n[0])) for n in NARR]
    cuts = [0.0]
    starts = []
    t = INTRO
    for i, d in enumerate(durs):
        starts.append(t + VOICE_OFFSET)
        t = t + VOICE_OFFSET + d + GAPS[i]
        cuts.append(t)
    outro = t
    if outro > DUR - 1.6:
        raise SystemExit("narration too long: outro at %.2fs" % outro)
    cuts[-1] = DUR
    return durs, starts, cuts, outro


def synth_score(cuts):
    n = int(DUR * SR)
    t = np.arange(n) / SR
    music = np.zeros(n)

    chords = [
        [220.00, 261.63, 329.63],   # Am
        [174.61, 220.00, 261.63],   # F
        [196.00, 246.94, 293.66],   # G
        [261.63, 329.63, 392.00],   # C
    ]
    seg = DUR / len(chords)
    for i, ch in enumerate(chords):
        a = i * seg
        b = a + seg + 1.6
        m = (t >= a) & (t < b)
        tt = t[m] - a
        env = np.minimum(1.0, tt / 1.4) * np.minimum(1.0, np.maximum(0.0, (b - a - tt) / 1.8))
        env = np.clip(env, 0, 1) ** 1.4
        tone = np.zeros_like(tt)
        for k, f in enumerate(ch):
            for h, amp in ((1, 0.5), (2, 0.18), (3, 0.08)):
                tone += amp * np.sin(2 * np.pi * f * h * tt + 0.7 * h + k)
            tone += 0.10 * np.sin(2 * np.pi * f * 0.998 * tt + k)
        tone += 0.28 * np.sin(2 * np.pi * (ch[0] / 2) * tt)
        lfo = 0.86 + 0.14 * np.sin(2 * np.pi * 0.27 * tt + i)
        music[m] += tone * env * lfo

    # soft one-pole low-pass for a warm pad
    alpha = 1 - math.exp(-2 * math.pi * 1100 / SR)
    lp = np.zeros(n)
    acc = 0.0
    for i in range(0, n, 1):
        acc += alpha * (music[i] - acc)
        lp[i] = acc
    music = lp

    # bells at each cut
    penta = [523.25, 587.33, 659.25, 783.99, 880.00]
    rng = random.Random(7)
    for i, c in enumerate(cuts[:-1]):
        f0 = penta[i % len(penta)]
        s = int(c * SR)
        ln = int(1.8 * SR)
        if s + ln > n:
            ln = n - s
        tt = np.arange(ln) / SR
        env = np.exp(-tt * 2.6) * np.minimum(1, tt / 0.012)
        music[s:s + ln] += 0.10 * env * (
            np.sin(2 * np.pi * f0 * tt) + 0.35 * np.sin(2 * np.pi * f0 * 2.01 * tt)
        )
        # airy whoosh on the cut
        wn = int(0.5 * SR)
        nt = np.arange(wn) / SR
        noise = np.array([rng.uniform(-1, 1) for _ in range(wn)])
        hp = np.diff(np.concatenate([[0.0], noise]))
        wenv = np.exp(-nt * 6.0) * np.minimum(1, nt / 0.03)
        music[s:s + wn] += 0.05 * hp * wenv

    peak = np.max(np.abs(music)) + 1e-9
    return music / peak


def build_audio(starts, cuts, outro):
    n = int(DUR * SR)
    voice = np.zeros(n)
    for (name, txt, subs), st in zip(NARR, starts):
        sig = ff_decode(os.path.join(VOICE, name))
        sig = sig / (np.max(np.abs(sig)) + 1e-9) * 0.92
        s = int(st * SR)
        e = min(n, s + len(sig))
        voice[s:e] += sig[: e - s]

    score = synth_score(cuts) * 0.30
    # duck the score lightly under speech
    env = np.ones(n)
    a = 1 - math.exp(-1.0 / (0.15 * SR))
    b = 1 - math.exp(-1.0 / (0.60 * SR))
    duck = np.zeros(n)
    acc = 0.0
    vmax = np.max(np.abs(voice)) + 1e-9
    for i in range(n):
        target = 1.0 if abs(voice[i]) > 0.02 * vmax else 0.0
        acc += (a if target > acc else b) * (target - acc)
        duck[i] = acc
    env = 1.0 - 0.45 * duck

    mix = voice + score * env
    mix = np.tanh(mix * 1.15) * 0.92
    # global fades
    fi = int(0.35 * SR)
    fo = int(0.7 * SR)
    mix[:fi] *= np.linspace(0, 1, fi)
    mix[-fo:] *= np.linspace(1, 0, fo)
    mix = mix / (np.max(np.abs(mix)) + 1e-9) * 0.95

    path = os.path.join(OUT, "score.wav")
    pcm = (np.stack([mix, mix * 0.995], axis=1) * 32767).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    return path


# ---------------------------------------------------------------- art assets
def art_path(name):
    """prefer the full-res PNG in raw/, fall back to the archived JPEG in art/"""
    stem = os.path.splitext(name)[0]
    for cand in (os.path.join(RAW, stem + ".png"), os.path.join(BASE, "art", stem + ".jpg")):
        if os.path.exists(cand):
            return cand
    raise FileNotFoundError(name)


def load_scene(path, inset=0.02):
    im = Image.open(path).convert("RGB")
    w, h = im.size
    dx, dy = int(w * inset), int(h * inset)
    im = im.crop((dx, dy, w - dx, h - dy))
    # cover-crop to 16:9
    tw, th = 16, 9
    ar = w / h
    if ar > tw / th:
        nw = int(im.height * tw / th)
        x0 = (im.width - nw) // 2
        im = im.crop((x0, 0, x0 + nw, im.height))
    else:
        nh = int(im.width * th / tw)
        y0 = (im.height - nh) // 2
        im = im.crop((0, y0, im.width, y0 + nh))
    return im.resize((int(W * 1.3), int(H * 1.3)), Image.Resampling.LANCZOS)


def make_vignette(strength=105):
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    cx, cy = W / 2, H / 2
    r = np.sqrt(((x - cx) / (W * 0.60)) ** 2 + ((y - cy) / (H * 0.60)) ** 2)
    a = np.clip((r - 0.62) / 0.95, 0, 1) ** 1.5
    arr = np.zeros((H, W, 4), np.uint8)
    arr[..., 3] = (a * strength).astype(np.uint8)
    return Image.fromarray(arr, "RGBA")


def make_grains(count=8):
    out = []
    for s in range(count):
        rng = np.random.default_rng(100 + s)
        n = rng.normal(128, 30, (H // 2, W // 2)).clip(0, 255).astype(np.uint8)
        n = np.array(Image.fromarray(n).resize((W, H), Image.Resampling.BILINEAR))
        arr = np.zeros((H, W, 4), np.uint8)
        arr[..., :3] = n[..., None]
        arr[..., 3] = 9
        out.append(Image.fromarray(arr, "RGBA"))
    return out


def make_sweep():
    band = Image.new("RGBA", (700, 2600), (0, 0, 0, 0))
    a = np.zeros((2600, 700, 4), np.uint8)
    xs = np.linspace(-1, 1, 700)
    prof = np.exp(-(xs ** 2) * 5.5)
    a[..., :3] = 255
    a[..., 3] = (np.tile(prof, (2600, 1)) * 46).astype(np.uint8)
    band = Image.fromarray(a, "RGBA").rotate(16, expand=True, resample=Image.Resampling.BICUBIC)
    return band


def make_glow_dot(size=64, color=(255, 226, 180)):
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    c = (size - 1) / 2
    r = np.sqrt((x - c) ** 2 + (y - c) ** 2) / (size / 2)
    a = np.clip(1 - r, 0, 1) ** 2.6
    arr = np.zeros((size, size, 4), np.uint8)
    arr[..., 0], arr[..., 1], arr[..., 2] = color
    arr[..., 3] = (a * 220).astype(np.uint8)
    return Image.fromarray(arr, "RGBA")


def darken(img, amount):
    """amount 0..1 black overlay."""
    if amount <= 0:
        return img
    ov = Image.new("RGBA", img.size, (12, 9, 7, int(255 * amount)))
    base = img.convert("RGBA")
    base.alpha_composite(ov)
    return base


# ---------------------------------------------------------------- typography
class Type:
    def __init__(self):
        self.title = with_glow(
            text_img("روباه زرنگ", "Black", 150, CREAM, pad=34), 26, (255, 150, 46), 0.85
        )
        self.title_sub = text_img("یک قصهٔ کوتاه", "Medium", 46, (255, 198, 128, 255))
        self.badge = text_img("قصه‌های کوتاه", "Medium", 30, (255, 246, 230, 225), pad=6)
        self.bubble = text_img("اینجا بهشت است!", "Bold", 62, INK, pad=40)
        self.qmark = with_glow(text_img("؟", "Black", 130, CREAM), 18, (255, 150, 46), 0.7)
        self.outro1 = with_shadow(
            text_img("زرنگی خوب است…", "Bold", 92, CREAM), 20, (0, 10), (0, 0, 0), 0.6
        )[0]
        self.outro2 = with_shadow(
            text_img("اگر فریب نباشد.", "Bold", 92, (255, 196, 120, 255)), 20, (0, 10), (0, 0, 0), 0.6
        )[0]
        self.theend = text_img("پایان", "Medium", 40, (255, 255, 255, 185))
        self.subs = []
        for _, _, chunks in NARR:
            row = []
            for c in chunks:
                row.append(
                    with_shadow(text_img(c, "SemiBold", 46, (255, 252, 245, 255), pad=16), 10, (0, 6), (0, 0, 0), 0.5)[0]
                )
            self.subs.append(row)


def draw_bubble(ov, cx, cy, scale, alpha, timg):
    bw, bh = timg.width + 26, timg.height + 18
    pad = 60
    b = Image.new("RGBA", (bw + pad * 2, bh + pad * 2 + 46), (0, 0, 0, 0))
    d = ImageDraw.Draw(b)
    d.rounded_rectangle(
        [pad, pad, pad + bw, pad + bh], radius=44,
        fill=(255, 246, 227, 243), outline=(236, 158, 74, 235), width=5,
    )
    # tail pointing down
    tx, ty = bw * 0.60 + pad, pad + bh
    d.polygon([(tx - 26, ty - 6), (tx + 26, ty - 6), (tx + 4, ty + 52)], fill=(255, 246, 227, 243))
    b.alpha_composite(timg, (pad + 13, pad + 9))
    put_scaled(ov, b, cx, cy, scale, alpha)


# ---------------------------------------------------------------- frame build
class Renderer:
    def __init__(self):
        self.scenes = [load_scene(art_path(s["file"])) for s in SCENES]
        self.vignette = make_vignette()
        self.grains = make_grains()
        self.sweep = make_sweep()
        self.dot = make_glow_dot()
        self.type = Type()
        self.durs, self.starts, self.cuts, self.outro = build_timeline()
        rng = random.Random(11)
        self.particles = [
            dict(x=rng.uniform(0, W), y=rng.uniform(0, H), r=rng.uniform(0.25, 1.0),
                 vx=rng.uniform(-14, 14), vy=rng.uniform(-26, -6),
                 ph=rng.uniform(0, 6.28), sw=rng.uniform(0.7, 2.2))
            for _ in range(52)
        ]
        # subtitle windows
        self.sub_windows = []
        for i, (_, _, chunks) in enumerate(NARR):
            a = self.starts[i]
            d = self.durs[i]
            total = sum(len(c) for c in chunks)
            t = a
            for c in chunks:
                ln = d * len(c) / total
                self.sub_windows.append((t, t + ln, i, chunks.index(c)))
                t += ln
        print("timeline:", " ".join("%.2f" % c for c in self.cuts), "outro %.2f" % self.outro)

    # -- camera ---------------------------------------------------------
    def scene_index(self, t):
        for i in range(len(SCENES)):
            if t < self.cuts[i + 1]:
                return i
        return len(SCENES) - 1

    def bg(self, t):
        i = self.scene_index(t)
        s = SCENES[i]
        a, b = self.cuts[i], self.cuts[i + 1]
        p = clamp01((t - a) / max(0.001, b - a))
        pe = ease_io(p)
        z = s["z"][0] + (s["z"][1] - s["z"][0]) * pe
        cx = s["cx"][0] + (s["cx"][1] - s["cx"][0]) * pe
        cy = s["cy"][0] + (s["cy"][1] - s["cy"][0]) * pe
        # punch-in on cut
        dt = t - a
        if dt < 0.45:
            z *= 1 + 0.055 * (1 - ease_out(dt / 0.45)) ** 2
        # shake on the fall
        sx = sy = 0.0
        if i == 1 and dt < 0.6:
            k = (1 - dt / 0.6) ** 2
            sx = 9 * math.sin(dt * 95) * k
            sy = 7 * math.cos(dt * 77) * k
        src = self.scenes[i]
        cw, ch = src.width / z, src.height / z
        x0 = clamp01(cx) * src.width - cw / 2 + sx
        y0 = clamp01(cy) * src.height - ch / 2 + sy
        x0 = max(0, min(src.width - cw, x0))
        y0 = max(0, min(src.height - ch, y0))
        crop = src.crop((int(x0), int(y0), int(x0 + cw), int(y0 + ch)))
        return crop.resize((W, H), Image.Resampling.BICUBIC), i, dt

    # -- overlays -------------------------------------------------------
    def dust(self, ov, t, scene_i):
        darkness = scene_i == 1
        for p in self.particles:
            x = (p["x"] + p["vx"] * t + 24 * math.sin(t * p["sw"] + p["ph"])) % (W + 80) - 40
            y = (p["y"] + p["vy"] * t) % (H + 80) - 40
            r = p["r"] * (1.0 if not darkness else 1.5)
            sz = int(64 * r)
            if sz < 6:
                continue
            sprite = self.dot if sz == 64 else self.dot.resize((sz, sz), Image.Resampling.BILINEAR)
            tw = 0.35 + 0.35 * math.sin(t * 1.7 + p["ph"])
            paste_clipped(ov, sprite, x, y, alpha=max(0.0, tw))

    def light_sweeps(self, ov, t):
        for k in range(int(DUR // 6.5) + 1):
            st = 1.2 + k * 6.5
            if st <= t <= st + 2.2:
                p = (t - st) / 2.2
                x = -self.sweep.width + p * (W + self.sweep.width * 1.4)
                paste_clipped(ov, self.sweep, x, -self.sweep.height * 0.25)

    def progress(self, ov, t):
        y = H - 16
        d = ImageDraw.Draw(ov)
        d.rectangle([0, y - 4, W, y + 10], fill=(0, 0, 0, 90))
        pw = int(W * clamp01(t / DUR))
        d.rectangle([0, y - 2, pw, y + 4], fill=(255, 178, 74, 235))
        d.ellipse([pw - 7, y - 7, pw + 9, y + 9], fill=(255, 226, 176, 250))

    def subtitles(self, ov, t):
        for a, b, i, j in self.sub_windows:
            if 13.3 <= a <= 16.1:   # the speech bubble carries this line
                continue
            al = window(t, a, b, 0.12) * clamp01((self.outro - 0.10 - t) / 0.22)
            if al <= 0.01:
                continue
            img = self.type.subs[i][j]
            rise = 14 * (1 - ease_out((t - a) / 0.25))
            cy = H - 128 + rise
            box = Image.new("RGBA", (img.width + 26, img.height + 8), (0, 0, 0, 0))
            d = ImageDraw.Draw(box)
            d.rounded_rectangle([0, 0, box.width - 1, box.height - 1], radius=box.height // 2,
                                fill=(24, 17, 12, 165))
            box.alpha_composite(img, (13, 4))
            put_scaled(ov, box, W / 2, cy, 1.0, al)

    def intro_title(self, ov, t):
        if t > INTRO + 0.55:
            return
        p = clamp01(t / 0.42)
        s = 0.86 + 0.14 * ease_out(p) + 0.04 * math.sin(math.pi * clamp01((t - 0.3) / 0.5)) * (t > 0.3)
        # gentle overshoot pop
        if 0.30 < t < 0.55:
            s = 1.0 + 0.05 * math.sin(math.pi * (t - 0.30) / 0.25)
        al = clamp01(t / 0.28) * clamp01((INTRO + 0.45 - t) / 0.35)
        if al <= 0.01:
            return
        put_scaled(ov, self.type.title, W / 2, H / 2 - 40, s, al)
        sub_al = window(t, 0.55, INTRO + 0.42, 0.3)
        put_scaled(ov, self.type.title_sub, W / 2, H / 2 + 128, 1.0, sub_al * 0.95)
        # underline sweep
        wp = ease_out((t - 0.55) / 0.8) if t > 0.55 else 0.0
        if wp > 0.01:
            d = ImageDraw.Draw(ov)
            half = 250 * wp
            d.rounded_rectangle([W / 2 - half, H / 2 + 66, W / 2 + half, H / 2 + 71], radius=3,
                                fill=(255, 176, 78, int(200 * sub_al)))

    def scene_graphics(self, ov, t):
        # speech bubble inside the well
        if 14.15 < t < 16.48:
            p = clamp01((t - 14.15) / 0.26)
            s = (0.55 + 0.45 * ease_out(p)) * 0.92
            if 14.41 < t < 14.62:
                s = 0.92 + 0.04 * math.sin(math.pi * (t - 14.41) / 0.21)
            al = clamp01((t - 14.15) / 0.13) * clamp01((16.45 - t) / 0.28)
            draw_bubble(ov, W * 0.5, 292, s, al, self.type.bubble)
        # goat question mark
        if 17.6 < t < 20.6:
            p = clamp01((t - 17.6) / 0.3)
            s = 0.5 + 0.5 * ease_out(p) + (0.06 if 17.9 < t < 18.15 else 0.0)
            al = clamp01((t - 17.6) / 0.12) * clamp01((20.55 - t) / 0.3)
            bob = 8 * math.sin((t - 17.6) * 3.2)
            put_scaled(ov, self.type.qmark, W * 0.70, 300 + bob, s, al * 0.95)

    def outro_card(self, ov, t):
        if t < self.outro:
            return
        p = t - self.outro
        # darkening veil
        vel = Image.new("RGBA", (W, H), (10, 7, 5, int(190 * clamp01(p / 0.55))))
        ov.alpha_composite(vel)
        a1 = clamp01((p - 0.18) / 0.45)
        a2 = clamp01((p - 0.75) / 0.45)
        a3 = clamp01((p - 1.35) / 0.45)
        put_scaled(ov, self.type.outro1, W / 2, 372 - 18 * (1 - ease_out(a1)), 1.0, a1)
        put_scaled(ov, self.type.outro2, W / 2, 548 - 18 * (1 - ease_out(a2)), 1.0, a2)
        if a3 > 0.01:
            d = ImageDraw.Draw(ov)
            half = 150 * ease_out(a3)
            d.rounded_rectangle([W / 2 - half, 664, W / 2 + half, 668], radius=2,
                                fill=(255, 176, 78, int(200 * a3)))
            put_scaled(ov, self.type.theend, W / 2, 742, 1.0, a3 * 0.9)

    def badge(self, ov, t, scene_i):
        al = window(t, 0.2, 5.6, 0.5) * 0.8 + window(t, 22.0, self.outro - 0.2, 0.5) * 0.6
        if al > 0.02:
            t_img = self.type.badge
            pill = Image.new("RGBA", (t_img.width + 40, t_img.height + 20), (0, 0, 0, 0))
            pd = ImageDraw.Draw(pill)
            pd.rounded_rectangle([0, 0, pill.width - 1, pill.height - 1],
                                 radius=pill.height // 2, fill=(22, 16, 12, 120))
            pill.alpha_composite(t_img, (20, 10))
            paste_clipped(ov, pill, 46, 44, min(1.0, al))

    # -- one frame ------------------------------------------------------
    def frame(self, idx):
        t = idx / FPS
        base, scene_i, dt = self.bg(t)
        base = base.convert("RGBA")

        ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        self.light_sweeps(ov, t)
        self.dust(ov, t, scene_i)
        self.scene_graphics(ov, t)
        self.intro_title(ov, t)
        self.badge(ov, t, scene_i)
        self.subtitles(ov, t)
        self.outro_card(ov, t)
        # snappy cut flash
        for c in self.cuts[1:-1]:
            dt = t - c
            if 0 <= dt < 0.14:
                fa = int(70 * (1 - dt / 0.14) ** 2)
                if fa > 0:
                    ov.alpha_composite(Image.new("RGBA", (W, H), (255, 232, 196, fa)))
        self.progress(ov, t)

        base.alpha_composite(ov)
        base.alpha_composite(self.vignette)
        base.alpha_composite(self.grains[idx % len(self.grains)])

        # global fades
        fade = min(1.0, t / 0.30, (DUR - t) / 0.55)
        if fade < 1.0:
            base = darken(base, 1 - clamp01(fade))
        return base.convert("RGB")

    def run(self):
        audio = build_audio(self.starts, self.cuts, self.outro)
        out = os.path.join(OUT, "robah-zarang-30s.mp4")
        cmd = [
            FF, "-y", "-v", "error",
            "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "%dx%d" % (W, H), "-r", str(FPS), "-i", "-",
            "-i", audio,
            "-c:v", "libx264", "-preset", "medium", "-crf", "19",
            "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.1",
            "-c:a", "aac", "-b:a", "192k", "-ar", str(SR),
            "-movflags", "+faststart", "-shortest", out,
        ]
        proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
        for i in range(NF):
            proc.stdin.write(self.frame(i).tobytes())
            if i % 60 == 0:
                print("  frame %d/%d" % (i, NF), flush=True)
        proc.stdin.close()
        if proc.wait() != 0:
            raise SystemExit("ffmpeg failed")
        print("wrote", out)
        return out


def preview(times):
    os.makedirs(PREVIEW, exist_ok=True)
    r = Renderer()
    for t in times:
        im = r.frame(int(round(t * FPS)))
        p = os.path.join(PREVIEW, "t%05.2f.png" % t)
        im.save(p)
        print(p)


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "preview":
        preview([float(x) for x in sys.argv[2:]] or [0.8, 3.0, 8.0, 14.0, 19.0, 23.0, 28.5])
    else:
        Renderer().run()
