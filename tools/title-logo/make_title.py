"""Builds the "PIXEL DUNGEON / COOP" title logo for the coop fork.

The upstream banners.png (512x256) holds the "SHATTERED PIXEL DUNGEON" logo. This script keeps the
original "PIXEL DUNGEON" artwork, drops "SHATTERED", and adds "COOP" below it. The COOP letters are
rendered with a slab serif font and filled with colours taken row by row from the original DUNGEON
letters, so they get the same stone gradient and moss specks, plus a dark outline and drop shadow.
The new logos (and their rune glow overlays) go into a second half of the texture (512x512),
BannerSprites points TITLE_PORT/TITLE_LAND and the glows there.

usage: python3 -I make_title.py ORIGINAL_BANNERS.png OUT_BANNERS.png
(the original is upstream's file: git show v4.0.3:core/src/main/assets/interfaces/banners.png)
"""
import random
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONT = "/usr/share/fonts/opentype/roboto/slab/RobotoSlab-ExtraBold.otf"
SS = 4  # supersampling for smooth edges, like the soft edges of the original logo

# new regions in the lower half of the 512x512 texture: (x, y, w, h)
PORT = (0, 256, 139, 100)
PORT_GLOW = (139, 256, 139, 100)
LAND = (0, 356, 240, 64)
LAND_GLOW = (240, 356, 240, 64)


def fill_palette(src, box):
    """Per row of the source letters: the list of opaque, non-outline colours (stone + moss)."""
    reg = src.crop(box)
    rows = []
    for y in range(reg.size[1]):
        cols = []
        for x in range(reg.size[0]):
            r, g, b, a = reg.getpixel((x, y))
            if a == 255 and (r + g + b) > 200:
                cols.append((r, g, b))
        rows.append(cols)
    return [r for r in rows if len(r) > 4]


