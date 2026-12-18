#!/usr/bin/env python3
"""Builds the Metro lock screen clock layout (app/src/main/assets/keyguard_clock_style_metro.json).

Each row (hour, minute) is a stack of top-level composites, one text widget each: a blank lead
layer (ss04, as SystemUI paints a row's first layer as white glass), then every tone of
metro_clock.ttf (ss01..ss03) COPIES times, since SystemUI caps the clock's alpha at 0.75 or
less and stacked copies add up. HonorColorPack.fillClockJson fills the @...@ placeholders,
@ALIGN@ (the clock and date composites' gravity: START, CENTER or END) and @MARGIN_X@ (their
side margin in dp, keeping a side-aligned clock off the edge) among them.

With --wide it builds the one-row variant (keyguard_clock_style_metro_wide.json), hour and
minute side by side like Pixel's small clock: a single stack whose layers each hold the hour
and, after it, the minute. Both fit the row at this size, so SystemUI does not shrink them.

    python3 -I tools/build_metro_clock_json.py app/src/main/assets/keyguard_clock_style_metro.json [copies]
    python3 -I tools/build_metro_clock_json.py --wide app/src/main/assets/keyguard_clock_style_metro_wide.json [copies]
"""
import json, sys
args = sys.argv[1:]
WIDE = "--wide" in args
args = [a for a in args if a != "--wide"]
COPIES = int(args[1]) if len(args) > 1 else 3  # SystemUI caps clock alpha at 0.75; stacked copies add up
FN = "@FONT_FILE@"
SIZE, HEIGHT = (120.0, 88.0) if WIDE else (190.0, 140.0)
NAME = "keyguard_clock_style_metro_wide" if WIDE else "keyguard_clock_style_metro"
Z = lambda g: {"isSupportOcclusion": False, "zAxisGroup": g, "occlusionRatio": 0.0}
def layer(cid, wtypes, k, top):
    # k -1: the blank lead layer (ss04); SystemUI draws a row's first layer as white glass
    c = "@TONE%d@" % max(k, 0)
    texts = []
    for i, wtype in enumerate(wtypes):
        after = {"startToStart": "PARENT"} if i == 0 else {"startToEnd": texts[-1]["idStr"]}
        texts.append({"idStr": cid + str(i + 1), "widgetType": wtype, "widgetHeight": HEIGHT, "layoutGravity": "CENTER",
                      "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", **after},
                      "font": FN, "fontColor": c, "gradientColor": c + "," + c, "fontSize": SIZE,
                      "thickness": 400.0, "textLayoutGravity": "CENTER", "isSupportEditChange": True,
                      "fontFeatureSetting": "ss0%d" % (k + 1 if k >= 0 else 4)})
    return {"idStr": cid, "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "@ALIGN@",
            "layoutGravityMargin": f"@MARGIN_X@,{top},@MARGIN_X@,0", "zAxisParam": Z(1), "constraintLayoutGravity": "@ALIGN@",
            "widgetList": texts}
GRID = 2 if WIDE else 5  # rows of the 4-column grid the clock and date take; the app widget sits below
ROWS = [("SIMPLE_HOUR_WIDGET_TYPE", "SIMPLE_MINUTE_WIDGET_TYPE")] if WIDE else \
    [("SIMPLE_HOUR_WIDGET_TYPE",), ("SIMPLE_MINUTE_WIDGET_TYPE",)]
widgets, ids = [], []
for row, wtypes in enumerate(ROWS):
    for n, k in enumerate([-1] + [k for k in range(3) for _ in range(COPIES)]):
        cid = str(100 + row * 50 + n)  # clear of the date (2, 21), app (3) and battery (4, 41, 42) ids
        ids.append(cid)
        widgets.append(layer(cid, wtypes, k, 0 if n == 0 else -int(HEIGHT)))
widgets.append({"idStr": "2", "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "@ALIGN@", "layoutGravityMargin": "@MARGIN_X@,8,@MARGIN_X@,0",
    "zAxisParam": Z(1), "constraintLayoutGravity": "@ALIGN@",
    "widgetList": [{"idStr": "21", "widgetType": "DATE_WEEKDAY_WIDGET_TYPE", "widgetHeight": 25.0, "layoutGravity": "CENTER",
        "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}, "fontColor": "#ffffff",
        "fontSize": 18.0, "thickness": 500.0, "textType": "NORMAL", "textLayoutGravity": "CENTER"}]})
widgets.append({"idStr": "3", "widgetType": "APP_WIDGET_WIDGET_TYPE", "layoutGravity": "START", "layoutGravityMargin": "", "zAxisParam": Z(3),
    "defaultGridPosition": [f"0.0,{GRID:.1f}", "", ""], "defaultGridSize": ["4.0,1.0", "", ""], "gridPosition": f"0.0,{GRID:.1f}"})
widgets.append({"idStr": "4", "widgetType": "COMPOSITE_WIDGET_TYPE", "widgetWidth": -3.0, "layoutHeight": -3.0, "layoutGravity": "CENTER",
    "layoutGravityMargin": "0,2,0,0", "zAxisParam": Z(4), "tags": ["BATTERY_NOTIFICATION"], "defaultGridSize": ["4.0,0.648", "", ""],
    "constraintLayoutGravity": "CENTER",
    "widgetList": [{"idStr": "41", "widgetType": "AOD_NOTIFICATIONS_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}},
                   {"idStr": "42", "widgetType": "BATTERY_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToEnd": "41"}}]})
info = {"fileVersion": 2, "styleType": 1, "aodAnimType": "GENERAL", "aodClockStyle": "NORMAL", "aodScaleRatio": 0.95,
  "styleName": NAME + "@TAG@", "styleGridType": f"{GRID},4", "wholeGridType": f"{GRID + 1.648:g},4", "clockWidgetIds": ids,
  "layoutDirection": "VERTICAL", "batteryTopMargin": -8, "batteryLeftMargin": 0, "keyguardScaleRatio": 1.0, "styleGravity": "CENTER",
  "widgetList": widgets}
top = {"font": FN, "pathFlag": "product_fonts", "path": "@FONT_PATH@", "color": "default_color_picker", "pickedColor": "#ffffffff",
       "thickness": 400, "isSupportBlur": False, "selectStyleName": NAME + "@TAG@", "defaultStyleName": "",
       "xCoordinate": 0, "yCoordinate": 0, "xDualCoordinate": 0, "yDualCoordinate": 0, "selectStyleInfo": json.dumps(info, separators=(",", ":")),
       "supportMaskMode": 0, "clockVerticalScale": 1, "layersCoveredByForeground": "[]", "wallpaperStyleOrdinal": 1, "wallpaperDarkMutedColor": ""}
with open(args[0], "w") as f:
    f.write(json.dumps(top, separators=(",", ":")))
