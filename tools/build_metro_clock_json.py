#!/usr/bin/env python3
"""Builds the Metro lock screen clock layout (app/src/main/assets/keyguard_clock_style_metro.json).

Each row (hour, minute) is a stack of top-level composites, one text widget each: a blank lead
layer (ss04, as SystemUI paints a row's first layer as white glass), then every tone of
metro_clock.ttf (ss01..ss03) COPIES times, since SystemUI caps the clock's alpha at 0.75 or
less and stacked copies add up. HonorColorPack.fillClockJson fills the @...@ placeholders.

    python3 -I tools/build_metro_clock_json.py app/src/main/assets/keyguard_clock_style_metro.json [copies]
"""
import json, sys
COPIES = int(sys.argv[2]) if len(sys.argv) > 2 else 3  # SystemUI caps clock alpha at 0.75; stacked copies add up
FN = "@FONT_FILE@"
SIZE, HEIGHT = 190.0, 140.0
Z = lambda g: {"isSupportOcclusion": False, "zAxisGroup": g, "occlusionRatio": 0.0}
def layer(cid, wtype, k, top):
    # k -1: the blank lead layer (ss04); SystemUI draws a row's first layer as white glass
    c = "@TONE%d@" % max(k, 0)
    return {"idStr": cid, "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "CENTER",
            "layoutGravityMargin": f"0,{top},0,0", "zAxisParam": Z(1), "constraintLayoutGravity": "CENTER",
            "widgetList": [{"idStr": cid + "1", "widgetType": wtype, "widgetHeight": HEIGHT, "layoutGravity": "CENTER",
                            "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"},
                            "font": FN, "fontColor": c, "gradientColor": c + "," + c, "fontSize": SIZE,
                            "thickness": 400.0, "textLayoutGravity": "CENTER", "isSupportEditChange": True,
                            "fontFeatureSetting": "ss0%d" % (k + 1 if k >= 0 else 4)}]}
widgets, ids = [], []
for row, wtype in enumerate(("SIMPLE_HOUR_WIDGET_TYPE", "SIMPLE_MINUTE_WIDGET_TYPE")):
    for n, k in enumerate([-1] + [k for k in range(3) for _ in range(COPIES)]):
        cid = str(100 + row * 50 + n)  # clear of the date (2, 21), app (3) and battery (4, 41, 42) ids
        ids.append(cid)
        widgets.append(layer(cid, wtype, k, 0 if n == 0 else -int(HEIGHT)))
widgets.append({"idStr": "2", "widgetType": "COMPOSITE_WIDGET_TYPE", "layoutGravity": "CENTER", "layoutGravityMargin": "0,8,0,0",
    "zAxisParam": Z(1), "constraintLayoutGravity": "CENTER",
    "widgetList": [{"idStr": "21", "widgetType": "DATE_WEEKDAY_WIDGET_TYPE", "widgetHeight": 25.0, "layoutGravity": "CENTER",
        "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}, "fontColor": "#ffffff",
        "fontSize": 18.0, "thickness": 500.0, "textType": "NORMAL", "textLayoutGravity": "CENTER"}]})
widgets.append({"idStr": "3", "widgetType": "APP_WIDGET_WIDGET_TYPE", "layoutGravity": "START", "layoutGravityMargin": "", "zAxisParam": Z(3),
    "defaultGridPosition": ["0.0,5.0", "", ""], "defaultGridSize": ["4.0,1.0", "", ""], "gridPosition": "0.0,5.0"})
widgets.append({"idStr": "4", "widgetType": "COMPOSITE_WIDGET_TYPE", "widgetWidth": -3.0, "layoutHeight": -3.0, "layoutGravity": "CENTER",
    "layoutGravityMargin": "0,2,0,0", "zAxisParam": Z(4), "tags": ["BATTERY_NOTIFICATION"], "defaultGridSize": ["4.0,0.648", "", ""],
    "constraintLayoutGravity": "CENTER",
    "widgetList": [{"idStr": "41", "widgetType": "AOD_NOTIFICATIONS_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToStart": "PARENT"}},
                   {"idStr": "42", "widgetType": "BATTERY_WIDGET_TYPE", "layoutGravity": "END", "layoutGravityMargin": "", "position": {"margin": "0,0,0,0", "startToEnd": "41"}}]})
info = {"fileVersion": 2, "styleType": 1, "aodAnimType": "GENERAL", "aodClockStyle": "NORMAL", "aodScaleRatio": 0.95,
  "styleName": "keyguard_clock_style_metro@TAG@", "styleGridType": "5,4", "wholeGridType": "6.648,4", "clockWidgetIds": ids,
  "layoutDirection": "VERTICAL", "batteryTopMargin": -8, "batteryLeftMargin": 0, "keyguardScaleRatio": 1.0, "styleGravity": "CENTER",
  "widgetList": widgets}
top = {"font": FN, "pathFlag": "product_fonts", "path": "@FONT_PATH@", "color": "default_color_picker", "pickedColor": "#ffffffff",
       "thickness": 400, "isSupportBlur": False, "selectStyleName": "keyguard_clock_style_metro@TAG@", "defaultStyleName": "",
       "xCoordinate": 0, "yCoordinate": 0, "xDualCoordinate": 0, "yDualCoordinate": 0, "selectStyleInfo": json.dumps(info, separators=(",", ":")),
       "supportMaskMode": 0, "clockVerticalScale": 1, "layersCoveredByForeground": "[]", "wallpaperStyleOrdinal": 1, "wallpaperDarkMutedColor": ""}
with open(sys.argv[1], "w") as f:
    f.write(json.dumps(top, separators=(",", ":")))
