#!/usr/bin/env python3
"""Builds the digit fonts of the Pixel-style lock screen clocks (app/src/main/assets/clock_*.ttf).

The digits are this project's own drawings: each is a centre line (SKELETONS) that a style strokes
with its pen. A round pen gives the even strokes of overlap and bubble; a flat or
slanted elliptical pen gives the contrast of serif, stencil and brush (the line is stroked with a
round pen in a squeezed space and stretched back). Every digit is fitted to the 0..700 unit box
the Metro font uses, so all the clocks share the sizes in LockClock.metrics.

Like metro_clock.ttf (see build_metro_font.py), a font shows one colour layer per stylistic set and
an empty glyph for ss04, the lead layer that SystemUI paints as white glass:
- one-colour styles: ss01 is the whole digit
- two-colour styles (overlap, bubble): ss01 and ss02 turn the two digits of an hour or minute into
  one glyph holding only that colour's pieces. The first digit lies on top; what it hides is cut
  away from the second, as stacked layers are see-through. A pair is as wide as its two digits.
  In bubble each digit's rim is in the other digit's colour, so two layers are enough.

    tools/.venv/bin/python -I tools/build_pixel_clock_fonts.py app/src/main/assets [--sheet sheet.png]

(See build_metro_font.py for the venv; --sheet also needs Pillow with raqm.)
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.transformPen import TransformPen
import pathops

from build_metro_font import NAMES, empty, glyph, op

HEIGHT = 700
BLANK_SET = 4
DIGITS = "0123456789"
UNION, DIFFERENCE = pathops.PathOp.UNION, pathops.PathOp.DIFFERENCE


# --- centre lines -----------------------------------------------------------------------------
# Drawn in a w x h box, y up. Each function returns contours: ("M", p), ("L", p), ("C", a, b, p),
# ("Z",).

def arc(cx, cy, rx, ry, a0, a1, start="M", k=1.0):
    """An ellipse arc from angle a0 to a1 (degrees); k > 1 makes it squarer."""
    n = max(1, math.ceil(abs(a1 - a0) / 90 - 1e-9))
    step = math.radians(a1 - a0) / n
    c = 4 / 3 * math.tan(step / 4) * k
    at = lambda a: (cx + rx * math.cos(a), cy + ry * math.sin(a))
    out = [(start, at(math.radians(a0)))] if start else []
    for i in range(n):
        a, b = math.radians(a0) + step * i, math.radians(a0) + step * (i + 1)
        p, q = at(a), at(b)
        out.append(("C", (p[0] - c * rx * math.sin(a), p[1] + c * ry * math.cos(a)),
                    (q[0] + c * rx * math.sin(b), q[1] - c * ry * math.cos(b)), q))
    return out


def skeleton(ch, w, h):
    if ch == "0":
        return arc(w / 2, h / 2, w / 2, h / 2, 90, 450, k=1.06) + [("Z",)]
    if ch == "1":
        x = w * 0.62
        return [("M", (w * 0.08, h * 0.80)), ("L", (x, h)), ("L", (x, 0))]
    if ch == "2":
        cy, r = h * 0.715, w * 0.48
        top = arc(w / 2, cy, r, h - cy, 165, 0)
        return top + [("C", (w / 2 + r, h * 0.50), (w * 0.52, h * 0.28), (0, 0)), ("L", (w, 0))]
    if ch == "3":
        m = h * 0.54
        a = arc(w / 2, (h + m) / 2, w * 0.45, (h - m) / 2, 160, -90)
        b = arc(w / 2, m / 2, w * 0.5, m / 2, 90, -160)
        return a + b
    if ch == "4":
        x, y = w * 0.74, h * 0.25
        return [("M", (x, 0)), ("L", (x, h)), ("L", (0, y)), ("L", (w, y))]
    if ch == "5":
        cy, ry = h * 0.315, h * 0.315
        a0 = 138
        bowl = arc(w * 0.49, cy, w * 0.51, ry, a0, -158, start="L")
        return [("M", (w * 0.90, h)), ("L", (w * 0.18, h))] + bowl
    if ch == "6":
        cy = h * 0.31
        return [("M", (w * 0.74, h)), ("C", (w * 0.36, h * 0.80), (0, h * 0.56), (0, cy))] + \
            arc(w / 2, cy, w / 2, cy, 180, 540, start=None)
    if ch == "7":
        return [("M", (0, h)), ("L", (w, h)), ("L", (w * 0.30, 0))]
    if ch == "8":
        m = h * 0.54
        return arc(w / 2, (h + m) / 2, w * 0.44, (h - m) / 2, 90, 450) + [("Z",)] + \
            arc(w / 2, m / 2, w * 0.5, m / 2, 90, 450) + [("Z",)]
    # 9 is the 6 turned upside down
    turn = lambda p: (w - p[0], h - p[1])
    six = skeleton("6", w, h)
    return [(c[0], *map(turn, c[1:])) for c in six]


# --- pens -------------------------------------------------------------------------------------

def transformed(path, m):
    out = pathops.Path()
    path.draw(TransformPen(out.getPen(), m))
    return out


def merged(*paths):
    out = pathops.Path()
    for p in paths:
        out = op(out, p, UNION)
    out.convertConicsToQuads()
    return out


def move(path, dx, dy=0):
    return transformed(path, (1, 0, 0, 1, dx, dy))


def contour(cmds, m=(1, 0, 0, 1, 0, 0)):
    path = pathops.Path()
    pen = TransformPen(path.getPen(), m)
    opened = False
    for c in cmds:
        if c[0] == "M":
            if opened:
                pen.endPath()
            pen.moveTo(c[1])
            opened = True
        elif c[0] == "L":
            pen.lineTo(c[1])
        elif c[0] == "C":
            pen.curveTo(*c[1:])
        else:
            pen.closePath()
            opened = False
    if opened:
        pen.endPath()
    return path


def stroke(cmds, width, cap="BUTT", join="MITER"):
    path = contour(cmds)
    path.stroke(width, getattr(pathops.LineCap, cap + "_CAP"), getattr(pathops.LineJoin, join + "_JOIN"), 4)
    path.convertConicsToQuads()
    return merged(path)


def nib(cmds, major, minor, angle=0):
    """The line drawn with an elliptical pen: major x minor, its long side turned by angle degrees."""
    c, s, f = math.cos(math.radians(angle)), math.sin(math.radians(angle)), minor / major
    # Turn the pen's long side onto x and squeeze x until the pen is round; then the way back
    path = contour(cmds, (c * f, -s, s * f, c, 0, 0))
    path.stroke(minor, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
    path.convertConicsToQuads()
    return merged(transformed(path, (c / f, s / f, -s, c, 0, 0)))


def polygon(*points):
    return merged(contour([("M", points[0])] + [("L", p) for p in points[1:]] + [("Z",)]))


def disc(x, y, r):
    return merged(contour(arc(x, y, r, r, 0, 360) + [("Z",)]))


def box(x0, y0, x1, y1):
    return polygon((x0, y0), (x0, y1), (x1, y1), (x1, y0))


def fitted(path, height=HEIGHT, base=0):
    """path stretched to the box's height and moved to x 0."""
    x0, y0, _, y1 = path.bounds
    s = height / (y1 - y0)
    return transformed(path, (1, 0, 0, s, -x0, base - y0 * s))


