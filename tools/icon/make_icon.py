"""Builds the Pixel Dungeon COOP app icons: two overlapping chests on blue stone.

Input is the upstream Shattered Pixel Dungeon icon set (git show v4.0.3:...), exported into one folder as
<density>-ic_launcher*.png and icon_<size>.png. Everything is composed on the art's own pixel grid
(the adaptive layers are 54x54 art pixels, scaled 2/3/4/6/8x for mdpi..xxxhdpi), so the pixel art stays sharp.

usage: python3 -I make_icon.py UPSTREAM_DIR REPO_DIR [preview.png]
"""
import colorsys
import sys

from PIL import Image

DENSITIES = {"mdpi": 2, "hdpi": 3, "xhdpi": 4, "xxhdpi": 6, "xxxhdpi": 8}
LEGACY = {"ldpi": 36, "mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
DESKTOP = [16, 32, 48, 64, 128, 256]
RAW = 54                      # adaptive layer size in art pixels (108 dp)
BACK_POS, FRONT_POS = (9, 10), (17, 17)   # where the two chests go, inside the visible 72 dp area
FRONT_HUE, BACK_HUE = 275 / 360, 165 / 360   # violet in front, teal behind
STONE = (0.55, 0.65, 1.15)    # tint of the grey stone background (blue)


def raw(img, scale):
    return img.resize((img.size[0] // scale, img.size[1] // scale), Image.NEAREST)


def recolor(img, chest_hue=None, stone=False, darken=1.0):
    img = img.copy()
    px = img.load()
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if chest_hue is not None and s > 0.25 and 70 / 360 <= h <= 170 / 360:
                r2, g2, b2 = colorsys.hsv_to_rgb(chest_hue, min(1, s * 0.95), min(1, v * 1.08 * darken))
                px[x, y] = (int(r2 * 255), int(g2 * 255), int(b2 * 255), a)
            elif stone and s < 0.15 and v < 0.7:
                px[x, y] = tuple(min(255, int(c * m)) for c, m in zip((r, g, b), STONE)) + (a,)
            elif darken != 1.0:
                px[x, y] = (int(r * darken), int(g * darken), int(b * darken), a)
    return img


def chest(upstream, hue, darken=1.0):
    fg = raw(Image.open(upstream + "/xxxhdpi-ic_launcher_foreground.png").convert("RGBA"), 8)
    c = fg.crop(fg.getbbox())
    return recolor(c, chest_hue=hue, darken=darken)


def foreground(upstream):
    back = chest(upstream, BACK_HUE, darken=0.85)     # a bit darker: it stands behind
    front = chest(upstream, FRONT_HUE)
    layer = Image.new("RGBA", (RAW, RAW), (0, 0, 0, 0))
    layer.alpha_composite(back, BACK_POS)
    #a dark seam where the front chest covers the back one, so the two read as separate chests
    seam = Image.new("RGBA", front.size, (20, 16, 28, 0))
    seam.putalpha(front.getchannel("A"))
    for dx, dy in ((-1, 0), (0, -1), (-1, -1)):
        layer.alpha_composite(seam, (FRONT_POS[0] + dx, FRONT_POS[1] + dy))
    layer.alpha_composite(front, FRONT_POS)
    return layer


def monochrome(upstream):
    mono = raw(Image.open(upstream + "/xxxhdpi-ic_launcher_monochrome.png").convert("RGBA"), 8)
    m = mono.crop(mono.getbbox())
    fg = raw(Image.open(upstream + "/xxxhdpi-ic_launcher_foreground.png").convert("RGBA"), 8)
    solid = fg.crop(fg.getbbox()).getchannel("A")
    layer = Image.new("RGBA", (RAW, RAW), (0, 0, 0, 0))
    layer.alpha_composite(m, BACK_POS)
    #the front chest hides the back one (plus a one pixel gap around it)
    hole = Image.new("L", (RAW, RAW), 0)
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            hole.paste(solid, (FRONT_POS[0] + dx, FRONT_POS[1] + dy), solid)
    a = layer.getchannel("A")
    a.paste(0, mask=hole)
    layer.putalpha(a)
    layer.alpha_composite(m, FRONT_POS)
    return layer


def background(upstream):
    bg = raw(Image.open(upstream + "/xxxhdpi-ic_launcher_background.png").convert("RGBA"), 8)
    return recolor(bg, stone=True)


def legacy(full36, mask_src, size):
    up = full36.resize((36 * -(-size // 36),) * 2, Image.NEAREST)
    img = up.resize((size, size), Image.LANCZOS) if up.size[0] != size else up
    img.putalpha(Image.open(mask_src).convert("RGBA").resize((size, size)).getchannel("A"))
    return img


def main(upstream, repo, preview=None):
    fg, bg, mono = foreground(upstream), background(upstream), monochrome(upstream)
    full = bg.copy()
    full.alpha_composite(fg)
    full36 = full.crop((9, 9, 45, 45))   # the visible 72 dp of the adaptive icon
    if preview:
        demo = Image.new("RGBA", (54 * 8 * 2 + 20, 54 * 8), (40, 40, 40, 255))
        demo.alpha_composite(full.resize((432, 432), Image.NEAREST), (0, 0))
        demo.alpha_composite(legacy(full36, upstream + "/xxxhdpi-ic_launcher.png", 192), (452, 0))
        m = mono.resize((216, 216), Image.NEAREST)
        white = Image.new("RGBA", m.size, (255, 255, 255, 0))
        white.putalpha(m.getchannel("A"))
        demo.alpha_composite(white, (452, 210))
        demo.save(preview)
        return
    res = repo + "/android/src/main/res/mipmap-"
    for d, s in DENSITIES.items():
        n = RAW * s
        fg.resize((n, n), Image.NEAREST).save(res + d + "/ic_launcher_foreground.png")
        bg.resize((n, n), Image.NEAREST).save(res + d + "/ic_launcher_background.png")
        mono.resize((n, n), Image.NEAREST).save(res + d + "/ic_launcher_monochrome.png")
    for d, size in LEGACY.items():
        legacy(full36, upstream + "/" + d + "-ic_launcher.png", size).save(res + d + "/ic_launcher.png")
    for size in DESKTOP:
        legacy(full36, upstream + "/icon_%d.png" % size, size).save(
            repo + "/desktop/src/main/assets/icons/icon_%d.png" % size)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
