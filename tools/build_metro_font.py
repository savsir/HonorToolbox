#!/usr/bin/env python3
"""Builds the Metro lock screen clock font (app/src/main/assets/metro_clock.ttf).

Each digit is drawn on a 4 x 7 grid of stroke-wide units from straight strokes and quarter
rings. As on Pixel's Metro clock, every stroke is split lengthwise into two half-wide lanes and
straight strokes into segments, and every lane piece belongs to one of three tones (0 light,
1 mid, 2 dark), so a digit reads as a mosaic of strips. The plain digits carry all
pieces; the stylistic sets ss01, ss02 and ss03 swap each digit for the glyph holding only the
pieces of tone 0, 1 or 2, and ss04 for an empty glyph of the same width. Where pieces overlap
(the 8's linked rings, the 6's and 9's stems under their rings, the 1's flag on its stem) the
earlier one is kept and the later one cut away with skia-pathops, so no two tones overlap.

MagicOS draws a clock widget in one colour, so the theme stacks three copies of the hour (and
of the minute), each with its own `fontFeatureSetting` and colour (see ClockStyle.METRO). SystemUI
draws the first copy of each row as white glass whatever its colour, so that copy uses ss04.

    python3 -m venv --system-site-packages tools/.venv && tools/.venv/bin/pip install skia-pathops
    tools/.venv/bin/python -I tools/build_metro_font.py app/src/main/assets/metro_clock.ttf

"""
import math
import sys

from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
import pathops

U = 100  # one grid unit (= the stroke width) in font units
SIDE = 40  # side bearing on each side
ADVANCE = 4 * U + 2 * SIDE
ASCENT, DESCENT = 7 * U, 0
TONES = 3
L, M, D = 0, 1, 2  # light, mid, dark