# --- styles -----------------------------------------------------------------------------------

# Line ends that run on to the edge of the digit's box: s the start, e the end
RUN_ON = {"1": "e", "2": "e", "6": "s", "7": "se", "9": "s"}


def run_on(cmds, by, ends):
    """cmds with its first (s) and last (e) line end carried on by `by` units."""
    def beyond(end, before):
        d = math.dist(end, before)
        return tuple(p + (p - q) / d * by for p, q in zip(end, before))
    cmds = list(cmds)
    if "s" in ends:
        cmds.insert(1, ("L", cmds[0][1]))
        cmds[0] = ("M", beyond(cmds[0][1], cmds[2][1]))
    if "e" in ends:
        before = cmds[-1][-2] if cmds[-1][0] == "C" else cmds[-2][-1]
        cmds.append(("L", beyond(cmds[-1][-1], before)))
    return cmds


def heavy_four(width, pen, round_ends):
    """The 4 as an outline with a hole: strokes this heavy would close it, so the slanted side and
    the bar are thinner than the stem, and the hole is drawn, not left over."""
    stem = width * 0.87  # the stem's right edge
    if round_ends:
        r = pen / 2
        body = merged(stroke([("M", (stem - r, r)), ("L", (stem - r, HEIGHT - r))], pen, "ROUND", "ROUND"),
                      stroke([("M", (r, 205)), ("L", (width - r, 205))], pen, "ROUND", "ROUND"),
                      polygon((r, 205), (stem - r, HEIGHT - r), (stem - r, 205)),
                      stroke([("M", (r, 205)), ("L", (stem - r, HEIGHT - r))], pen, "ROUND", "ROUND"))
        right, floor, left, top = stem - pen * 0.88, 262, 100, 500
        hole = contour([("M", (right, floor)), ("L", (right, top)), ("L", (left, floor)), ("Z",)])
        return merged(op(body, grown(hole, 8), DIFFERENCE))
    left = stem - pen
    body = merged(box(left, 0, stem, HEIGHT), box(0, 130, width, 262),
                  polygon((0, 262), (left - 10, HEIGHT), (stem, HEIGHT), (stem, 262)))
    return merged(op(body, polygon((left, 262), (left, 492), (left - 116, 262)), DIFFERENCE))


