#!/usr/bin/env python3
"""Draws the sprite sheets of the tide cistern's enemies (16x16 frames in one row).
Usage: make_sprites.py OUTPUT_DIR [PREVIEW.png]"""
import sys
from PIL import Image, ImageDraw

SIZE = 16

def frame():
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img)

def px(d, points, color):
    for p in points:
        d.point(p, fill=color)

# --- tide crab: a low, broad shell overgrown with barnacles, one big claw
C_OUT, C_SHELL, C_LIGHT, C_BARN, C_EYE = "#16323c", "#2f7f8c", "#5fb7b4", "#d9d2b0", "#f4e04d"

def crab(dy=0, legs=0, claw=0, squash=0):
    img, d = frame()
    top = 6 + dy + squash
    bottom = 12 + dy
    # legs
    for i, x in enumerate((3, 5, 10, 12)):
        off = legs if i % 2 == 0 else -legs
        d.line((x, bottom, x + (-1 if x < 8 else 1), min(15, 14 + off)), fill=C_OUT)
    # shell
    d.ellipse((2, top, 13, bottom + 1), fill=C_OUT)
    d.ellipse((3, top + 1, 12, bottom), fill=C_SHELL)
    d.line((5, top + 1, 10, top + 1), fill=C_LIGHT)
    px(d, [(5, top + 3), (9, top + 2), (11, top + 4), (7, top + 4)], C_BARN)
    # eyes
    px(d, [(6, top - 1), (9, top - 1)], C_EYE)
    px(d, [(6, top), (9, top)], C_OUT)
    # claw
    cx = 14 + claw
    d.rectangle((min(cx - 2, 13), top + 1, min(cx, 15), top + 3), fill=C_OUT)
    px(d, [(min(cx, 15), top), (min(cx, 15), top + 4)], C_LIGHT)
    return img

def crab_dead(step):
    img, d = frame()
    y = 9 + step
    d.ellipse((2, y, 13, min(15, y + 5 - step)), fill=C_OUT)
    d.ellipse((3, y + 1, 12, min(15, y + 4 - step)), fill=C_SHELL)
    if step < 2:
        px(d, [(5, y + 2), (9, y + 2)], C_BARN)
    return img

CRAB = [crab(), crab(dy=1, squash=-1), crab(legs=1), crab(dy=-1, legs=-1), crab(legs=1),
        crab(claw=-2), crab(claw=1, dy=-1), crab_dead(0), crab_dead(1), crab_dead(2)]

# --- bell jelly: a floating, translucent bell with a bronze rim and a spark inside
J_RIM, J_BELL, J_LIGHT, J_TENT, J_SPARK = "#8a5a2b", (120, 190, 235, 190), (205, 240, 255, 220), (150, 205, 240, 170), "#fff36b"

def jelly(wide=0, y=0, spark=False, arcs=False):
    img, d = frame()
    t = 2 + y
    d.pieslice((3 - wide, t, 12 + wide, t + 11), 180, 360, fill=J_BELL)
    d.line((3 - wide, t + 5, 12 + wide, t + 5), fill=J_RIM)
    d.line((6, t + 1, 9, t + 1), fill=J_LIGHT)
    px(d, [(4 - wide, t + 3)], J_LIGHT)
    for i, x in enumerate((4, 6, 9, 11)):
        length = 4 + ((i + y) % 2)
        d.line((x, t + 6, x, min(15, t + 6 + length)), fill=J_TENT)
    if spark or arcs:
        px(d, [(7, t + 3), (8, t + 2), (8, t + 3), (7, t + 4)], J_SPARK)
    if arcs:
        px(d, [(1, t + 2), (0, t + 4), (2, t + 6), (14, t + 1), (15, t + 3), (13, t + 6)], J_SPARK)
    return img

def jelly_dead(step):
    img, d = frame()
    y = 8 + 2 * step
    d.ellipse((3 - step, y, 12 + step, min(15, y + 4)), fill=J_BELL)
    d.line((4, min(15, y + 2), 11, min(15, y + 2)), fill=J_RIM)
    if step == 0:
        px(d, [(7, y + 1)], J_SPARK)
    return img

JELLY = [jelly(), jelly(wide=1, y=1), jelly(spark=True), jelly(arcs=True), jelly(wide=1, arcs=True),
         jelly_dead(0), jelly_dead(1), jelly_dead(2)]

# --- pearl clam: closed it is a rough stone, open it shows a glowing pearl
K_OUT, K_SHELL, K_RIB, K_IN, K_PEARL, K_GLOW = "#2c2438", "#6d5a80", "#94809f", "#e6a8b6", "#fbf6e6", "#ffffff"

def clam_shell(d, base=13):
    d.ellipse((1, base - 5, 14, base + 2), fill=K_OUT)
    d.ellipse((2, base - 4, 13, base + 1), fill=K_SHELL)
    for x in (4, 7, 10):
        d.line((x, base - 3, x, base), fill=K_RIB)

