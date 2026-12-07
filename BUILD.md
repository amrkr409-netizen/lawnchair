# Building Lawnchair with the liquid glass dock

This repo is a private build of Lawnchair 15.0.0-beta3.0 with a liquid glass dock added on top.
It is built by GitHub Actions, not on a local machine. Everything below is what actually worked.

- Repo: https://github.com/amrkr409-netizen/lawnchair-liquid-glass (private, branch `main`)
- Mirror with the same code: https://github.com/amrkr409-netizen/lawnchair, branch `liquid-glass-dock`
- Last delivered build: commit `3b0e560`, run 47715753236, `app.lawnchair.nightly` 15.Dev.(#4)

## Build

Push to `main`, then dispatch the CI workflow. A push alone does not start it, because the
workflow's `push` trigger only listens for `*-dev` branches.

```
curl -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Accept: application/vnd.github+json" \
  https://api.github.com/repos/amrkr409-netizen/lawnchair-liquid-glass/actions/workflows/443439204/dispatches \
  -d '{"ref":"main"}'
```

`$TOKEN` is a classic PAT with `repo` and `workflow` scopes, stored in the vault item
`GitHub (amrkr409-netizen)`. Fetch it with
`tools vault write-file --key password --name "GitHub (amrkr409-netizen)" --return-channel telegram`
and delete the file after use. The GitHub integration on the agent side is read-only; it cannot
push, fork or dispatch.

Pushing needs the same token:

```
git -c http.extraHeader="Authorization: Basic $(printf '%s:%s' amrkr409-netizen "$TOKEN" | base64 -w0)" \
  push https://github.com/amrkr409-netizen/lawnchair-liquid-glass.git HEAD:refs/heads/main
```

A run takes about 13 minutes. Watch it at
https://github.com/amrkr409-netizen/lawnchair-liquid-glass/actions

## Toolchain

CI (`.github/workflows/ci.yml`, workflow id 443439204):

- ubuntu-latest, JDK 21 (zulu) via `actions/setup-java@v5`
- Gradle 9.3.0 through the wrapper
- Android SDK installed by AGP: compileSdk 36, targetSdk 35, minSdk 26
- `./gradlew spotlessCheck` runs as a separate job and must pass; it rejects badly formatted Kotlin

Local toolchain used for syntax checks only (JDK 17 Temurin, SDK platform 36.1, build-tools 36.1.0,
`local.properties` with `sdk.dir`): enough to `javac` a single Java file against `android.jar`,
not enough to build the APK.

## Artifacts

The CI matrix builds three variants; the artifact names match the task names:

- `assembleLawnWithQuickstepNightlyRelease`: the one to ship, about 17.3 MB, package
  `app.lawnchair.nightly`. Inside the artifact zip it is at
  `lawnWithQuickstepNightly/release/Lawnchair.<versionName>.nightly.release.apk`.
- `assembleLawnWithQuickstepGithubDebug` and `assembleLawnWithQuickstepPlayDebug`: about 42 MB each,
  too large for a 20 MB chat attachment.

Download with `GET /repos/{owner}/{repo}/actions/artifacts/{artifact_id}/zip`.

## Versioning

`versionCode` is a fixed `15_00_02_03_00` (1500020300) in `build.gradle`, so every nightly build
installs over the previous one without uninstalling.

`versionName` is `15.Dev.(#<ciRunNumber>)` for CI builds (`build.gradle` lines 145-150). The number
in brackets is the GitHub Actions run number, not something to set by hand.

CI signs with the debug key: the keystore step only runs when the repo owner is `LawnchairLauncher`.
The APK is for sideloading only.

## Where the dock code lives

- Settings screen: `lawnchair/src/app/lawnchair/ui/preferences/destinations/DockPreferences.kt`.
  The switch is `Liquid glass dock`; the five controls sit inside `ExpandAndShrink` so they only
  show when it is on.
- Preferences: `lawnchair/src/app/lawnchair/preferences/PreferenceManager.kt` (around line 119).
- Drawing: `src/com/android/launcher3/Hotseat.java`:
  - `updateLiquidGlassDock()` sizes the bar from the icons: height is icon height plus the height
    padding, width runs from the first icon centre to the last plus half an icon each side.
  - `iconSizeOf(View)` reads the real icon size from `BubbleTextView.getIcon()`.
  - `buildLiquidGlassDrawable(Rect)` paints the layers into a bitmap: soft shadow, blurred wallpaper
    crop or frost, blue-white body, top sheen, diagonal specular streak, inner bottom shadow, inner
    bevel, outer rim.
  - `glassPath(RectF, float, boolean)` builds the outline, with a squircle variant.
  - `blurredWallpaperCrop()` downscales and upscales the wallpaper; returns null below average luma
    12 so a near-black wallpaper falls back to the frost gradient.
  - `dispatchDraw()` draws the bar behind the icons.
- Strings: `lawnchair/res/values/strings.xml`.

### The six preference keys

| key | type | range | default |
| --- | --- | --- | --- |
| `pref_liquid_glass_dock` | bool | on/off, off by default | `false` |
| `pref_liquid_glass_weight` | int | 0 to 100, step 5, drives body alpha and sheen together | `50` |
| `pref_liquid_glass_height` | int | -10 to 30 dp, step 1, negative is shorter than the icons | `10` |
| `pref_liquid_glass_sides` | int | -12 to 40 dp, step 1 | `14` |
| `pref_liquid_glass_radius` | int | 0 to 48 dp, step 1 | `30` |
| `pref_liquid_glass_squircle` | bool | squircle corners instead of rounded | `false` |

All of them use `recreate`, so changing one restarts the launcher and the dock picks it up.
With the switch off, none of the drawing code runs and the dock behaves exactly like stock.

## What broke, and the fix

- **Local Gradle build dies.** The box had 1993 MB of RAM, one CPU and no swap;
  `:compileLawnWithQuickstepGithubDebugKotlin` either killed the daemon or threw
  `OutOfMemoryError`. Do not retry it locally. Build in CI.
- **Fork Actions are disabled.** A fork of `LawnchairLauncher/lawnchair` will not run workflows
  until the owner clicks "I understand my workflows" in the web UI, and neither the token nor the
  browser could do that. Hence this private repo on the same account, with the upstream tag's tree
  squashed into one commit.
- **Missing submodule.** Without `git submodule update --init` (needs
  `platform_frameworks_libs_systemui`), Gradle configuration fails on `:searchuilib`.
- **Dock read as a flat grey bar.** HokoBlur gave an unusable crop on a dark wallpaper. Replaced
  with a downscale/upscale blur and a luma check that falls back to a frost gradient.
- **Bar far too tall and wide.** It was sized from the dock cell, which is much bigger than the icon
  inside it. Now sized from the icon itself plus the padding, and the padding ranges are centred on
  the shipped values so the bar can shrink as well as grow.
- **Transparent glass is invisible on a black wallpaper.** The look is built from light instead:
  blue-white body, diagonal specular streak, lit inner bevel on top and upper sides with a dark one
  along the bottom, and a soft outer shadow.
- **APK too big to send.** The 42 MB debug variants exceed the 20 MB attachment limit; ship the
  NightlyRelease variant.

## Verifying a build before shipping it

```
aapt2 dump badging <apk> | grep -E '^package:|^application-label:'
unzip -p <apk> classes.dex | strings | grep pref_liquid_glass_weight
```

The first confirms the package and version, the second confirms the new preference keys actually
made it into the compiled app.