def even(width, pen, round_ends=False, height=HEIGHT, base=0):
    """An even stroke of `pen` units, square-cut at the edges of the digit's box or with round ends."""
    def draw(ch):
        w = (width * (0.80 if ch == "1" else 1)) - pen
        h = height - pen
        cmds = skeleton(ch, w, h)
        if ch == "4":
            return fitted(heavy_four(width, pen, round_ends), height, base)
        if round_ends:
            return fitted(stroke(cmds, pen, "ROUND", "ROUND"), height, base)
        line = stroke(run_on(cmds, 2 * pen, RUN_ON.get(ch, "")), pen)
        if ch == "5":  # sharp corner at the top, none where the bowl turns back
            line = merged(stroke(cmds, pen, join="BEVEL"), stroke(cmds[:3], pen))
        half = pen / 2
        return fitted(merged(op(line, box(-half, -half, w + half, h + half), pathops.PathOp.INTERSECTION)), height, base)
    return draw


def brush(ch):
    cmds = skeleton(ch, 300, 640)
    return fitted(transformed(nib(cmds, 96, 36, 38), (1, 0, 0.30, 1, 0, 0)))


def serif(ch):
    major, minor, w, h = 112, 26, 270, HEIGHT - 26
    cmds = skeleton(ch, w, h)
    # A round end: as wide as the pen, on a line that ends upright, so the two run into each other
    # without a step
    ball = lambda p: disc(*p, major / 2)
    if ch == "1":
        x = w / 2
        stem = box(x - major / 2, 0, x + major / 2, h)
        flag = polygon((x, h), (x - major * 1.25, h * 0.84), (x - major * 1.25, h * 0.80), (x, h * 0.88))
        return fitted(merged(stem, flag, box(x - 130, 0, x + 130, minor)))
    if ch == "4":
        x, y = w * 0.70, h * 0.27
        return fitted(merged(box(x - major / 2, 0, x + major / 2, h),
                             nib([("M", (x - major * 0.3, h - minor)), ("L", (-40, y))], minor * 1.5, minor),
                             box(-52, y - minor / 2, w + 40, y + minor / 2),
                             box(x - 105, 0, x + 105, minor)))
    if ch == "7":
        bar = box(-30, h - 74, w + 30, h)
        leg = nib([("M", (w + 30 - major / 2, h - 60)), ("C", (w * 0.62, h * 0.58), (w * 0.34, h * 0.34), (w * 0.34, 14))], major, minor)
        return fitted(merged(bar, leg, box(-30, h - 150, -30 + minor, h)))
    if ch == "2":
        foot = box(-major / 2, -minor / 2, w + 34, 60)
        tick = box(w + 34 - minor, 0, w + 34, 150)
        cy, rx = h * 0.715, w * 0.48
        line = arc(w / 2, cy, rx, h - cy, 180, 0) + [cmds[-2]]
        return fitted(merged(nib(line, major, minor), foot, tick, ball(line[0][1])))
    if ch == "5":
        flag = box(w * 0.18 - 14, h - 74, w * 0.96, h)
        back = box(w * 0.18 - 14, h * 0.60, w * 0.18 + 14, h)
        # The bowl starts where the wide pen just reaches the back's left edge
        bowl = arc(w * 0.49, h * 0.315, w * 0.51, h * 0.315, 107, -180)
        return fitted(merged(flag, back, nib(bowl, major, minor), ball(bowl[-1][-1])))
    if ch in "69":
        cy = h * 0.31
        cmds = [("M", (w * 0.88, h * 0.82)), ("C", (w * 0.88, h * 0.94), (w * 0.74, h), (w * 0.57, h)),
                ("C", (w * 0.18, h), (0, h * 0.72), (0, cy))] + arc(w / 2, cy, w / 2, cy, 180, 540, start=None)
        six = merged(nib(cmds, major, minor), ball(cmds[0][1]))
        return fitted(six if ch == "6" else transformed(six, (-1, 0, 0, -1, 0, 0)))
    if ch == "3":
        m = h * 0.54
        top = arc(w / 2, (h + m) / 2, w * 0.45, (h - m) / 2, 180, -90)
        low = arc(w / 2, m / 2, w * 0.5, m / 2, 90, -180)
        return fitted(merged(nib(top + low, major, minor), ball(top[0][1]), ball(low[-1][-1])))
    return fitted(nib(cmds, major, minor))