def clam(gap=0, pearl=False, glint=False, fire=False):
    img, d = frame()
    base = 13
    if gap:
        top = base - 5 - gap
        d.rectangle((3, top + 3, 12, base - 2), fill=K_IN)
        if pearl:
            d.ellipse((6, base - 9, 9, base - 6), fill=K_PEARL)
            if glint:
                px(d, [(7, base - 9)], K_GLOW)
        d.pieslice((1, top - 4, 14, top + 5), 180, 360, fill=K_OUT)
        d.pieslice((2, top - 3, 13, top + 4), 180, 360, fill=K_SHELL)
        for x in (4, 7, 10):
            d.line((x, top - 1, x, top + 1), fill=K_RIB)
        if fire:
            px(d, [(7, base - 8), (8, base - 8), (6, base - 7), (9, base - 7)], K_GLOW)
    clam_shell(d, base)
    return img

def clam_dead(step):
    img, d = frame()
    base = 13 + step
    clam_shell(d, min(base, 14))
    if step < 2:
        d.line((2, 10 + step, 8, 13), fill=K_OUT)
        d.line((13, 9 + step, 8, 13), fill=K_OUT)
    return img

CLAM = [clam(), clam(gap=1), clam(gap=3, pearl=True), clam(gap=3, pearl=True, glint=True),
        clam(gap=4, pearl=True, fire=True), clam_dead(0), clam_dead(1), clam_dead(2)]

# --- silt shepherd: a stooped figure under a reed cloak, with a dripping crook
S_OUT, S_CLOAK, S_REED, S_FACE, S_STAFF, S_DROP = "#1c2a1e", "#4a6a3a", "#8fa35a", "#c7d6a0", "#7a5230", "#6fc3df"

def shepherd(step=0, raise_staff=0, drip=False):
    img, d = frame()
    # staff
    sx = 12
    d.line((sx, 3 - raise_staff, sx, 14), fill=S_STAFF)
    d.line((sx, 3 - raise_staff, sx + 2, 3 - raise_staff), fill=S_STAFF)
    px(d, [(sx + 2, 4 - raise_staff)], S_STAFF)
    if drip or raise_staff:
        px(d, [(sx + 2, 6 - raise_staff), (sx + 2, 8 - raise_staff)], S_DROP)
    # cloak
    d.polygon([(6, 3), (10, 3), (11, 13), (3, 13)], fill=S_OUT)
    d.polygon([(6, 4), (9, 4), (10, 12), (4, 12)], fill=S_CLOAK)
    for x, y in ((5, 9), (7, 7), (8, 10), (6, 11), (9, 8)):
        d.line((x, y, x, y + 1), fill=S_REED)
    # hood and face
    d.rectangle((6, 2, 9, 5), fill=S_OUT)
    px(d, [(7, 4), (8, 4)], S_FACE)
    # feet
    px(d, [(5 + step, 14), (8 - step, 14)], S_OUT)
    # arm to the staff
    d.line((10, 7 - raise_staff, sx - 1, 7 - raise_staff), fill=S_CLOAK)
    return img

def shepherd_dead(step):
    img, d = frame()
    y = 8 + 2 * step
    d.polygon([(3, 14), (12, 14), (10, y), (5, y)], fill=S_OUT)
    if y < 13:
        d.polygon([(4, 13), (11, 13), (9, y + 1), (6, y + 1)], fill=S_CLOAK)
    d.line((1, 15, 14, 15), fill=S_STAFF)
    return img

SHEPHERD = [shepherd(), shepherd(drip=True), shepherd(step=1), shepherd(step=-1),
            shepherd(raise_staff=2), shepherd(raise_staff=1, drip=True),
            shepherd_dead(0), shepherd_dead(1), shepherd_dead(2)]

SHEETS = {"tide_crab": CRAB, "bell_jelly": JELLY, "pearl_clam": CLAM, "silt_shepherd": SHEPHERD}

def main():
    out = sys.argv[1]
    for name, frames in SHEETS.items():
        sheet = Image.new("RGBA", (SIZE * len(frames), SIZE), (0, 0, 0, 0))
        for i, f in enumerate(frames):
            sheet.paste(f, (i * SIZE, 0))
        sheet.save(f"{out}/{name}.png")
    if len(sys.argv) > 2:
        scale = 6
        rows = len(SHEETS)
        cols = max(len(f) for f in SHEETS.values())
        prev = Image.new("RGBA", (cols * SIZE * scale, rows * SIZE * scale), "#3a4a44")
        for r, frames in enumerate(SHEETS.values()):
            for c, f in enumerate(frames):
                big = f.resize((SIZE * scale, SIZE * scale), Image.NEAREST)
                prev.paste(big, (c * SIZE * scale, r * SIZE * scale), big)
        prev.save(sys.argv[2])

main()
