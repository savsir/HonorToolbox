# Honor Toolbox

Tweaks for Honor phones running MagicOS (and older Magic UI / EMUI builds), in one Material 3
Expressive app. Everything runs through [Shizuku](https://shizuku.rikka.app/): no root and no PC.

The app is in English and Turkish; it follows the phone's language, or the per-app language
in Android 13+ settings. Strings live in `app/src/main/res/values*/strings.xml`.

## Features

**Theme and look**
- Live wallpaper on the lock screen, the home screen or both (from LockLive)
- Theme creator: accent, card, page, bar and floating colours, plus control center tiles and
  Settings icons, each with a light and a dark variant
- Live preview of the Settings screen and the control center
- Name, save, export and share themes as `.htbtheme` files (JSON)
- System accent colour as a runtime overlay (`cmd overlay fabricate`, Android 12+)
- Honor theme (.hnt) for Honor's own apps, which ignore Monet: quick settings tiles, switches and
  progress bars, the bottom tab bar and other blue accents, each optional, in the theme's colours.
  Colour names come from `app/src/main/assets/hnt_colors.json`, made from a known-good theme with
  `tools/extract_hnt_colors.py`; the theme is copied to Theme Manager's folder to apply there
- Day and night Honor theme: two .hnt themes from Theme Manager's folder switch on their own, at set
  times or with dark mode, without opening Theme Manager. A helper run with `app_process` calls
  MagicOS's `android.hwtheme.HwThemeManager.installHwTheme` (it only asks for permissions the shell
  holds) with the theme's `/data/media/0/...` path, then `updateConfiguration()`. Like Theme Manager, it
  first merges the theme's status bar icons into its `com.android.systemui` module

**System**
- Performance mode (`system/SmartModeStatus`) with a Quick Settings tile
- Glass transparency (`system/transparency_value`) from 0 to 127; the system's own slider stops at 100
- Island light (Android 13+): a coloured wave around Honor's own live island when it appears and when
  it opens. A helper run with `app_process` follows the island through a few SystemUI log tags and draws
  an AGSL light on a surface of its own; the colours can come from the island itself (music cover,
  Honor's colour for it or the app icon). No accessibility service, overlay permission or screenshot
  (measured on MagicOS 11)
- Network and location: VoLTE / IMS, preferred network type (5G) and A-GPS / SUPL
- Hide the HD+ (VoLTE / Wi-Fi calling) status bar icon. The only feature that needs root, and only while
  changing it: a helper run as the system user stores a carrier config override that survives a reboot
- Honor's own call recorder (`enable_record_auto_key`), behind a legal notice
- System update blocker: `pm disable-user` on `com.hihonor.ouc` (new Honor) or
  `com.huawei.android.hwouc` (older Honor/Huawei), undone with `pm enable`

**Privacy and apps**
- Privacy and ads on one screen: ads and recommendation switches, telemetry and log upload
  services, one button for every recommended "off", and a shortcut to the personalised ads (OAID)
  switch: `com.hihonor.id/.oaid.ui.IntelligentRecommendActivity` (verified on MagicOS 10)
- Debloat: Honor packages in safe / medium / risky tiers; critical packages, the launcher and
  keyboard are locked. Packages are disabled or removed for user 0 only, so everything can be
  restored. A "China-only" filter (on by default on China ROMs) narrows the list to China-only apps.
  The apps you turned off can be exported as a list and applied on another phone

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
- Shizuku setup and after-reboot assistant with MagicOS-specific steps (home screen menu)
- In-app update (home screen menu) from GitHub releases; the APK is installed only if its SHA-256 matches

## Confidence of keys

Many MagicOS keys are undocumented and change between versions. Each database entry is marked
**verified**, **community**, **unverified** (known from Huawei/EMUI or by name) or **mine** (found
with the setting hunter). Unverified entries are shown only when the key or package exists on the
phone. Every settings write is read back, and the command log (terminal icon) shows each command
and its output. The last 200 commands are kept across restarts and can be shared as a report with
the phone model and system version.

Commands run in a Shizuku user service that stays bound while the app runs; on Shizuku older than
API 10 the app falls back to `Shizuku.newProcess`.

## Contributing keys

Find a key with the setting hunter and add it to your database. Then, in *Advanced tools >
Settings list*, tap *Propose what I found on GitHub* (or the link icon on one key): it opens a new
issue with the keys and the phone filled in, for you to check and send. You can also export them
with *Share what I found* and open a pull request that adds them to `database/keys-community.json`.

## Releases

The updater reads `releases/latest` of `savsir/HonorToolbox` (see `GITHUB_REPO` in
`app/build.gradle.kts`). It takes the expected hash from the asset digest GitHub computes on
upload, from a `<apk>.sha256` asset, or from a `SHA-256: <hex>` line in the release notes.

## Building

Open the project in Android Studio, or:

```bash
./gradlew assembleDebug
```

Release builds are signed with the keystore described in `keystore.properties` (see
`keystore.properties.example`) or the `SIGNING_*` environment variables, and fall back to the debug
key otherwise.

Requirements: Android 8.0 (API 26) or newer; runtime overlays need Android 12.