# Strokes in grid units, y up. Like Pixel's Metro clock, a stroke is two half-wide lanes, each
# lane of each segment in its own tone (the same tone twice makes it one solid piece):
#   ("v", x, y, [(len, left, right), ...])    a vertical stroke from (x, y) upwards, segments bottom up
#   ("h", x, y, [(len, bottom, top), ...])    a horizontal stroke from (x, y) rightwards, segments left to right
#   ("q", corner, cx, cy, inner, outer)       a quarter ring of radii 1..2 around (cx, cy) in the given
#                                             corner (tl, tr, bl, br): lanes of radii 1..1.5 and 1.5..2
#   ("q", corner, cx, cy, inner, outer, r0, r1)  the same with radii r0..r1
#   ("a", cx, cy, [(d0, d1, inner, outer), ...])  a ring of radii 1..2 split at the given angles
#                                             (degrees, counterclockwise from 3 o'clock)
# Where strokes overlap, the earlier one lies on top and the later one is cut away under it.
DIGITS = {
    "0": [
        ("q", "tl", 2, 5, L, M), ("q", "tr", 2, 5, L, M),
        ("v", 0, 2, [(1.5, D, L), (1.5, M, L)]), ("v", 3, 2, [(1.5, L, M), (1.5, L, D)]),
        ("q", "bl", 2, 2, D, L), ("q", "br", 2, 2, M, L),
    ],
    "1": [
        # 3 wide, centred: a flag ring around the top left corner that ends on the stem's top
        ("a", 0.5, 7, [(270, 315, L, D), (315, 360, D, L)]),
        ("v", 1.5, 1, [(3, D, L), (3, L, D)]),
        ("h", 0.5, 0, [(1.5, M, L), (1.5, L, M)]),
    ],
    "2": [
        ("q", "tl", 2, 5, L, M), ("q", "tr", 2, 5, L, D), ("q", "br", 2, 5, D, L),
        ("q", "tl", 2, 2, M, L), ("v", 0, 1, [(1, D, M)]),
        ("h", 0, 0, [(2, L, D), (2, M, L)]),
    ],
    "3": [
        # two open rings that meet at the middle, the top one lying over the bottom one
        ("a", 2, 5, [(-90, 0, D, L), (0, 90, L, M), (90, 180, L, M)]),
        ("a", 2, 2, [(0, 90, L, M), (180, 270, D, L), (270, 360, D, L)]),
    ],
    "4": [
        ("v", 0, 3, [(2, D, L), (2, L, M)]),
        ("h", 0, 2, [(1.5, M, D), (1.5, L, M)]),
        ("v", 3, 0, [(2, L, D), (1, D, M), (2, M, L)]),
    ],
    "5": [
        ("h", 0, 6, [(1, M, M), (2, L, L), (1, M, M)]),
        ("v", 0, 4.5, [(0.375, D, D), (0.75, L, L), (0.375, D, D)]),
        ("h", 1, 4, [(1, L, D)]),
        ("a", 2, 3, [(0, 90, M, L)]),
        ("v", 3, 2, [(1, M, L)]),
        ("a", 2, 2, [(180, 225, L, M), (225, 270, D, M), (270, 360, M, L)]),
    ],
    "6": [
        # the bowl's ring lies over the stem
        ("a", 2, 2, [(0, 180, D, L), (180, 360, L, M)]),
        ("a", 2, 5, [(0, 45, L, M), (45, 135, M, L), (135, 180, L, M)]),
        ("v", 0, 2, [(3, M, L)]),
    ],
    "7": [
        ("h", 0, 6, [(2, D, L), (2, L, M)]),
        ("a", 2, 6, [(270, 360, D, L)]),
        ("a", 2, 3, [(90, 180, L, M)]),
        ("v", 0, 0, [(3, D, L)]),
    ],
    "8": [
        # two rings linked like a chain: the top ring lies over the bottom one on the left, the
        # bottom ring over the top one on the right
        ("a", 2, 5, [(195, 300, M, M)]),
        ("a", 2, 2, [(0, 150, L, L)]),
        ("a", 2, 5, [(300, 345, M, L), (345, 375, M, L), (15, 90, M, M), (90, 165, D, D), (165, 195, D, L)]),
        ("a", 2, 2, [(150, 165, L, L), (165, 195, D, L), (195, 270, D, D), (270, 345, M, M), (345, 360, M, L)]),
    ],
    "9": [
        # the ring lies over the stem
        ("a", 2, 5, [(0, 90, D, L), (90, 270, L, M), (270, 360, D, L)]),
        ("v", 3, 2, [(3, L, M)]),
        ("a", 2, 2, [(180, 245, M, L), (245, 360, L, M)]),
    ],
}

