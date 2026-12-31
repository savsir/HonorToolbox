#!/usr/bin/env python3
"""Builds the Settings icon templates (app/src/main/assets/hnt_icons/) from the phone's own apps.

MagicOS draws a Settings list icon as a coloured plate with a white vector glyph on it. This keeps
the original glyph and makes each icon a 144 px grey + alpha mask: grey 0 = plate, 255 = glyph.
The app paints both in the user's colours when it builds a theme. `hnt_icons.json` lists, per
package module, which mask goes under which drawable names; the app writes every name in every
folder of `dirs`.

    python3 -I tools/extract_hnt_icons.py APK_DIR app/src/main/assets

APK_DIR holds the stock APKs as <package>.apk (`adb shell pm path <package>`, `adb pull`), plus
/system/framework/framework-res-hnext.apk as androidhnext.apk. Needs Pillow, `rsvg-convert` and
aapt2 (the newest one under $ANDROID_HOME/build-tools, else ~/Android/Sdk).

The names come from the existing `hnt_icons.json`, so names other MagicOS versions use survive:
one the APKs lack takes the mask of a name grouped with it, or keeps the mask it has. Both cases
are printed.
"""
import collections
import glob
import io
import json
import os
import re
import struct
import subprocess
import sys
import tempfile
import zipfile
from xml.sax.saxutils import quoteattr

from PIL import Image

SIZE = 144
RADIUS = SIZE * 8 / 26      # stock plate: 26dp with 8dp corners
SETTINGS = "com.android.settings"
KIT = "androidhnext"

# Glyphs wider than this part of the plate are shrunk to the usual size (stock pads those itself)
MAX_GLYPH, USUAL_GLYPH = 0.78, 0.64

# List icons the names in hnt_icons.json miss. System Manager adds the mobile data, battery and
# notification entries; since the December 2026 update Settings takes their `_v2` icons (meta-data
# `com.android.settings.icon.magicos11`), and draws the home screen entry with an icon of its own.
EXTRA_NAMES = {
    SETTINGS: ["ic_home_personalization", "ic_settings_notification_and_status"],
    "com.hihonor.systemmanager": [
        "ic_settings_data_usage", "ic_settings_data_usage_v2", "ic_settings_battery_v2", "ic_settings_notification_v2",
    ],
}


def aapt2():
    sdk = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Android/Sdk")
    found = glob.glob(os.path.join(sdk, "build-tools", "*", "aapt2"))
    return max(found, key=lambda p: [int(n) for n in re.findall(r"\d+", p.split(os.sep)[-2])])


class Node:
    def __init__(self, tag):
        self.tag, self.attrs, self.children = tag, {}, []

    def find(self, tag):
        for c in self.children:
            if c.tag == tag:
                return c
            hit = c.find(tag)
            if hit:
                return hit
        return None


