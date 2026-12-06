#!/usr/bin/env python3
"""Paints the tide cistern's tileset: the layout comes from an existing sheet (the game expects every
tile at a fixed place), floors, water and wall faces are drawn anew and everything else gets a new palette.
Usage: make_tiles.py SOURCE_TILES.png OUTPUT_TILES.png OUTPUT_WATER.png OUTPUT_BLEND.png"""
import colorsys
import math
import random
import sys
from PIL import Image

T = 16

def hexc(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5))

def ramp(stops, v):
    v = max(0.0, min(1.0, v)) * (len(stops) - 1)
    i = min(int(v), len(stops) - 2)
    f = v - i
    a, b = stops[i], stops[i + 1]
    return tuple(int(a[k] + (b[k] - a[k]) * f) for k in range(3))

STONE = [hexc(c) for c in ("#070f24", "#12284a", "#1f4d70", "#3f8c9c", "#a8e8dc")]
METAL = [hexc(c) for c in ("#2a1b0e", "#6e4a1c", "#c08a30", "#f2d27a")]
CORAL = [hexc(c) for c in ("#3c0f2c", "#8c2450", "#e0546a", "#ffb09a")]
SHORE = [hexc(c) for c in ("#6d6a58", "#c9b78a", "#e8dcae", "#fbfff4")]
EMBER = [hexc(c) for c in ("#2a0f12", "#8c2c1e", "#f07a2c", "#ffd86a")]

def remap(px):
    r, g, b, a = px
    if a == 0:
        return px
    h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    deg = h * 360
    if s > 0.22 and 60 <= deg < 170:
        c = ramp(CORAL, v * 1.1)
    elif s > 0.25 and 15 <= deg < 60:
        c = ramp(METAL, v * 1.15)
    elif s > 0.35 and (deg < 15 or deg >= 330):
        c = ramp(EMBER, v)
    elif s > 0.25 and 170 <= deg < 260:
        c = (r, g, b)
    else:
        c = ramp(STONE, v)
    return c + (a,)

# --- floors: every terrace has flagstones of its own, the variants differ clearly
def flat(color):
    return Image.new("RGBA", (T, T), color + (255,))

def put(img, points, color):
    for p in points:
        img.putpixel(p, color + (255,))

def slate(seed, variant=0):
    """lowest terrace: big dark slabs, wet, with barnacles or a crack"""
    rnd = random.Random(seed)
    base, dark, light = hexc("#62766c"), hexc("#4c6058"), hexc("#74897c")
    img = flat(base)
    for x in range(T):
        put(img, [(x, 0), (x, 8)], dark)
    for y in range(1, 8):
        put(img, [(5, y)], dark)
    for y in range(9, 16):
        put(img, [(11, y)], dark)
    for _ in range(10):
        put(img, [(rnd.randrange(T), rnd.randrange(T))], light)
    if variant == 1:
        x = 3
        for y in range(9, 16):
            x += rnd.choice((-1, 0, 1))
            put(img, [(max(0, min(15, x)), y)], dark)
    if variant == 2:
        for cx, cy in ((3, 3), (8, 12), (13, 4)):
            put(img, [(cx, cy), (cx + 1, cy), (cx, cy + 1)], hexc("#b4b49a"))
    return img

def kelp(seed, variant=0):
    """middle terrace: a mat of dark green and violet weed over stone"""
    rnd = random.Random(seed)
    base = hexc("#7c8560")
    img = flat(base)
    colors = [hexc("#66774c"), hexc("#8f9a68"), hexc("#7a6a78")] if variant == 0 else [hexc("#6c7c50"), hexc("#84728a"), hexc("#5c6c48")]
    for _ in range(14):
        x, y = rnd.randrange(T), rnd.randrange(T)
        c = rnd.choice(colors)
        for i in range(rnd.randint(2, 5)):
            put(img, [(x % T, (y + i) % T)], c)
            if i % 2:
                x += rnd.choice((-1, 1))
    return img

def sand(seed, variant=0):
    """upper terrace: rippled sand, now and then a shell or a starfish"""
    rnd = random.Random(seed)
    base, ripple, grain = hexc("#c4b184"), hexc("#b1a076"), hexc("#d4c498")
    img = flat(base)
    for y in range(2, T, 5):
        phase = rnd.randrange(8)
        for x in range(T):
            put(img, [(x, (y + (1 if (x + phase) % 8 < 3 else 0)) % T)], ripple)
    for _ in range(8):
        put(img, [(rnd.randrange(T), rnd.randrange(T))], grain)
    if variant == 1:
        put(img, [(6, 6), (7, 6), (8, 6), (5, 7), (9, 7), (6, 8), (7, 8), (8, 8)], hexc("#e4dcc4"))
        put(img, [(7, 7)], hexc("#c0805a"))
    if variant == 2:
        coral = hexc("#c88070")
        put(img, [(8, 4), (8, 5), (8, 6), (8, 7), (8, 8), (4, 7), (5, 7), (6, 7), (7, 7), (9, 7), (10, 7), (11, 7), (6, 10), (7, 9), (9, 9), (10, 10)], coral)
    return img

