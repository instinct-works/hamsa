#!/usr/bin/env python3
"""Draws Hamsa's launcher icons and the notification glyph."""
from PIL import Image, ImageDraw

BG = (251, 246, 241, 255)      # warm cream
PURPLE = (110, 79, 214, 255)   # matte lilac-deep
WHITE = (255, 255, 255, 255)
MINT = (168, 216, 196, 255)


def rounded(size, radius, fill):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=fill)
    return img


def draw_mark(S, circle=False):
    """Speech bubble with a lock inside, on the cream plate."""
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # plate
    if circle:
        d.ellipse([0, 0, S - 1, S - 1], fill=BG)
    else:
        d.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.235), fill=BG)

    # speech bubble
    bw, bh = int(S * 0.60), int(S * 0.50)
    bx = (S - bw) // 2
    by = int(S * 0.20)
    r = int(bh * 0.34)
    d.rounded_rectangle([bx, by, bx + bw, by + bh], radius=r, fill=PURPLE)
    # tail
    tx = bx + int(bw * 0.24)
    d.polygon([(tx, by + bh - 2), (tx + int(S * 0.11), by + bh - 2),
               (tx + int(S * 0.02), by + bh + int(S * 0.09))], fill=PURPLE)

    # lock inside the bubble
    lw, lh = int(bw * 0.30), int(bh * 0.30)
    lx = bx + (bw - lw) // 2
    ly = by + int(bh * 0.50)
    d.rounded_rectangle([lx, ly, lx + lw, ly + lh], radius=int(lh * 0.30), fill=WHITE)
    # shackle
    sw = int(lw * 0.62)
    sx = lx + (lw - sw) // 2
    top = ly - int(lh * 0.55)
    d.arc([sx, top, sx + sw, top + int(lh * 0.95)], start=180, end=360,
          fill=WHITE, width=max(2, int(S * 0.018)))
    # keyhole
    kr = max(2, int(lw * 0.12))
    cx, cy = lx + lw // 2, ly + int(lh * 0.42)
    d.ellipse([cx - kr, cy - kr, cx + kr, cy + kr], fill=PURPLE)
    return img


def notif_glyph(S=96):
    """White bubble+lock silhouette for the status bar."""
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    bw, bh = int(S * 0.86), int(S * 0.66)
    bx, by = (S - bw) // 2, int(S * 0.12)
    d.rounded_rectangle([bx, by, bx + bw, by + bh], radius=int(bh * 0.32), fill=WHITE)
    tx = bx + int(bw * 0.22)
    d.polygon([(tx, by + bh - 1), (tx + int(S * 0.20), by + bh - 1),
               (tx + int(S * 0.04), by + bh + int(S * 0.16))], fill=WHITE)
    # punch a lock out of the bubble
    lw, lh = int(bw * 0.26), int(bh * 0.28)
    lx = bx + (bw - lw) // 2
    ly = by + int(bh * 0.48)
    d.rounded_rectangle([lx, ly, lx + lw, ly + lh], radius=int(lh * 0.3), fill=(0, 0, 0, 0))
    sw = int(lw * 0.60)
    sx = lx + (lw - sw) // 2
    d.arc([sx, ly - int(lh * 0.5), sx + sw, ly + int(lh * 0.6)], start=180, end=360,
          fill=(0, 0, 0, 0), width=max(3, int(S * 0.05)))
    return img


SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

for dpi, px in SIZES.items():
    big = draw_mark(px * 4)
    big.resize((px, px), Image.LANCZOS).save(f"res/mipmap-{dpi}/ic_launcher.png")
    bigr = draw_mark(px * 4, circle=True)
    bigr.resize((px, px), Image.LANCZOS).save(f"res/mipmap-{dpi}/ic_launcher_round.png")

notif_glyph(96).save("res/drawable-nodpi/ic_notif.png")
draw_mark(512).save("/tmp/build/hamsa/icon-preview.png")
print("icons written")
