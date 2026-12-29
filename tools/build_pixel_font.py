#!/usr/bin/env python3
"""Builds the theme's Pixel system font (app/src/main/assets/font_pixel.ttf).

The source is the official Google Sans Flex from Google Fonts, which is under the SIL Open Font
License 1.1 (older copies going round in theme packs are not, so don't use those):

    https://github.com/google/fonts/tree/main/ofl/googlesansflex

It is pinned to its rounded look at text size; only the weight axis stays, so bold text is still
drawn by the font. "Google Sans" is a trademark, so the changed font gets a name of its own; the
copyright and licence records are kept, and OFL.txt goes next to it as font_pixel_OFL.txt.

    python3 -I tools/build_pixel_font.py <GoogleSansFlex[...].ttf> <OFL.txt> app/src/main/assets
"""
import shutil
import sys
from pathlib import Path

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

FAMILY = "HonorToolbox Rounded"
PS_NAME = "HonorToolboxRounded"
PINNED = {"ROND": 100, "opsz": 18, "slnt": 0, "wdth": 100, "GRAD": 0}

# Records that name the font. The copyright (0), licence (13, 14) and credits stay as they are.
NAMES = {
    1: FAMILY,
    3: f"{PS_NAME}-Regular",
    4: FAMILY,
    6: f"{PS_NAME}-Regular",
    16: FAMILY,
    25: PS_NAME,
}


def main():
    source, licence, assets = sys.argv[1], sys.argv[2], Path(sys.argv[3])
    font = TTFont(source)
    if "Open Font License" not in (font["name"].getDebugName(13) or ""):
        sys.exit("the source font does not say it is under the Open Font License")
    axes = {a.axisTag for a in font["fvar"].axes}
    font = instancer.instantiateVariableFont(font, {t: v for t, v in PINNED.items() if t in axes})
    for record in font["name"].names:
        if record.nameID in NAMES:
            record.string = NAMES[record.nameID]
    font.save(assets / "font_pixel.ttf")
    shutil.copyfile(licence, assets / "font_pixel_OFL.txt")


if __name__ == "__main__":
    main()