def render_word(text, cap_height, palette, seed):
    font_size = int(cap_height * SS / 0.7)
    font = ImageFont.truetype(FONT, font_size)
    l, t, r, b = font.getbbox(text)
    big = Image.new("L", (r - l + 8 * SS, b - t + 8 * SS), 0)
    ImageDraw.Draw(big).text((4 * SS - l, 4 * SS - t), text, font=font, fill=255)
    w, h = big.size[0] // SS, big.size[1] // SS
    #hard pixel edges like the original letters, no soft blur
    mask = big.resize((w, h), Image.LANCZOS).point(lambda v: 255 if v > 110 else 0)
    bbox = mask.getbbox()
    top, bottom = bbox[1], bbox[3]
    inside = lambda x, y: 0 <= x < w and 0 <= y < h and mask.getpixel((x, y)) > 0

    rnd = random.Random(seed)
    fill = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    for y in range(h):
        rel = (y - top) / max(1, bottom - top - 1)
        row = palette[min(len(palette) - 1, max(0, int(rel * (len(palette) - 1))))]
        for x in range(w):
            if not inside(x, y):
                continue
            if not inside(x, y - 1):
                c = (214, 219, 186)                      #light top edge
            elif not inside(x, y + 1) or not inside(x + 1, y):
                c = (78, 86, 62)                         #darker lower/right edge
            elif rnd.random() < 0.06:
                c = max(row, key=lambda c: c[1] - (c[0] + c[2]) / 2)   #a few moss specks
            else:
                c = sorted(row, key=sum)[len(row) // 2]  #calm stone gradient
            fill.putpixel((x, y), c + (255,))

    #a strong dark contour, two pixels wide, plus a drop shadow
    pad = 4
    canvas = (w + 2 * pad, h + 2 * pad)
    m = Image.new("L", canvas, 0)
    m.paste(mask, (pad, pad))
    outline_mask = m.filter(ImageFilter.MaxFilter(3))
    outer_mask = m.filter(ImageFilter.MaxFilter(5)).point(lambda v: 150 if v else 0)
    word = Image.new("RGBA", canvas, (0, 0, 0, 0))
    shadow = Image.new("RGBA", canvas, (8, 9, 7, 0))
    shadow.putalpha(outline_mask.point(lambda v: 220 if v else 0))
    word.alpha_composite(shadow, (1, 2))
    outer = Image.new("RGBA", canvas, (14, 16, 12, 0))
    outer.putalpha(outer_mask)
    word.alpha_composite(outer)
    outline = Image.new("RGBA", canvas, (24, 27, 20, 0))
    outline.putalpha(outline_mask)
    word.alpha_composite(outline)
    word.alpha_composite(fill, (pad, pad))
    bb = word.getbbox()
    #the mask in the same frame as the cropped word, for the glow
    mframe = Image.new("L", canvas, 0)
    mframe.paste(mask, (pad, pad))
    return word.crop(bb), mframe.crop(bb)


def rune_glow(mask, colour, seed):
    """Dashed 1px rune lines along the middle of each stroke, like the glow of the original letters."""
    rnd = random.Random(seed)
    w, h = mask.size
    on = lambda x, y: 0 <= x < w and 0 <= y < h and mask.getpixel((x, y)) > 0
    lines = set()
    #vertical strokes: the middle of every short horizontal run
    for y in range(h):
        x = 0
        while x < w:
            if on(x, y):
                x0 = x
                while on(x, y):
                    x += 1
                if x - x0 <= 7:
                    lines.add(((x0 + x - 1) // 2, y))
            x += 1
    #horizontal strokes (tops and bottoms of the round letters): the middle of short vertical runs
    for x in range(w):
        y = 0
        while y < h:
            if on(x, y):
                y0 = y
                while on(x, y):
                    y += 1
                if y - y0 <= 5:
                    lines.add((x, (y0 + y - 1) // 2))
            y += 1
    dark, light = colour, (105, 187, 119)
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    runes = []
    for (x, y) in lines:
        #dashed like the original runes, with some brighter pixels and a few gaps
        if (x + y) % 2 == 0 or rnd.random() < 0.15:
            continue
        runes.append((x, y))
        #few bright pixels, so the letters shimmer softly instead of sparkling
        glow.putpixel((x, y), (light if rnd.random() < 0.15 else dark) + (255,))
    #a faint halo of one pixel around every rune pixel, like the original letters (alpha 51),
    #and a fainter second ring, so the COOP glow fades out softly
    for ring, alpha in ((2, 18), (1, 51)):
        for (x, y) in runes:
            for dy in range(-ring, ring + 1):
                for dx in range(-ring, ring + 1):
                    if max(abs(dx), abs(dy)) != ring:
                        continue
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < w and 0 <= ny < h and glow.getpixel((nx, ny))[3] < alpha:
                        glow.putpixel((nx, ny), dark + (alpha,))
    return glow


def main(src_path, out_path):
    src = Image.open(src_path).convert("RGBA")
    out = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    out.alpha_composite(src, (0, 0))

    # fill colours from the big DUNGEON letters of the portrait logo
    palette = fill_palette(src, (20, 60, 120, 86))
    glow_colour = (48, 147, 65)  #the colours of the original rune glow

    # portrait: PIXEL + DUNGEON (rows 35..90 of the original) move up, COOP goes below
    port_src, port_glow_src = src.crop((0, 0, 139, 100)), src.crop((139, 0, 278, 100))
    port, port_glow = Image.new("RGBA", (139, 100)), Image.new("RGBA", (139, 100))
    port.alpha_composite(port_src.crop((0, 35, 139, 91)), (0, 2))
    port_glow.alpha_composite(port_glow_src.crop((0, 35, 139, 91)), (0, 2))
    coop, coop_mask = render_word("COOP", 22, palette, 1)
    cx = (139 - coop.size[0]) // 2
    port.alpha_composite(coop, (cx, 62))
    port_glow.alpha_composite(rune_glow(coop_mask, glow_colour, 2), (cx, 62))

    # landscape: PIXEL DUNGEON (rows 23..54 of the original) moves to the top, COOP below
    land_src, land_glow_src = src.crop((0, 100, 240, 157)), src.crop((240, 100, 480, 157))
    land, land_glow = Image.new("RGBA", (240, 64)), Image.new("RGBA", (240, 64))
    land.alpha_composite(land_src.crop((0, 22, 240, 55)), (0, 0))
    land_glow.alpha_composite(land_glow_src.crop((0, 22, 240, 55)), (0, 0))
    coop_l, coop_l_mask = render_word("COOP", 19, palette, 3)
    lx = (240 - coop_l.size[0]) // 2
    land.alpha_composite(coop_l, (lx, 35))
    land_glow.alpha_composite(rune_glow(coop_l_mask, glow_colour, 4), (lx, 35))

    for img, (x, y, w, h) in ((port, PORT), (port_glow, PORT_GLOW), (land, LAND), (land_glow, LAND_GLOW)):
        out.alpha_composite(img.crop((0, 0, w, h)), (x, y))
    out.save(out_path)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
