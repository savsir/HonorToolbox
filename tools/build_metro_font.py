#!/usr/bin/env python3
"""Builds the Metro lock screen clock font (app/src/main/assets/metro_clock.ttf).

Each digit is drawn on a 4 x 7 grid of stroke-wide units from blocks and quarter rings, and
every piece belongs to one of three tones (0 light, 1 mid, 2 dark). The plain digits carry all
pieces; the stylistic sets ss01, ss02 and ss03 swap each digit for the glyph holding only the
pieces of tone 0, 1 or 2, and ss04 for an empty glyph of the same width.

MagicOS draws a clock widget in one colour, so the theme stacks three copies of the hour (and
of the minute), each with its own `fontFeatureSetting` and colour (see ClockStyle.METRO). SystemUI
draws the first copy of each row as white glass whatever its colour, so that copy uses ss04.

    python3 -I tools/build_metro_font.py app/src/main/assets/metro_clock.ttf

"""
import math
import sys

from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen

U = 100  # one grid unit (= the stroke width) in font units
SIDE = 40  # side bearing on each side
ADVANCE = 4 * U + 2 * SIDE
ASCENT, DESCENT = 7 * U, 0
TONES = 3

# Pieces in grid units, y up. ("r", x, y, w, h, tone) is a block; ("q", corner, cx, cy, tone)
# a quarter ring of radii 1..2 around (cx, cy) in the given corner (tl, tr, bl, br).
DIGITS = {
    "0": [
        ("q", "tl", 2, 5, 0), ("q", "tr", 2, 5, 1),
        ("r", 0, 2, 1, 3, 2), ("r", 3, 2, 1, 3, 0),
        ("q", "bl", 2, 2, 1), ("q", "br", 2, 2, 2),
    ],
    "1": [
        ("q", "tl", 2, 5, 2),
        ("r", 2, 4, 1, 3, 0), ("r", 2, 1, 1, 3, 1),
        ("r", 0, 0, 2, 1, 1), ("r", 2, 0, 2, 1, 0),
    ],
    "2": [
        ("q", "tl", 2, 5, 0), ("q", "tr", 2, 5, 1), ("q", "br", 2, 5, 2),
        ("q", "tl", 2, 2, 0), ("r", 0, 1, 1, 1, 1),
        ("r", 0, 0, 2, 1, 2), ("r", 2, 0, 2, 1, 0),
    ],
    "3": [
        ("r", 0, 6, 2, 1, 2), ("q", "tr", 2, 5, 0), ("q", "br", 2, 5, 1),
        ("r", 1, 3, 1, 1, 2),
        ("q", "tr", 2, 2, 2), ("q", "br", 2, 2, 0), ("r", 0, 0, 2, 1, 1),
    ],
    "4": [
        ("r", 0, 5, 1, 2, 1), ("r", 0, 3, 1, 2, 0),
        ("r", 0, 2, 3, 1, 2),
        ("r", 3, 3, 1, 2, 0), ("r", 3, 0, 1, 3, 1),
    ],
    "5": [
        ("r", 0, 6, 2, 1, 0), ("r", 2, 6, 2, 1, 2),
        ("r", 0, 4, 1, 2, 1), ("r", 0, 3, 2, 1, 2),
        ("q", "tr", 2, 2, 0), ("q", "br", 2, 2, 1), ("r", 0, 0, 2, 1, 2),
    ],
    "6": [
        ("q", "tl", 2, 5, 1), ("r", 2, 6, 1, 1, 0),
        ("r", 0, 2, 1, 3, 2),
        ("q", "bl", 2, 2, 0), ("q", "br", 2, 2, 1), ("q", "tr", 2, 2, 2),
        ("r", 1, 3, 1, 1, 0),
    ],
    "7": [
        ("r", 0, 6, 2, 1, 1), ("r", 2, 6, 2, 1, 0),
        ("r", 3, 4, 1, 2, 2), ("q", "br", 2, 4, 1),
        ("r", 1, 0, 1, 3, 0),
    ],
    "8": [
        ("q", "tl", 2, 5, 0), ("q", "tr", 2, 5, 1), ("q", "bl", 2, 5, 2), ("q", "br", 2, 5, 0),
        ("q", "tl", 2, 2, 1), ("q", "tr", 2, 2, 2), ("q", "bl", 2, 2, 0), ("q", "br", 2, 2, 1),
    ],
    "9": [
        ("q", "tl", 2, 5, 1), ("q", "tr", 2, 5, 0), ("q", "bl", 2, 5, 2),
        ("r", 2, 3, 1, 1, 0), ("r", 3, 2, 1, 3, 2),
        ("q", "br", 2, 2, 1), ("r", 1, 0, 1, 1, 0),
    ],
}

