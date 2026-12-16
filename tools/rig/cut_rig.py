#!/usr/bin/env python3
"""Cut the pixel LUNA sprite into the preview's rig layers and verify the cut.

WHY THIS EXISTS
    `dynova-preview.html` composes LUNA from 12 layer PNGs it loads from `./assets/`
    (see `pl` in the preview). Those files are not in this repository, so the preview's
    stage draws the arch and pedestal with nobody standing in them. This script cuts the
    user-confirmed pixel LUNA (`pixel_companion.png`, 364x1200) into layers that match the
    preview's canvas, joints and draw order, so the preview can animate her.

HONEST LIMIT
    The layers written here are OUR cut of a flat sprite (region + colour split), not the
    original artist's layered rig. Seams can show under large rotations; the preview's own
    choreography amplitudes are small (sub-degree torso/leg, single-digit ear degrees).

GEOMETRY (from the preview)
    canvas 396 x 1232 (`Ut`, `zt`)
    joints: neck (192,312), earBase (178,170), hip (176,666), heel (192,1212)
    Our sprite's feet bottom-centre is ~(182,1199); translating the sprite by (+10, +13)
    puts the heel on the preview's (192,1212).

DRAW ORDER (preview `U0` / `fl`)
    legs -> [rot at hip: head-rot group (ears, hair), torso, head (+ accessories)]
    So the torso paints OVER the back hair, and the head (face + fringe) paints last,
    over the face. Layers are cut by anatomy accordingly:

      ears   the two bunny ears (rotate at earBase)
      hair   the back hair: side hair outside the face/arms, and the long strands that
             end beside the arms; it is skewed and painted before the torso
      legs   both legs from the hip crease down, with stockings and heels
      torso  corset, both arms, hands, cuffs, shoulders, collar and bow, and the hair
             strands that fall in front of the chest (they stay glued to the body)
      head   face, fringe and the hair framing the face above the shoulders, minus ears
"""
from __future__ import annotations

import os
import sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
SPRITE = os.path.join(
    REPO, 'DYNOVA/dynova/presentation/src/main/res/drawable-nodpi/pixel_companion.png'
)
ASSETS = os.path.join(REPO, 'assets')
ANDROID_RES = os.path.join(
    REPO, 'DYNOVA/dynova/presentation/src/main/res/drawable-nodpi'
)

CANVAS_W, CANVAS_H = 396, 1232
OFFSET_X, OFFSET_Y = 10, 13

HEAD_BAND = (100, 265)     # central column that holds the face/fringe/neck above shoulders
HEAD_BOTTOM = 300          # below this the head group gives way to collar/shoulders/torso
HIP_CREASE = 648           # legs start (top of the stockings)
LEFT_HAND = (0, 62, 706)   # x0, x1, max y of the left hand (hangs beside the thigh)
RIGHT_HAND = (285, 364, 712)


def lum(c):
    return 0.3 * c[0] + 0.6 * c[1] + 0.1 * c[2]


def is_skin(c):
    r, g, b, a = c
    return a > 0 and r > 195 and g > 125 and b > 90 and r > g > b and (r - b) > 25


def is_red(c):
    r, g, b, a = c
    return a > 0 and r > 85 and r > g + 40 and r > b + 20


def is_white(c):
    r, g, b, a = c
    return a > 0 and min(r, g, b) > 165


def in_right_ear(sx, sy):
    if sy > 152 or sx < 180 or sx > 260:
        return False
    t = (148 - sy) / 144.0
    cx = 202 + t * 34
    half = 17 + t * 4
    return cx - half <= sx <= cx + half


def in_left_ear(sx, sy):
    if sx < 0 or sx > 136 or sy < 76 or sy > 150:
        return False
    t = sx / 124.0
    cy = 128 - (1 - t) * 16
    half = 5 + t * 15
    return cy - half <= sy <= cy + half


def in_ears(sx, sy):
    return in_right_ear(sx, sy) or in_left_ear(sx, sy)


def is_cuff(c, sx, sy):
    """The white wrist cuffs sit beside the hips; they move with the arms (torso)."""
    if not is_white(c) or sy < 560:
        return False
    return (sx < 70) or (sx > 265 and sy < 650)


def classify(sx, sy, c):
    """Assign one visible sprite pixel to a preview rig layer."""
    if in_ears(sx, sy):
        return 'ears'
    outer = sx < HEAD_BAND[0] or sx > HEAD_BAND[1]

    # Above the shoulders: central column = face/fringe/hair framing the face (head);
    # outside it = back hair, unless a shoulder/arm/cuff peeks through.
    if sy < HEAD_BOTTOM:
        if not outer:
            return 'head'
        if is_skin(c) or is_red(c) or is_cuff(c, sx, sy):
            return 'torso'
        return 'hair'

    # Shoulder-to-hip band: arms and body are the torso; side hair stays in the hair layer
    # until the strands end beside the arms (around y=620). Hair over the chest (inside the
    # head band) is front hair and belongs to the torso so it follows the body.
    if sy < HIP_CREASE:
        if is_skin(c) or is_red(c) or is_cuff(c, sx, sy):
            return 'torso'
        if outer and sy < 620:
            return 'hair'
        return 'torso'

    # Below the hip crease: hands hang in front of the thighs and stay with the torso.
    if sy <= LEFT_HAND[2] and LEFT_HAND[0] <= sx <= LEFT_HAND[1]:
        return 'torso'
    if sy <= RIGHT_HAND[2] and RIGHT_HAND[0] <= sx <= RIGHT_HAND[1]:
        return 'torso'
    return 'legs'


