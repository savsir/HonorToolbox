# Honor Toolbox

Tweaks for Honor phones running MagicOS 10 and 11, in one Material 3 Expressive app. Everything runs
through [Shizuku](https://shizuku.rikka.app/): no PC, and no root except for a few extras, marked
below.

The app is in English and Turkish; it follows the phone's language, or the per-app language
in the system settings. Strings live in `app/src/main/res/values*/strings.xml`.

Support and bug reports: [t.me/honortoolbox](https://t.me/honortoolbox) on Telegram.

## Screenshots

| Home | System colour (Monet) | Honor theme |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home.jpg" width="250" alt="Home screen"> | <img src="docs/screenshots/monet.jpg" width="250" alt="System colour (Monet) screen"> | <img src="docs/screenshots/honor-theme.jpg" width="250" alt="Honor theme screen"> |
| **Island light** | **Day and night theme** | **Volume key track skip** |
| <img src="docs/screenshots/island-light.jpg" width="250" alt="Island light screen"> | <img src="docs/screenshots/day-night-theme.jpg" width="250" alt="Day and night theme screen"> | <img src="docs/screenshots/volume-key-skip.jpg" width="250" alt="Volume key track skip screen"> |

## Tested device

- Phone: Honor Magic 8 Pro
- System: MagicOS 11
- Security patch: November 2026

## Features

**Theme and look**
- Live wallpaper on the lock screen, the home screen or both (from LockLive)
- System colour (Monet): a seed colour from the wallpaper or your own, in five palette
  styles, for Google and Material You apps. Without root it goes through Android's own theme setting;
  exact colours as runtime overlays need Shizuku running as root
- Honor theme (.hnt) for Honor's own apps, which ignore Monet. The app builds it with live previews and
  copies it to Theme Manager's folder to apply there. It can carry:
  - Colours by area: quick settings tiles and sliders, switches, progress bars, tabs, floating buttons,
    Settings icons, buttons and links. Each area can follow the main colour, take a harmony suggestion
    or its own colour, or be left out. The control center has light, dark and vivid tones
  - App icons: every installed app redrawn in one shape and colour, with the app's own monochrome icon
    when it has one. Apps installed later are cut to the same shape
  - Lock screen clock: Honor's stock clock, a compact single line, or one of six Pixel-style clocks
    (Metro, overlap, bubble, handwritten, serif, stencil) with layout, alignment and size
    options
  - Status bar icons: the phone's own or Pixel's
  - Wallpaper: the current one or an image from the gallery
- Theme refresh suggestion: a notification when the wallpaper's colours change
- Shared theme files (`.htbtheme`, JSON) open in an editor to preview, change and export
- Day and night Honor theme: two .hnt themes from Theme Manager's folder switch on their own, at set
  times or with dark mode, without opening Theme Manager. A helper run with `app_process` calls
  MagicOS's `android.hwtheme.HwThemeManager.installHwTheme` (it only asks for permissions the shell
  holds) with the theme's `/data/media/0/...` path, then `updateConfiguration()`. Like Theme Manager, it
  first merges the theme's status bar icons into its `com.android.systemui` module

**System**
- Quick Settings tiles: performance mode (`system/SmartModeStatus`), and Honor's notification history,
  which has no shortcut of its own
- Volume key track skip: with the screen off and music playing, hold volume up for the next song and
  volume down for the previous one; a short press still changes the volume. A helper run with
  `app_process` reads the volume keys, and the long-press time is adjustable
- Glass transparency (`system/transparency_value`) from 0 to 127; the system's own slider stops at 100
- All-day always-on display (`secure/aod_display_mode` = 2), also on phones where Honor hides the option
  (bit 8 of `msc.aod.aod_support_feature`). Those phones go back to "tap to show" at every boot; the app
  sets it again once Shizuku runs
- Island light: a coloured wave around Honor's own live island when it appears and when
  it opens. A helper run with `app_process` follows the island through a few SystemUI log tags and draws
  an AGSL light on a surface of its own; the colours can come from the island itself (music cover,
  Honor's colour for it or the app icon). No accessibility service, overlay permission or screenshot
  (measured on MagicOS 11)
- Notification effect: an effect around the front camera or along the screen's edges, each with several
  animations to choose from (wave, orbit, breathing, echo, sparkle, fireworks…), when chosen apps post a notification, for all of an app's categories with a sound or only for chosen ones. A helper run with
  `app_process` reads which app posted one from the event log and the category from
  `dumpsys notification --proto`, neither of which holds the text; no notification access. Optionally also on the always-on display and, as an experiment, while the
  screen is off, without waking the phone
- Network and location: VoLTE / IMS, preferred network type (5G) and A-GPS / SUPL
- Wi-Fi scan throttling switch, which MagicOS removed from developer options
- Hide the HD+ (VoLTE / Wi-Fi calling) status bar icon. Needs root, but only while
  changing it: a helper run as the system user stores a carrier config override that survives a reboot
- System update blocker: `pm disable-user` on `com.hihonor.ouc`, undone with
  `pm enable`

**Privacy and apps**
- Privacy and ads on one screen: ads and recommendation switches, telemetry and log upload
  services, and a shortcut to the personalised ads (OAID) switch:
  `com.hihonor.id/.oaid.ui.IntelligentRecommendActivity` (verified on MagicOS 10)
- Debloat: Honor packages in safe / medium / risky tiers; critical packages, the launcher and
  keyboard are locked. Packages are disabled or removed for user 0 only, so everything can be
  restored. A "China-only" filter (on by default on China ROMs) narrows the list to China-only apps.
  The apps you turned off can be exported as a list and applied on another phone
- Work profile (experimental, not directly tested): creates one if the phone has none
  (`pm create-user --managed`), or uses the existing one, and adds or removes second copies of
  installed apps with their own data and accounts (`pm install-existing`). Warns before adding root
  and Shizuku tools, which apps in the profile could then detect

**Advanced**
- Setting hunter: snapshot the settings tables, change a setting in the system UI, see which key
  changed
- Key database: bundled, community (downloaded from `database/keys-community.json`) and your own
- Compatibility scan: only what exists on this model and MagicOS version is shown

**Backup and restore**
- Every settings write and package change goes into a change journal with its original value
- Changes a system update or reset undid are detected; a home screen card re-applies them
- Optional automatic re-apply: after a reboot or system update, reset changes are put back as soon
  as Shizuku is ready (at boot with root, otherwise when Shizuku is started) and a notification
  reports the result
- Undo one change or all of them, back to the state before the app first touched it
- Export and import a backup file (JSON) with the journal, saved themes and your own keys; on
  import, protected packages and packages missing on the phone are skipped

**Infrastructure**
- Shizuku setup and after-reboot assistant with MagicOS-specific steps (in Settings)
- In-app update (in Settings) from GitHub releases; the APK is installed only if its SHA-256 and
  signing certificate match

## Support and bug reports

Ask for help or report a bug in the Telegram channel [t.me/honortoolbox](https://t.me/honortoolbox);
the app links to it in *Settings* and *About*. For a bug, add the phone details from *About > Copy
device info* and, if a command failed, the report shared from the command log.

## Theme assets

The scripts in `tools/` generate the Honor theme's files in `app/src/main/assets`:
- `extract_hnt_colors.py`: colour names (`hnt_colors.json`), from a known-good theme
- `extract_hnt_icons.py`: Settings icon masks (`hnt_icons/`, `hnt_icons.json`), from the phone's own apps
- `build_metro_font.py` and `build_metro_clock_json.py`: the Metro clock's font and layouts; the second
  also makes the layouts the other Pixel-style clocks share
- `build_pixel_clock_fonts.py`: the digits of those clocks (`clock_*.ttf`), drawn for this project
- `build_pixel_font.py`: the Pixel system font (`font_pixel.ttf`), a changed version of
  [Google Sans Flex](https://github.com/google/fonts/tree/main/ofl/googlesansflex) under the SIL Open
  Font License 1.1 (`font_pixel_OFL.txt`); it is not covered by this project's MIT licence

## Building

Open the project in Android Studio, or:

```bash
./gradlew assembleDebug
```

Release builds are signed with the keystore described in `keystore.properties` (see
`keystore.properties.example`) or the `SIGNING_*` environment variables, and fall back to the debug
key otherwise.