NAMES = {str(i): n for i, n in enumerate(
    ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"])}

KAPPA = 4 * (math.sqrt(2) - 1) / 3  # cubic control distance for a quarter circle


def at(gx, gy):
    return SIDE + round(gx * U), round(gy * U)


def block(pen, x, y, w, h):
    """A clockwise rectangle (TrueType outer contours run clockwise)."""
    pen.moveTo(at(x, y))
    pen.lineTo(at(x, y + h))
    pen.lineTo(at(x + w, y + h))
    pen.lineTo(at(x + w, y))
    pen.closePath()


def arc_points(cx, cy, r, a0, a1):
    """Cubic segment for the arc from angle a0 to a1 (a quarter at most), as grid points."""
    k = KAPPA * r * (a1 - a0) / (math.pi / 2)
    p0 = (cx + r * math.cos(a0), cy + r * math.sin(a0))
    p3 = (cx + r * math.cos(a1), cy + r * math.sin(a1))
    c1 = (p0[0] - k * math.sin(a0), p0[1] + k * math.cos(a0))
    c2 = (p3[0] + k * math.sin(a1), p3[1] - k * math.cos(a1))
    return c1, c2, p3


START = {"tr": 0.0, "tl": math.pi / 2, "bl": math.pi, "br": 3 * math.pi / 2}


def ring(pen, corner, cx, cy):
    """A clockwise quarter ring of radii 1..2 in the given corner of (cx, cy)."""
    a0 = START[corner]
    a1 = a0 + math.pi / 2
    # Clockwise: along the outer arc from a1 down to a0, then back along the inner arc
    pen.moveTo(at(cx + 2 * math.cos(a1), cy + 2 * math.sin(a1)))
    c1, c2, p3 = arc_points(cx, cy, 2, a1, a0)
    pen.curveTo(at(*c1), at(*c2), at(*p3))
    pen.lineTo(at(cx + math.cos(a0), cy + math.sin(a0)))
    c1, c2, p3 = arc_points(cx, cy, 1, a0, a1)
    pen.curveTo(at(*c1), at(*c2), at(*p3))
    pen.closePath()


def glyph(pieces):
    tt = TTGlyphPen(None)
    pen = Cu2QuPen(tt, max_err=1, reverse_direction=False)
    for p in pieces:
        if p[0] == "r":
            block(pen, *p[1:5])
        else:
            ring(pen, *p[1:4])
    return tt.glyph()


def empty():
    return TTGlyphPen(None).glyph()


def build(out):
    order = [".notdef", "space", "colon"]
    glyphs = {".notdef": empty(), "space": empty(), "colon": empty()}
    advances = {".notdef": ADVANCE, "space": ADVANCE // 2, "colon": 0}
    cmap = {0x20: "space", 0x3A: "colon"}
    for ch, pieces in DIGITS.items():
        name = NAMES[ch]
        order.append(name)
        glyphs[name] = glyph(pieces)
        advances[name] = ADVANCE
        cmap[ord(ch)] = name
    for tone in range(TONES):
        for ch, pieces in DIGITS.items():
            name = f"{NAMES[ch]}.t{tone}"
            order.append(name)
            glyphs[name] = glyph([p for p in pieces if p[-1] == tone])
            advances[name] = ADVANCE
    order.append("blank")
    glyphs["blank"] = empty()
    advances["blank"] = ADVANCE

    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(glyphs)
    # TrueType places an outline so that its xMin sits at the left side bearing: keep them equal
    glyf = fb.font["glyf"]
    lsb = {n: getattr(glyf[n], "xMin", 0) if glyf[n].numberOfContours else 0 for n in order}
    fb.setupHorizontalMetrics({n: (advances[n], lsb[n]) for n in order})
    fb.setupHorizontalHeader(ascent=ASCENT, descent=-DESCENT)
    fb.setupNameTable({"familyName": "HonorToolbox Metro", "styleName": "Regular"})
    fb.setupOS2(sTypoAscender=ASCENT, sTypoDescender=-DESCENT, sTypoLineGap=0,
                usWinAscent=ASCENT, usWinDescent=DESCENT)
    fb.setupPost()

    digits = " ".join(NAMES[c] for c in DIGITS)
    fea = ["languagesystem DFLT dflt;", "languagesystem latn dflt;"]
    for tone in range(TONES):
        layer = " ".join(f"{NAMES[c]}.t{tone}" for c in DIGITS)
        fea.append(f"feature ss0{tone + 1} {{ sub [{digits}] by [{layer}]; }} ss0{tone + 1};")
    fea.append(f"feature ss0{TONES + 1} {{ sub [{digits}] by blank; }} ss0{TONES + 1};")
    addOpenTypeFeaturesFromString(fb.font, "\n".join(fea))
    fb.save(out)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    build(sys.argv[1])