def mosaic(seed, ornate=True):
    """gallery and paths: pale slabs, the ornate ones with an inlay"""
    base, joint, gold, red = hexc("#d2c4a2"), hexc("#b6a688"), hexc("#b89c5c"), hexc("#a87868")
    img = flat(base)
    for i in range(T):
        put(img, [(i, 0), (0, i)], joint)
    if ornate:
        for i in range(4):
            put(img, [(7 - i, 4 + i), (8 + i, 4 + i), (7 - i, 11 - i), (8 + i, 11 - i)], gold)
        put(img, [(7, 7), (8, 7), (7, 8), (8, 8)], red)
    else:
        put(img, [(3, 3), (12, 3), (3, 12), (12, 12)], joint)
    return img

def coral_tile(seed):
    rnd = random.Random(seed)
    img = sand(seed + 100)
    for base in (3, 8, 12):
        h = rnd.randint(4, 8)
        x = base + rnd.randint(-1, 1)
        for i in range(h):
            y = 14 - i
            x2 = x + (1 if i % 3 == 2 else 0) * rnd.choice((-1, 1))
            img.putpixel((max(0, min(15, x2)), y), ramp(CORAL, 0.4 + i / (2 * h)) + (255,))
            if i > 1 and i % 2 == 0:
                img.putpixel((max(0, min(15, x2 + rnd.choice((-1, 1)))), y), ramp(CORAL, 0.7) + (255,))
    return img

# --- wall faces: large blocks with a bronze band and verdigris running down
def wall_value(x, y):
    tile_y = y % T
    tile_x = x % T
    if tile_y in (3, 4):
        return None  # band, see below
    if tile_y in (0, 8):
        return 0.28
    offset = 0 if tile_y < 8 else 8
    if (tile_x + offset) % 16 == 0:
        return 0.28
    return 0.55 - 0.012 * tile_y

def repaint_wall_cell(sheet, cx, cy):
    for y in range(T):
        for x in range(T):
            px = sheet.getpixel((cx * T + x, cy * T + y))
            r, g, b, a = px
            if a == 0:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            # bright rims and dark gaps keep their shape, they tell the walls apart
            if s > 0.3 or v > 0.72 or v < 0.16:
                continue
            w = wall_value(x, y)
            if w is None:
                c = ramp(METAL, 0.62 if y % T == 3 else 0.38)
            else:
                c = ramp(STONE, w)
                if (x * 7 + (y // 3) * 3) % 23 == 0 and y % T > 4:
                    c = hexc("#58c8a4")
            sheet.putpixel((cx * T + x, cy * T + y), c + (a,))

# --- soft borders: for each floor and each combination of sides (1 up, 2 right, 4 down, 8 left) a tile
# which fades out from those sides into the neighbour. Ordered dithering, so it stays pixel art.
BAYER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]
FADE = 8

def blend():
    sources = [slate(40), kelp(41), sand(42), mosaic(43, False)]
    sheet = Image.new("RGBA", (T * 16, T * len(sources)), (0, 0, 0, 0))
    for row, source in enumerate(sources):
        for mask in range(1, 16):
            for y in range(T):
                for x in range(T):
                    dist = []
                    if mask & 1: dist.append(y)
                    if mask & 2: dist.append(T - 1 - x)
                    if mask & 4: dist.append(T - 1 - y)
                    if mask & 8: dist.append(x)
                    cover = 1 - min(dist) / FADE
                    if cover > (BAYER[y % 4][x % 4] + 0.5) / 16:
                        sheet.putpixel((mask * T + x, row * T + y), source.getpixel((x, y)))
    return sheet

def water():
    img = Image.new("RGBA", (32, 32))
    deep, mid, light = hexc("#0f8ea8"), hexc("#1cb6c0"), hexc("#8ff0e0")
    for y in range(32):
        for x in range(32):
            w = math.sin((x + 4 * math.sin(y / 32 * 2 * math.pi)) / 32 * 4 * math.pi) \
                + math.sin(y / 32 * 6 * math.pi + math.sin(x / 32 * 2 * math.pi) * 2)
            c = light if w > 1.45 else mid if w > 0.1 else deep
            img.putpixel((x, y), c + (255,))
    return img

def main():
    src, out_tiles, out_water, out_blend = sys.argv[1:5]
    sheet = Image.open(src).convert("RGBA")
    for y in range(sheet.height):
        for x in range(sheet.width):
            row = y // T
            px = sheet.getpixel((x, y))
            if row == 2 and px[3]:
                # the edges around water: the shore instead of a stone rim
                r, g, b, a = px
                _, _, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
                sheet.putpixel((x, y), ramp(SHORE, v * 1.15) + (a,))
            else:
                sheet.putpixel((x, y), remap(px))

    # floors: the second column group holds the alternatives of the same tiles
    sheet.paste(sand(1), (0 * T, 0))
    sheet.paste(sand(2, 1), (6 * T, 0))
    sheet.paste(sand(3, 2), (12 * T, 0))
    sheet.paste(slate(4), (1 * T, 0))
    sheet.paste(slate(5, 2), (7 * T, 0))
    sheet.paste(coral_tile(6), (2 * T, 0))
    sheet.paste(coral_tile(7), (8 * T, 0))
    sheet.paste(kelp(8), (3 * T, 0))
    sheet.paste(kelp(9, 1), (9 * T, 0))
    sheet.paste(mosaic(10, False), (4 * T, 0))
    sheet.paste(mosaic(11, True), (10 * T, 0))

    # wall faces: the flat walls and the raised walls
    for cy in (3, 5, 6):
        for cx in range(16):
            repaint_wall_cell(sheet, cx, cy)

    sheet.save(out_tiles)
    water().save(out_water)
    blend().save(out_blend)

main()