class Apk:
    """Drawables and dimensions of one APK, read with aapt2."""

    def __init__(self, path, tool):
        self.path, self.tool = path, tool
        self.zip = zipfile.ZipFile(path)
        self.names = {}                                 # resource id → "type/name"
        self.files = {}                                 # drawable name → default-config file
        self.values = {}                                # resource id → default value text
        rid = name = None
        dump = subprocess.Popen([tool, "dump", "resources", path], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
        for line in dump.stdout:
            m = re.match(r"\s+resource 0x(\w{8}) (\S+)", line)
            if m:
                rid, name = m[1], m[2]
                self.names[rid] = name
                continue
            m = re.match(r"\s+\(([^)]*)\) (.*)", line)
            if not m or rid is None:
                continue
            f = re.match(r"\(file\) (\S+)", m[2])
            if f and name.startswith("drawable/"):
                if m[1] == "" or name[9:] not in self.files:
                    self.files[name[9:]] = f[1]
            elif m[1] == "" or rid not in self.values:
                self.values[rid] = m[2]
        self.ids = {n: i for i, n in self.names.items()}
        # aapt2 opens the whole APK for every file it prints, so give it only the drawables
        self.slim = tempfile.NamedTemporaryFile(suffix=".apk")
        with zipfile.ZipFile(self.slim, "w") as slim:
            for f in {"AndroidManifest.xml", *(f for f in self.files.values() if f.endswith(".xml"))}:
                slim.writestr(f, self.zip.read(f))
        self.slim.flush()

    def tree(self, path):
        out = subprocess.run([self.tool, "dump", "xmltree", "--file", path, self.slim.name], capture_output=True, text=True, check=True).stdout
        root, stack = Node(""), []
        stack.append((-1, root))
        for line in out.splitlines():
            depth, text = len(line) - len(line.lstrip()), line.strip()
            if text.startswith("E: "):
                node = Node(text[3:].split(" (line")[0])
                while stack[-1][0] >= depth:
                    stack.pop()
                stack[-1][1].children.append(node)
                stack.append((depth, node))
            elif text.startswith("A: "):
                m = re.match(r"A: (?:\S*[/:])?(\w+)(?:\(0x\w+\))?=(.*)$", text)
                raw = re.search(r'\(Raw: "(.*)"\)$', m[2])
                stack[-1][1].attrs[m[1]] = raw[1] if raw else m[2].strip('"')
        return root.children[0]


class Extractor:
    def __init__(self, apks):
        self.apks = apks

    def lookup(self, apk, ref):
        """The (apk, id) a `@0x…` reference points to: the UI kit has package id 02."""
        rid = ref[3:]
        return (self.apks[KIT] if rid.startswith("02") else apk), rid

    def number(self, apk, value, default):
        for _ in range(4):
            if value is None:
                return default
            if not value.startswith("@"):
                m = re.match(r"-?[\d.]+(?:[eE]-?\d+)?", value)
                return float(m[0]) if m else default
            apk, rid = self.lookup(apk, value)
            value = apk.values.get(rid)
            if value and not value.startswith("@0x") and value.startswith("@"):
                value = "@0x" + apk.ids.get(value[1:], "")
        return default

    def drawable(self, apk, ref):
        owner, rid = self.lookup(apk, ref)
        path = owner.files.get(owner.names.get(rid, "/")[9:])
        return owner, (owner.tree(path) if path and path.endswith(".xml") else None)

    def svg(self, apk, vector, skip=0, only_first=False, opaque=False):
        """[vector]'s paths, white with their own opacity, as an SVG; None when nothing is left."""
        w = self.number(apk, vector.attrs.get("viewportWidth"), 24)
        h = self.number(apk, vector.attrs.get("viewportHeight"), 24)
        seen, out = 0, []

        def num(node, key, default):
            return self.number(apk, node.attrs.get(key), default)

        def alpha(node, color_key, alpha_key):
            color = node.attrs.get(color_key)
            if color is None:
                return 0.0
            if opaque:
                return 1.0
            a = int(color[1:3], 16) / 255 if re.fullmatch(r"#[0-9a-fA-F]{8}", color) else 1.0
            return a * num(node, alpha_key, 1.0)

        def walk(node):
            nonlocal seen
            clips = 0
            for c in node.children:
                if c.tag == "group":
                    px, py = num(c, "pivotX", 0), num(c, "pivotY", 0)
                    out.append(
                        f'<g transform="translate({num(c, "translateX", 0) + px} {num(c, "translateY", 0) + py}) '
                        f'rotate({num(c, "rotation", 0)}) scale({num(c, "scaleX", 1)} {num(c, "scaleY", 1)}) translate({-px} {-py})">')
                    walk(c)
                    out.append("</g>")
                elif c.tag == "path":
                    seen += 1
                    if seen <= skip or (only_first and seen > 1):
                        continue
                    fill, stroke = alpha(c, "fillColor", "fillAlpha"), alpha(c, "strokeColor", "strokeAlpha")
                    rule = "evenodd" if c.attrs.get("fillType") in ("1", "evenOdd", "0x00000001") else "nonzero"
                    caps = {"1": "round", "2": "square"}.get(c.attrs.get("strokeLineCap"), "butt")
                    out.append(
                        f'<path d={quoteattr(c.attrs["pathData"])} fill="#fff" fill-opacity="{fill}" fill-rule="{rule}" '
                        f'stroke="#fff" stroke-opacity="{stroke}" stroke-width="{num(c, "strokeWidth", 0)}" stroke-linecap="{caps}"/>')
                elif c.tag == "clip-path":
                    # Clips the siblings after it
                    clips += 1
                    cid = f"c{len(out)}"
                    out.append(f'<clipPath id="{cid}"><path d={quoteattr(c.attrs["pathData"])}/></clipPath><g clip-path="url(#{cid})">')
            out.extend(["</g>"] * clips)

        walk(vector)
        if not any(p.startswith("<path") for p in out):
            return None
        return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}">{"".join(out)}</svg>'

    def glyph(self, apk, name):
        """The white glyph of icon [name] on a SIZE px square, or None when it has no plate."""
        path = apk.files[name]
        if not path.endswith(".xml"):
            return raster_glyph(apk.zip.read(path))
        root = apk.tree(path)
        if root.tag == "vector":
            paths = sum(1 for _ in iter_paths(root))
            if "google" in name:                        # four coloured quarters, then the white G
                return render(self.svg(apk, root, skip=paths - 1), 1.0)
            first = self.svg(apk, root, only_first=True)
            if paths < 2 or not first or not is_plate(render(first, 1.0)):
                return None
            return render(self.svg(apk, root, skip=1), 1.0)
        if root.tag != "layer-list":
            return None
        items = [c for c in root.children if c.tag == "item"]
        plate = self.plate_size(apk, items[0])
        if plate is None or len(items) < 2:
            return None
        canvas = Image.new("L", (SIZE, SIZE))
        drawn = False
        for item in items[1:]:
            owner, vector, size = self.layer(apk, item)
            svg = vector and self.svg(owner, vector)
            if svg:
                width = size or self.number(owner, vector.attrs.get("width"), 24)
                canvas.paste(255, mask=render(svg, width / plate))
                drawn = True
        return canvas if drawn else None

    def plate_size(self, apk, item):
        """Width in dp of the plate the first layer draws, or None when it is not one."""
        width = self.number(apk, item.attrs.get("width"), None)
        shape = item.children[0] if item.children else None
        if "drawable" in item.attrs:
            apk, shape = self.drawable(apk, item.attrs["drawable"])
        if shape is None:
            return None
        if shape.tag == "shape" and (shape.find("gradient") or shape.find("solid")):
            size = shape.find("size")
            return width or (self.number(apk, size.attrs.get("width"), None) if size else None)
        if shape.tag == "vector":
            svg = self.svg(apk, shape, opaque=True)     # a disabled icon's plate is see-through
            if svg and is_plate(render(svg, 1.0)):
                return width or self.number(apk, shape.attrs.get("width"), None)
        return None

    def layer(self, apk, item):
        """The vector of a glyph layer with the APK it lives in and the width it is drawn at."""
        size = self.number(apk, item.attrs.get("width"), None)
        child = item.children[0] if item.children else None
        if "drawable" in item.attrs:
            apk, child = self.drawable(apk, item.attrs["drawable"])
        if child is not None and "iconSrc" in child.attrs:
            size = size or self.number(apk, child.attrs.get("width"), None)
            return (*self.drawable(apk, child.attrs["iconSrc"]), size)
        return apk, child, size


