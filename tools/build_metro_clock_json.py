#!/usr/bin/env python3
"""Builds the Metro lock screen clock layout (app/src/main/assets/keyguard_clock_style_metro.json).

Each row (hour, minute) is a stack of top-level composites, one text widget each: a blank lead
layer (ss04, as SystemUI paints a row's first layer as white glass), then every tone of
metro_clock.ttf (ss01..ss03) COPIES times, since SystemUI caps the clock's alpha at 0.75 or
less and stacked copies add up. HonorColorPack.fillClockJson fills the @...@ placeholders,
@ALIGN@ (the clock and date composites' gravity: START, CENTER or END) and @MARGIN_X@ (their
side margin in dp, keeping a side-aligned clock off the edge) among them. The digit size is
filled there too, from the picked clock size: @FONT_SIZE@ (sp), @ROW@ (a layer's height in dp,
also how far each layer moves up onto the one before it) and @GRID@ / @WHOLE_GRID@ (rows of the
lock screen grid the clock and date take; the app widget sits below them).

With --wide it builds the one-row variant (keyguard_clock_style_metro_wide.json), hour and
minute side by side like Pixel's small clock: a single stack whose layers each hold the hour
and, after it, the minute. Both fit the row at this size, so SystemUI does not shrink them.

Vertical Metro uses styleGridType "4,2", wholeGridType "5.648,2", top-level
"alignment": "@ALIGN@", and top-level "xCoordinate": @X_COORD@ (filled with -1 for CENTER,
0 for START, 2 for END). It omits widget "4" (BATTERY_NOTIFICATION) so SystemUI's
mFrameLayout stays mContainerWidth and RelativeLayout.CENTER_HORIZONTAL centers the clock
cleanly while KgInfoViewContainer manages the battery view; SystemUI scales the clock to
0.75x when notifications reach it. Its "aodScaleRatio": 0.75 matches that scale in Full-Screen
AOD so stacked notifications do not push the clock under the camera cutout, and its
"batteryTopMargin": @BATTERY_TOP@ is computed per size at that scale so the AOD battery/notification
row sits below the date. With --wide, the layout keeps styleGridType "@GRID@,4", wholeGridType
"@WHOLE_GRID@,4", widget "4", "aodScaleRatio": 0.95, "batteryTopMargin": -8, and "xCoordinate": 0.

With --layers 1 or 2 it builds the layouts the other Pixel-style clocks share
(keyguard_clock_style_pixel_mono.json and _duo.json, and their _wide variants), for the fonts of
build_pixel_clock_fonts.py: ss01 (and ss02) are the colour layers, and @STYLE@ in the style name is
the clock's id. With two layers the hour takes @TONE0@ and @TONE1@, the minute @TONE2@ and @TONE3@.

    python3 -I tools/build_metro_clock_json.py app/src/main/assets/keyguard_clock_style_metro.json [copies]
    python3 -I tools/build_metro_clock_json.py --wide app/src/main/assets/keyguard_clock_style_metro_wide.json [copies]
    python3 -I tools/build_metro_clock_json.py --layers 1 [--wide] app/src/main/assets/keyguard_clock_style_pixel_mono[_wide].json
    python3 -I tools/build_metro_clock_json.py --layers 2 [--wide] app/src/main/assets/keyguard_clock_style_pixel_duo[_wide].json
"""
import json, sys
args = sys.argv[1:]
WIDE = "--wide" in args
args = [a for a in args if a != "--wide"]
PIXEL = "--layers" in args
LAYERS = 3
if PIXEL:
    at = args.index("--layers")
    LAYERS = int(args[at + 1])
    del args[at:at + 2]
COPIES = int(args[1]) if len(args) > 1 else 3  # SystemUI caps clock alpha at 0.75; stacked copies add up
FN = "@FONT_FILE@"
NAME = "keyguard_clock_style_" + ("@STYLE@" if PIXEL else "metro") + ("_wide" if WIDE else "")
Z = lambda g: {"isSupportOcclusion": False, "zAxisGroup": g, "occlusionRatio": 0.0}
def layer(cid, wtypes, k, top):
    # k -1: the blank lead layer (ss04); SystemUI draws a row's first layer as white glass
    texts = []
    for i, wtype in enumerate(wtypes):
        # A two-colour clock's minute has its own pair of tones
        second = PIXEL and LAYERS == 2 and "MINUTE" in wtype
        c = "@TONE%d@" % (max(k, 0) + (2 if second else 0))
        after = {"startToStart": "PARENT"} if i == 0 else {"startToEnd": texts[-1]["idStr"]}
        texts.append({"idStr": cid + str(i + 1), "widgetType": wtype, "widgetHeight": "@ROW@", "layoutGravity": "CENTER",
                      "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", **after},
                      "font": FN, "fontColor": c, "gradientColor": c + "," + c, "fontSize": "@FONT_SIZE@",
                      "thickness": 400.0, "textLayoutGravity": "CENTER", "isSupportEditChange": True,
                      "fontFeatureSetting": "ss0%d" % (k + 1 if k >= 0 else 4)})
    return {"idStr": cid, "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "@ALIGN@",
            "layoutGravityMargin": f"@MARGIN_X@,{top},@MARGIN_X@,0", "zAxisParam": Z(1), "constraintLayoutGravity": "@ALIGN@",
            "widgetList": texts}