def build():
    src = Image.open(SPRITE).convert('RGBA')
    w, h = src.size
    spx = src.load()

    names = ['ears', 'hair', 'legs', 'torso', 'head']
    out = {n: Image.new('RGBA', (CANVAS_W, CANVAS_H), (0, 0, 0, 0)) for n in names}
    opx = {n: out[n].load() for n in names}
    counts = {n: 0 for n in names}

    for sy in range(h):
        for sx in range(w):
            c = spx[sx, sy]
            if c[3] == 0:
                continue
            layer = classify(sx, sy, c)
            opx[layer][sx + OFFSET_X, sy + OFFSET_Y] = c
            counts[layer] += 1

    # Verify: disjoint (no pixel in two layers) and complete (no visible pixel lost).
    seen = set()
    for n in names:
        for y in range(CANVAS_H):
            for x in range(CANVAS_W):
                if opx[n][x, y][3] > 0:
                    assert (x, y) not in seen, f'pixel in two layers at {x},{y}'
                    seen.add((x, y))
    src_visible = sum(1 for y in range(h) for x in range(w) if spx[x, y][3] > 0)
    assert len(seen) == src_visible, f'lost pixels: {len(seen)} != {src_visible}'

    # Accessories -------------------------------------------------------------------------
    # acc_headset: the sprite has no headset -> an empty layer of the right size so the
    # preview's loader succeeds and draws nothing.
    acc_headset = Image.new('RGBA', (CANVAS_W, CANVAS_H), (0, 0, 0, 0))
    # acc_glints: the preview tints this layer the album accent (`source-in`) and fades it
    # in on the beat ("Beat glints (hairpins & earrings)"). Keep only bright hair speculars
    # and the red earrings.
    acc_glints = Image.new('RGBA', (CANVAS_W, CANVAS_H), (0, 0, 0, 0))
    gp = acc_glints.load()
    for sy in range(120, 290):
        for sx in range(w):
            c = spx[sx, sy]
            if c[3] == 0:
                continue
            bright = min(c[0], c[1], c[2])
            earring = is_red(c) and (
                (218 <= sx <= 245 and 232 <= sy <= 272) or (100 <= sx <= 130 and 232 <= sy <= 272)
            )
            # never take skin highlights (shoulders, chest): tinting them the album accent
            # reads as a glowing speck on the body, not as a hairpin glint
            if ((bright > 150 and sy < 250 and not is_skin(c)) or earring):
                gp[sx + OFFSET_X, sy + OFFSET_Y] = (255, 255, 255, 255)

    return out, acc_headset, acc_glints, counts, src_visible


def save_all(out, acc_headset, acc_glints):
    os.makedirs(ASSETS, exist_ok=True)
    mapping = {
        'ears': 'dynova_pixel_rig_ears.png',
        'hair': 'dynova_pixel_rig_hair.png',
        'legs': 'dynova_pixel_rig_legs.png',
        'torso': 'dynova_pixel_rig_torso.png',
        'head': 'dynova_pixel_rig_head.png',
    }
    for n, f in mapping.items():
        out[n].save(os.path.join(ASSETS, f), optimize=True)
    # Expressions: the flat sprite has one face; every expression layer is the same head so
    # the preview's 75 ms cross-fade stays stable instead of flashing a missing image.
    for expr in ('blink', 'wink', 'hype', 'focus', 'chill'):
        out['head'].save(os.path.join(ASSETS, f'dynova_pixel_rig_head_{expr}.png'), optimize=True)
    acc_headset.save(os.path.join(ASSETS, 'dynova_pixel_acc_headset.png'), optimize=True)
    acc_glints.save(os.path.join(ASSETS, 'dynova_pixel_acc_glints.png'), optimize=True)

    os.makedirs(ANDROID_RES, exist_ok=True)
    for n in mapping:
        out[n].save(os.path.join(ANDROID_RES, f'luna_rig_{n}.png'), optimize=True)
    acc_glints.save(os.path.join(ANDROID_RES, 'luna_rig_glints.png'), optimize=True)
    print('wrote 12 preview layers to', ASSETS)
    print('wrote 6 android layers (5 body + glints) to', ANDROID_RES)


if __name__ == '__main__':
    layers, headset, glints, counts, visible = build()
    print('visible', visible, ' '.join(f'{k}={v}' for k, v in counts.items()))
    if '--dry' not in sys.argv:
        save_all(layers, headset, glints)