def stencil(ch):
    whole = serif(ch)
    x0, _, x1, _ = whole.bounds
    mid, gap, lean = 191, 17, 10  # 191: where the round digits are thinnest
    if ch in "147":  # straight digits: one slanted cut across the stem
        y = 330 if ch != "4" else 420
        cut = polygon((x0 - 9, y - gap - 40), (x0 - 9, y + gap - 40), (x1 + 9, y + gap + 40), (x1 + 9, y - gap + 40))
    else:  # round digits: a slanted cut through the thin tops and bottoms
        cut = polygon((mid - lean - gap, -9), (mid + lean - gap, 709), (mid + lean + gap, 709), (mid - lean + gap, -9))
        kept = {"2": (0, 350), "3": (320, 430), "5": (470, 700)}.get(ch)  # the 2's foot, 3's middle, 5's flag
        if kept:
            cut = op(cut, box(-99, kept[0] - 9, 999, kept[1] + 9), DIFFERENCE)
    return merged(op(whole, cut, DIFFERENCE))


RIM = 26  # the bubble digits' outline
BUBBLE = even(410, 150, True, HEIGHT - 2 * RIM, RIM)


def grown(path, by):
    """path with a rim of `by` units around it."""
    rim = pathops.Path(path)
    rim.stroke(2 * by, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
    rim.convertConicsToQuads()
    return merged(path, rim)


# id: (digit drawing, advance per digit, two-colour, how far the two digits overlap, rim)
STYLES = {
    "overlap": (even(470, 160), 460, True, 46, 0),
    "bubble": (BUBBLE, 450, True, 40, RIM),
    "brush": (brush, 530, False, 0, 0),
    "serif": (serif, 470, False, 0, 0),
    "stencil": (stencil, 470, False, 0, 0),
}


def centred(path, width):
    x0, _, x1, _ = path.bounds
    return move(path, (width - x0 - x1) / 2)


def pair_layers(first, second, overlap, rim, width):
    """The two colour layers of two digits side by side, the first on top."""
    a, b = (grown(p, rim) if rim else p for p in (first, second))
    dx = a.bounds[2] - overlap - b.bounds[0]
    second, b = move(second, dx), move(b, dx)
    seen = lambda p: op(p, a, DIFFERENCE)
    one, two = first, seen(second)
    if rim:
        one = merged(one, seen(op(b, second, DIFFERENCE)))
        two = merged(two, op(a, first, DIFFERENCE))
    x0, x1 = a.bounds[0], max(a.bounds[2], b.bounds[2])
    shift = (width - x0 - x1) / 2
    return [merged(move(p, shift)) for p in (one, two)]


def build(style, out):
    draw, advance, duo, overlap, rim = STYLES[style]
    digits = {ch: draw(ch) for ch in DIGITS}
    order = [".notdef", "space", "colon", "blank"]
    glyphs = {n: empty() for n in order}
    advances = {".notdef": advance, "space": advance // 2, "colon": 0, "blank": advance}
    cmap = {0x20: "space", 0x3A: "colon"}

    def add(name, path, width):
        if path.area > 1:
            x0, y0, x1, y1 = path.bounds
            assert -12 <= x0 and x1 <= width + 12, f"{style} {name}: {x0:.0f}..{x1:.0f} outside 0..{width}"
            assert -2 <= y0 and y1 <= HEIGHT + 2, f"{style} {name}: {y0:.0f}..{y1:.0f} outside the box"
        order.append(name)
        glyphs[name] = glyph(path) if path.area > 1 else empty()
        advances[name] = width

    for ch, path in digits.items():
        whole = centred(grown(path, rim) if rim else path, advance)
        assert whole.area > 1000, f"{style} {ch} is empty"
        add(NAMES[ch], whole, advance)
        cmap[ord(ch)] = NAMES[ch]

    names = " ".join(NAMES[c] for c in DIGITS)
    fea = ["languagesystem DFLT dflt;", "languagesystem latn dflt;"]
    if duo:
        for ch, path in digits.items():  # a digit on its own, as in a one-digit hour
            rimmed = grown(path, rim) if rim else path
            dx = (advance - rimmed.bounds[0] - rimmed.bounds[2]) / 2
            add(f"{NAMES[ch]}.t0", move(path, dx), advance)
            add(f"{NAMES[ch]}.t1", move(op(rimmed, path, DIFFERENCE), dx) if rim else pathops.Path(), advance)
        subs = [[], []]
        for c1 in DIGITS:
            for c2 in DIGITS:
                for tone, path in enumerate(pair_layers(digits[c1], digits[c2], overlap, rim, 2 * advance)):
                    name = f"{NAMES[c1]}_{NAMES[c2]}.t{tone}"
                    assert path.area > 1000, f"{style} {name} is empty"
                    add(name, path, 2 * advance)
                    subs[tone].append(f"sub {NAMES[c1]} {NAMES[c2]} by {name};")
        for tone in range(2):
            single = " ".join(f"{NAMES[c]}.t{tone}" for c in DIGITS)
            fea.append(f"lookup pairs{tone} {{ {' '.join(subs[tone])} }} pairs{tone};")
            fea.append(f"lookup single{tone} {{ sub [{names}] by [{single}]; }} single{tone};")
            fea.append(f"feature ss0{tone + 1} {{ lookup pairs{tone}; lookup single{tone}; }} ss0{tone + 1};")
    # One-colour fonts need no ss01: the plain digits are the layer
    fea.append(f"feature ss0{BLANK_SET} {{ sub [{names}] by blank; }} ss0{BLANK_SET};")

    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(glyphs)
    glyf = fb.font["glyf"]
    lsb = {n: getattr(glyf[n], "xMin", 0) if glyf[n].numberOfContours else 0 for n in order}
    fb.setupHorizontalMetrics({n: (advances[n], lsb[n]) for n in order})
    fb.setupHorizontalHeader(ascent=HEIGHT, descent=0)
    fb.setupNameTable({"familyName": f"HonorToolbox {style.capitalize()}", "styleName": "Regular"})
    fb.setupOS2(sTypoAscender=HEIGHT, sTypoDescender=0, sTypoLineGap=0, usWinAscent=HEIGHT, usWinDescent=0)
    fb.setupPost(keepGlyphNames=False)
    addOpenTypeFeaturesFromString(fb.font, "\n".join(fea))
    # The same digits give the same bytes: the theme's clock tag is a checksum of the font
    fb.font["head"].created = fb.font["head"].modified = 0
    fb.font.recalcTimestamp = False
    fb.save(out)


def sheet(folder, out):
    """Every style's digits and two clocks, coloured like the theme's."""
    from PIL import Image, ImageDraw, ImageFont
    peach, cream = "#FFDCBE", "#FFF1E4"
    colours = {"overlap": [(cream, "#F6BE8C"), ("#F6BE8C", cream)],
               "bubble": [("#8A5100", peach), (peach, "#8A5100")]}
    row, cols = 270, 1640
    img = Image.new("RGB", (cols, row * len(STYLES)), "#2A2320")
    d = ImageDraw.Draw(img)
    for i, (style, spec) in enumerate(STYLES.items()):
        path = os.path.join(folder, f"clock_{style}.ttf")
        big, small = ImageFont.truetype(path, 200), ImageFont.truetype(path, 150)
        y = i * row
        tones = colours.get(style, [(peach,), (peach,)])

        d.text((20, y + 8), style, "#A89A92", font=ImageFont.load_default(22))

        def text(x, y, s, font, pair):
            for k, colour in enumerate(pair):
                d.text((x, y), s, colour, font=font, features=[f"ss0{k + 1}"], anchor="ls")
        text(20, y + 215, DIGITS, big, tones[0])
        for j, (hour, minute) in enumerate((("14", "37"), ("04", "48"))):
            x = 1160 + j * 240
            text(x, y + 125, hour, small, tones[0])
            text(x, y + 125 + 111, minute, small, tones[1])
    img.save(out)


if __name__ == "__main__":
    args = sys.argv[1:]
    target = None
    if "--sheet" in args:
        i = args.index("--sheet")
        target = args[i + 1]
        del args[i:i + 2]
    if len(args) != 1:
        sys.exit(__doc__)
    for name in STYLES:
        build(name, os.path.join(args[0], f"clock_{name}.ttf"))
    if target:
        sheet(args[0], target)