def iter_paths(node):
    for c in node.children:
        if c.tag == "path":
            yield c
        yield from iter_paths(c)


def render(svg, scale):
    """Coverage of [svg], [scale] of the icon wide, centred on a SIZE px square."""
    side = max(1, round(SIZE * scale))
    png = subprocess.run(["rsvg-convert", "-w", str(side), "-h", str(side), "-a"], input=svg.encode(), capture_output=True, check=True).stdout
    alpha = Image.open(io.BytesIO(png)).convert("RGBA").getchannel("A")
    out = Image.new("L", (SIZE, SIZE))
    out.paste(alpha, ((SIZE - alpha.width) // 2, (SIZE - alpha.height) // 2))
    return out


def fit(glyph):
    # Faint pixels are the soft rim of a raster plate, not glyph
    box = glyph and glyph.point(lambda v: 255 if v > 48 else 0).getbbox()
    side = max(box[2] - box[0], box[3] - box[1]) if box else 0
    if side <= SIZE * MAX_GLYPH:
        return glyph
    scale = SIZE * USUAL_GLYPH / side
    small = glyph.crop(box)
    small = small.resize((round(small.width * scale), round(small.height * scale)), Image.Resampling.LANCZOS)
    out = Image.new("L", (SIZE, SIZE))
    out.paste(small, ((SIZE - small.width) // 2, (SIZE - small.height) // 2))
    return out


def raster_glyph(data):
    """The glyph of an image that is one solid colour with white on it, else None."""
    img = Image.open(io.BytesIO(data)).convert("RGBA").resize((SIZE, SIZE), Image.Resampling.LANCZOS)
    px = [img.getpixel((x, y)) for y in range(SIZE) for x in range(SIZE)]
    solid = [p[:3] for p in px if p[3] == 255]
    if not solid:
        return None
    plate, count = collections.Counter(solid).most_common(1)[0]
    if count < len(solid) * 0.4 or min(plate) > 200:
        return None
    channel = min(range(3), key=lambda i: plate[i])
    out = Image.new("L", (SIZE, SIZE))
    out.putdata([
        round(t * 255) if p[3] == 255 and (t := max(0, min(1, (p[channel] - plate[channel]) / (255 - plate[channel])))) > 0.06 else 0
        for p in px
    ])
    return out


def full_size(path):
    """A mask from before with its plate grown to the whole image, like the new ones."""
    img = Image.open(path).convert("LA")
    box = img.getchannel("A").point(lambda a: 255 if a > 127 else 0).getbbox()
    return img.getchannel("L").crop(box).resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def is_plate(coverage):
    """A filled shape reaching the middle of all four edges."""
    m, e = SIZE // 2, SIZE - 2
    return all(coverage.getpixel(p) > 200 for p in ((m, 1), (m, e), (1, m), (e, m), (m, m)))


def plate_alpha():
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" width="{SIZE}" height="{SIZE}"><rect width="{SIZE}" height="{SIZE}" rx="{RADIUS}" fill="#fff"/></svg>'
    return render(svg, 1.0)


def plated_names(apk):
    """Drawables of [apk] standing on one of the Settings gradient plates."""
    plates = [struct.pack("<I", int(i, 16)) for i, n in apk.names.items() if re.fullmatch(r"drawable/gradient_\w+_diagonal", n)]
    for name, path in apk.files.items():
        if path.endswith(".xml") and name.startswith(("ic_", "help_")):
            data = apk.zip.read(path)
            if any(p in data for p in plates):
                yield name


def main(apk_dir, dest):
    tool = aapt2()
    apks = {os.path.basename(p)[:-4]: Apk(p, tool) for p in sorted(glob.glob(os.path.join(apk_dir, "*.apk")))}
    extract = Extractor(apks)
    with open(os.path.join(dest, "hnt_icons.json")) as f:
        old = json.load(f)

    keys, images = {}, {}                               # glyph bytes → mask name, mask name → glyph
    done = {}                                           # (package, name) → mask name or None

    def stock(package, name):
        """Mask name of a stock icon, None when it has no plate; KeyError when [package] lacks it."""
        apk = apks[package]
        if name not in apk.files:
            raise KeyError(name)
        if (package, name) not in done:
            glyph = fit(extract.glyph(apk, name))
            key = None
            if glyph is not None:
                data = glyph.tobytes()
                key = keys.get(data)
                if key is None:
                    key = name if name not in images else name + "_" + package.rsplit(".", 1)[-1]
                    keys[data], images[key] = key, glyph
            done[package, name] = key
        return done[package, name]

    main_list = set(plated_names(apks[SETTINGS]))
    for name in sorted(main_list):                      # first, so mask names don't depend on the old file
        stock(SETTINGS, name)
    modules, borrowed, kept, dropped = {}, [], [], []
    for module, groups in old["modules"].items():
        sources = [p for p in (module, SETTINGS) if p in apks]
        names = {}
        for mask, files in groups.items():
            found = {}
            for file in files:
                name, ext = os.path.splitext(file)
                for package in sources:
                    try:
                        found[file] = stock(package, name)
                    except KeyError:
                        continue
                    if found[file]:
                        break
            if not any(found.values()):                 # an icon of another app's list entry
                for name, package in ((os.path.splitext(f)[0], p) for f in files for p in apks):
                    if name in apks[package].files and not name.startswith("ic_launcher") and stock(package, name):
                        found[""] = stock(package, name)
                        break
            # Best stand-in for the names no app has: an icon of the main Settings list
            stand_in = collections.Counter({
                k: sum(v == k for v in found.values()) + 100 * any(v == k and f[:-4] in main_list for f, v in found.items())
                for k in found.values() if k
            }).most_common(1)
            for file in files:
                if found.get(file):
                    names[file] = found[file]
                elif file in found and module == SETTINGS:
                    dropped.append(file)                # in the app, but without a plate
                elif stand_in:
                    names[file] = stand_in[0][0]
                    borrowed.append(f"{module}/{file} <- {stand_in[0][0]}")
                else:
                    names[file] = mask
                    kept.append(f"{module}/{file} = {mask}")
        modules[module] = names
    for module, extra in [(SETTINGS, sorted(main_list)), *EXTRA_NAMES.items()]:
        for name in extra:
            key = stock(module, name)
            if key:
                modules[module].setdefault(name + ".png", key)

    folder = os.path.join(dest, "hnt_icons")
    alpha = plate_alpha()
    used = {k for names in modules.values() for k in names.values()}
    # A mask that is kept must not be overwritten by a new one of the same name
    clash = {line.rsplit(" = ", 1)[1] for line in kept} & set(images)
    if clash:
        sys.exit(f"kept masks share a name with new ones: {sorted(clash)}")
    for key in used:
        if key not in images:
            images[key] = full_size(os.path.join(folder, key + ".png"))
        Image.merge("LA", (images[key], alpha)).save(os.path.join(folder, key + ".png"), optimize=True)
    for path in glob.glob(os.path.join(folder, "*.png")):
        if os.path.basename(path)[:-4] not in used:
            os.remove(path)
    out = {
        "dirs": old["dirs"],
        "modules": {
            m: {k: sorted(n for n, v in names.items() if v == k) for k in sorted(set(names.values()))}
            for m, names in sorted(modules.items())
        },
    }
    with open(os.path.join(dest, "hnt_icons.json"), "w") as f:
        json.dump(out, f, separators=(",", ":"), sort_keys=True)
    for title, lines in (("borrowed", borrowed), ("kept old mask", kept), ("dropped, no plate", dropped)):
        print(f"{title} ({len(lines)}):", *lines, sep="\n  ")
    print(len(used), "masks,", sum(len(n) for n in modules.values()), "names in", len(modules), "modules")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
