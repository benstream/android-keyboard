# benboard

benboard is a modified version of [FUTO Keyboard](https://keyboard.futo.tech/), made by [benstream](https://github.com/benstream) for personal use. It keeps FUTO Keyboard's offline, privacy-respecting base and changes the main typing view to closely match the Microsoft SwiftKey layout and dark theme used on my phone: the SwiftKey hint map, uppercase letter labels, number row, bottom-row order, "Microsoft SwiftKey" spacebar label, centred hints, key gaps, rounded dark keys, and the suggestion bar.

**This is an unofficial fork.** It is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation. "FUTO" and "SwiftKey" are used only to describe what this fork is based on and what it is styled after.

## Download and install

The APK is built on GitHub Actions by the [Build benboard APK](.github/workflows/build-benboard-apk.yml) workflow. Open the latest successful run on the [Actions page](https://github.com/benstream/android-keyboard/actions), download the `benboard` artifact, unzip it, and install `benboard.apk` on an arm64 Android phone.

benboard uses the application ID `io.github.benstream.benboard`, so it installs beside the official FUTO Keyboard (and beside the official nightly) without replacing it. After installing:

1. Open Android Settings → System → Languages & input → On-screen keyboard → Manage on-screen keyboards.
2. Turn on **benboard**.
3. Switch to **benboard** from the keyboard switcher or the input method picker.

On first launch for an English locale, benboard selects the **SwiftKey** layout and the **SwiftKey Dark** theme automatically. Both are built into the app; no layout or theme files need to be imported. FUTO's other layouts and themes are still available in Settings → Languages and Settings → Themes.

## Changes from FUTO Keyboard

Based on FUTO Keyboard `master` at commit [`d1a27c820`](https://github.com/futo-org/android-keyboard/commit/d1a27c820908d7eccdf2758dea832b0b40c0d2c8) (2026-12-24). Later versions of benboard should add a new subsection here describing what changed from the previous version.

### Version 1 (2026-12-24)

- Added a built-in **SwiftKey** layout (`java/assets/swiftkey/swiftkey_parity.yaml`): SwiftKey hint map (`Q% W^ E~ R| T[ Y] U< I> O{ P}` / `A@ S# D& F* G- H+ J= K( L)` / `Z_ X$ C" V' B: N; M/`), uppercase labels while typing lowercase, number row with no hints, bottom row order `123`, emoji, comma, space, period, Enter, "Microsoft SwiftKey" space label, mic hint above comma, and `,!?` period hint.
- Added a built-in **SwiftKey Dark** theme: `#141414` keyboard background, `#232323` keys, white letters and icons, `#777777` key hints, `#949494` secondary text (space label and non-centre suggestions), rounded corners, centred hints, and a dark rounded-rectangle Enter key.
- Made the SwiftKey layout and theme the defaults for English on a fresh install; FUTO's other layouts and themes remain selectable.
- Source changes for the main typing view: 6 dp horizontal and 7 dp vertical key gaps, 49 dp suggestion bar, no suggestion separators, the centre prediction always emphasised, a plain up-chevron expand button without the circle, no pinned microphone action by default, Enter key using the key colour and corner radius, grey spacebar label positioned lower, centred hints aligned with SwiftKey, and the `123` key sized to match.
- Added the `swiftkey` product flavor with application ID `io.github.benstream.benboard`, app name **benboard**, arm64-v8a only, and FUTO's update checking disabled so it never offers an official FUTO build.
- Added a GitHub Actions workflow that builds and uploads `benboard.apk`.
- Added the modified-software notice to this README and to the in-app About/Credits and Settings home screens.
- Replaced upstream download, signing, and issue-reporting text in this README so this fork's APK is not mistaken for an official FUTO build.

## Licence and notices

**Modified software notice.** benboard is a modified copy of FUTO Keyboard. The original FUTO Keyboard is Copyright FUTO Holdings, Inc. and is licensed under the [FUTO Source First License 1.1-kb](LICENSE.md). This fork is distributed free of charge for non-commercial use, keeps FUTO's copyright, licence and attribution notices, and leaves FUTO's payment functionality in place. The original [NOTICE](NOTICE) file is retained.

FUTO Keyboard itself is a fork of [LatinIME, The Android Open-Source Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME), with significant changes made by FUTO. See the in-app Credits screen for FUTO's credits and third-party notices.

## Reporting issues

Report bugs in **this fork** at [https://github.com/benstream/android-keyboard/issues](https://github.com/benstream/android-keyboard/issues). Please do not send benboard bugs to FUTO; the upstream project has its own issue tracker and asks for no AI-generated pull requests or issues.

## Building

When cloning the repository, you must perform a recursive clone to fetch all dependencies:
```
git clone --recursive https://github.com/benstream/android-keyboard.git
```
If you forgot to specify recursive clone, use this to fetch submodules:
```
git submodule update --init --recursive
```
You can then open the project in Android Studio and build it that way, or use gradle commands:
```
./gradlew assembleSwiftkeyDebug
./gradlew testSwiftkeyDebugUnitTest
```
The GitHub Actions workflow runs both and uploads the APK as the `benboard` artifact. The build needs JDK 21, Android SDK platform 37.1, build-tools 37.0.0, NDK 28.2.13676358, and CMake 3.22.1.

## APK signing

This fork's APK is **not** signed with FUTO's official signing key. It is signed with the debug keystore already present in the upstream repository (`java/shared.keystore`), so Android treats it as a separate app from the official FUTO Keyboard. FUTO's official signing key fingerprints apply only to official FUTO builds and are not reproduced here; verify official builds through FUTO's own channels.

## Layouts

The SwiftKey layout lives in `java/assets/swiftkey/` in this repository, outside the `java/assets/layouts` submodule. FUTO's layouts are in the [layouts repo](https://github.com/futo-org/futo-keyboard-layouts); the layouts and themes submodules are unchanged.

## Maven repository

FUTO's maven repository is used for a few customized dependencies and libraries. The source code for each one is available on FUTO's [Forgejo](https://code.futo.org/keyboard/-/packages).
