#!/usr/bin/env python3
"""Builds the Settings icon templates (app/src/main/assets/hnt_icons/) from a MagicOS theme (.hnt).

The theme must draw its Settings list icons as a solid plate of one colour with a white glyph
(Dark_Olive.hnt does). Each distinct image becomes a grey + alpha mask: grey is how far a pixel is
from the plate towards white (0 = plate, 255 = glyph), alpha is kept. The app paints the plate in
the user's colour when it builds a theme. `hnt_icons.json` lists, per package module, which mask
goes under which drawable names; the app writes every name in every folder of `dirs`.

    python3 -I tools/extract_hnt_icons.py /path/to/Dark_Olive.hnt app/src/main/assets

"""
import collections
import hashlib
import io
import json
import os
import sys
import zipfile

from PIL import Image

SKIP_FILES = {"progress_loading.png"}

# Stock files under drawable-night-v8 / -night-hdpi-v8 are looked up without the -vN suffix
DIRS = [
    "res/drawable", "res/drawable-hdpi", "res/drawable-xxhdpi",
    "res/drawable-night", "res/drawable-night-hdpi", "res/drawable-night-xxhdpi",
]



def mask(data):
    img = Image.open(io.BytesIO(data)).convert("RGBA")
    px = list(img.get_flattened_data())
    plate = collections.Counter(p[:3] for p in px if p[3] == 255).most_common(1)[0][0]
    out = []
    for r, g, b, a in px:
        t = sum((c - p) / (255 - p) if p < 255 else 1.0 for c, p in zip((r, g, b), plate)) / 3
        out.append((round(max(0.0, min(1.0, t)) * 255), a))
    m = Image.new("LA", img.size)
    m.putdata(out)
    return m


def main(src, dest):
    theme = zipfile.ZipFile(src)
    masks = {}       # image md5 → key (first name)
    modules = {}
    os.makedirs(os.path.join(dest, "hnt_icons"), exist_ok=True)
    for module in sorted(theme.namelist()):
        try:
            inner = zipfile.ZipFile(io.BytesIO(theme.read(module)))
        except (zipfile.BadZipFile, KeyError):
            continue
        if module == "icons":
            continue
        names = {}
        for path in sorted(inner.namelist()):
            name = path.rsplit("/", 1)[-1]
            if not name.lower().endswith((".png", ".webp")) or name in SKIP_FILES or name in names:
                continue
            data = inner.read(path)
            digest = hashlib.md5(data).hexdigest()
            if digest not in masks:
                key = os.path.splitext(name)[0]
                masks[digest] = key
                mask(data).save(os.path.join(dest, "hnt_icons", key + ".png"), optimize=True)
            names[name] = masks[digest]
        if names:
            modules[module] = names
    out = {
        "dirs": DIRS,
        "modules": {
            m: {k: sorted(n for n, v in names.items() if v == k) for k in sorted(set(names.values()))}
            for m, names in sorted(modules.items())
        },
    }
    with open(os.path.join(dest, "hnt_icons.json"), "w") as f:
        json.dump(out, f, separators=(",", ":"), sort_keys=True)
    print(len(masks), "masks,", sum(len(n) for n in modules.values()), "names in", len(modules), "modules")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