NAMES = {str(i): n for i, n in enumerate(
    ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"])}

KAPPA = 4 * (math.sqrt(2) - 1) / 3  # cubic control distance for a quarter circle


def at(gx, gy):
    return SIDE + gx * U, gy * U


def block(x, y, w, h):
    path = pathops.Path()
    pen = path.getPen()
    pen.moveTo(at(x, y))
    pen.lineTo(at(x, y + h))
    pen.lineTo(at(x + w, y + h))
    pen.lineTo(at(x + w, y))
    pen.closePath()
    return path


def arc_points(cx, cy, r, a0, a1):
    """Cubic segment for the arc from angle a0 to a1 (a quarter at most), as grid points."""
    k = KAPPA * r * (a1 - a0) / (math.pi / 2)
    p0 = (cx + r * math.cos(a0), cy + r * math.sin(a0))
    p3 = (cx + r * math.cos(a1), cy + r * math.sin(a1))
    c1 = (p0[0] - k * math.sin(a0), p0[1] + k * math.cos(a0))
    c2 = (p3[0] + k * math.sin(a1), p3[1] - k * math.cos(a1))
    return c1, c2, p3


def arc(pen, cx, cy, r, a0, a1):
    """Cubics along the arc from a0 to a1 (radians, either way round), a quarter at most each."""
    n = max(1, math.ceil(abs(a1 - a0) / (math.pi / 2) - 1e-9))
    for i in range(n):
        c1, c2, p3 = arc_points(cx, cy, r, a0 + (a1 - a0) * i / n, a0 + (a1 - a0) * (i + 1) / n)
        pen.curveTo(at(*c1), at(*c2), at(*p3))


def sector(cx, cy, r0, r1, d0, d1):
    """The ring of radii r0..r1 around (cx, cy) between angles d0 and d1 (degrees, counterclockwise)."""
    a0, a1 = math.radians(d0), math.radians(d1)
    path = pathops.Path()
    pen = path.getPen()
    pen.moveTo(at(cx + r1 * math.cos(a0), cy + r1 * math.sin(a0)))
    arc(pen, cx, cy, r1, a0, a1)
    pen.lineTo(at(cx + r0 * math.cos(a1), cy + r0 * math.sin(a1)))
    arc(pen, cx, cy, r0, a1, a0)
    pen.closePath()
    return path


QUARTER = {"tr": 0, "tl": 90, "bl": 180, "br": 270}


def lanes(stroke):
    """A stroke as (path, tone) pieces, in the stroke's order."""
    kind = stroke[0]
    if kind in ("q", "a"):
        if kind == "q":
            _, corner, cx, cy, inner, outer, *radii = stroke
            segs = [(QUARTER[corner], QUARTER[corner] + 90, inner, outer)]
        else:
            _, cx, cy, segs, *radii = stroke
        r0, r1 = radii or (1, 2)
        mid = (r0 + r1) / 2
        out = []
        for d0, d1, inner, outer in segs:
            out += [(sector(cx, cy, r0, r1, d0, d1), inner)] if inner == outer else \
                [(sector(cx, cy, r0, mid, d0, d1), inner), (sector(cx, cy, mid, r1, d0, d1), outer)]
        return out
    _, x, y, segs = stroke
    out = []
    for length, a, b in segs:
        if kind == "v":
            out += [(block(x, y, 1, length), a)] if a == b else \
                [(block(x, y, 0.5, length), a), (block(x + 0.5, y, 0.5, length), b)]
            y += length
        else:
            out += [(block(x, y, length, 1), a)] if a == b else \
                [(block(x, y, length, 0.5), a), (block(x, y + 0.5, length, 0.5), b)]
            x += length
    return out


def op(a, b, operator):
    return pathops.op(a, b, operator, fix_winding=True, keep_starting_points=False, clockwise=True)


def layers(strokes):
    """The digit's outline and its outline per tone. A piece hides whatever later pieces it covers,
    so the tones never overlap: SystemUI stacks them, each at most 0.75 opaque."""
    covered = pathops.Path()
    tones = [pathops.Path() for _ in range(TONES)]
    for path, tone in (p for s in strokes for p in lanes(s)):
        tones[tone] = op(tones[tone], op(path, covered, pathops.PathOp.DIFFERENCE), pathops.PathOp.UNION)
        covered = op(covered, path, pathops.PathOp.UNION)
    return covered, tones


def glyph(path):
    tt = TTGlyphPen(None)
    path.draw(Cu2QuPen(tt, max_err=1, reverse_direction=False))
    return tt.glyph()


def empty():
    return TTGlyphPen(None).glyph()


def build(out):
    order = [".notdef", "space", "colon"]
    glyphs = {".notdef": empty(), "space": empty(), "colon": empty()}
    advances = {".notdef": ADVANCE, "space": ADVANCE // 2, "colon": 0}
    cmap = {0x20: "space", 0x3A: "colon"}
    built = {ch: layers(strokes) for ch, strokes in DIGITS.items()}
    for ch, (whole, _) in built.items():
        name = NAMES[ch]
        order.append(name)
        glyphs[name] = glyph(whole)
        advances[name] = ADVANCE
        cmap[ord(ch)] = name
    for tone in range(TONES):
        for ch, (_, tones) in built.items():
            name = f"{NAMES[ch]}.t{tone}"
            order.append(name)
            assert tones[tone].area > 1, f"digit {ch} shows nothing in tone {tone}"
            glyphs[name] = glyph(tones[tone])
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