ROWS = [("SIMPLE_HOUR_WIDGET_TYPE", "SIMPLE_MINUTE_WIDGET_TYPE")] if WIDE else \
    [("SIMPLE_HOUR_WIDGET_TYPE",), ("SIMPLE_MINUTE_WIDGET_TYPE",)]
widgets, ids = [], []
for row, wtypes in enumerate(ROWS):
    for n, k in enumerate([-1] + [k for k in range(LAYERS) for _ in range(COPIES)]):
        cid = str(100 + row * 50 + n)  # clear of the date (2, 21), app (3) and battery (4, 41, 42) ids
        ids.append(cid)
        widgets.append(layer(cid, wtypes, k, "0" if n == 0 else "-@ROW@"))
widgets.append({"idStr": "2", "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "@ALIGN@", "layoutGravityMargin": "@MARGIN_X@,8,@MARGIN_X@,0",
    "zAxisParam": Z(1), "constraintLayoutGravity": "@ALIGN@",
    "widgetList": [{"idStr": "21", "widgetType": "DATE_WEEKDAY_WIDGET_TYPE", "widgetHeight": 25.0, "layoutGravity": "CENTER",
        "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}, "fontColor": "#ffffff",
        "fontSize": 18.0, "thickness": 500.0, "textType": "NORMAL", "textLayoutGravity": "CENTER"}]})
widgets.append({"idStr": "3", "widgetType": "APP_WIDGET_WIDGET_TYPE", "layoutGravity": "START", "layoutGravityMargin": "", "zAxisParam": Z(3),
    "defaultGridPosition": ["0.0,@GRID@.0", "", ""], "defaultGridSize": ["4.0,1.0", "", ""], "gridPosition": "0.0,@GRID@.0"})
if WIDE:
    widgets.append({"idStr": "4", "widgetType": "COMPOSITE_WIDGET_TYPE", "widgetWidth": -3.0, "layoutHeight": -3.0, "layoutGravity": "CENTER",
        "layoutGravityMargin": "0,2,0,0", "zAxisParam": Z(4), "tags": ["BATTERY_NOTIFICATION"], "defaultGridSize": ["4.0,0.648", "", ""],
        "constraintLayoutGravity": "CENTER",
        "widgetList": [{"idStr": "41", "widgetType": "AOD_NOTIFICATIONS_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}},
                       {"idStr": "42", "widgetType": "BATTERY_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToEnd": "41"}}]})
# Placeholders standing for numbers lose their quotes, so the filled layout has numbers there
NUMBERS = lambda text: text.replace('"@ROW@"', "@ROW@").replace('"@FONT_SIZE@"', "@FONT_SIZE@").replace('"@X_COORD@"', "@X_COORD@").replace('"@BATTERY_TOP@"', "@BATTERY_TOP@")
info = {"fileVersion": 2, "styleType": 1, "aodAnimType": "GENERAL", "aodClockStyle": "NORMAL", "aodScaleRatio": 0.95 if WIDE else 0.75,
  "styleName": NAME + "@TAG@", "styleGridType": "@GRID@,4" if WIDE else "4,2",
  "wholeGridType": "@WHOLE_GRID@,4" if WIDE else "5.648,2", "clockWidgetIds": ids,
  "layoutDirection": "VERTICAL", "batteryTopMargin": -8 if WIDE else "@BATTERY_TOP@", "batteryLeftMargin": 0, "keyguardScaleRatio": 1.0, "styleGravity": "CENTER",
  "widgetList": widgets}
top = {"font": FN, "pathFlag": "product_fonts", "path": "@FONT_PATH@", "color": "default_color_picker", "pickedColor": "#ffffffff",
       "thickness": 400, "isSupportBlur": False, "selectStyleName": NAME + "@TAG@", "defaultStyleName": "",
       **({} if WIDE else {"alignment": "@ALIGN@"}),
       "xCoordinate": 0 if WIDE else "@X_COORD@", "yCoordinate": 0, "xDualCoordinate": 0, "yDualCoordinate": 0,
       "selectStyleInfo": NUMBERS(json.dumps(info, separators=(",", ":"))),
       "supportMaskMode": 0, "clockVerticalScale": 1, "layersCoveredByForeground": "[]", "wallpaperStyleOrdinal": 1, "wallpaperDarkMutedColor": ""}
with open(args[0], "w") as f:
    f.write(NUMBERS(json.dumps(top, separators=(",", ":"))))
