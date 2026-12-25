# benboard

benboard is an unofficial, modified version of [FUTO Keyboard](https://keyboard.futo.tech/), made by [benstream](https://github.com/benstream) for personal use and to share with friends.

**FUTO made the keyboard.** FUTO Keyboard is the offline, privacy-respecting keyboard underneath benboard, including offline predictions, swipe typing, voice typing, layouts, themes, and the rest of the app. benboard does not claim any of that work.

**benboard changes how it looks and adds a few features.** It restyles the main typing view to closely match the Microsoft SwiftKey layout and dark theme used on my phone: the SwiftKey hint map, lowercase letters that capitalise with Shift or Caps Lock, number row, bottom-row order, "benboard" spacebar label, centred hints, key gaps, rounded dark keys, the suggestion bar, SwiftKey-style symbols pages, and SwiftKey-style key pop-ups. On top of FUTO Keyboard it adds quick prediction insert, Incognito Mode, clipboard shortcuts, pinned clip reordering, and importing learned words from SwiftKey's `vocabulary.txt`.

**This is an unofficial fork.** It is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation. "FUTO" and "SwiftKey" are used only to describe what this fork is based on and what it is styled after.

## Download and install

Signed release APKs are on the [Releases page](https://github.com/benstream/benboard/releases). Release APKs are signed with a private release key and install as updates over earlier releases.

Test builds are built on GitHub Actions by the [Build benboard APK](.github/workflows/build-benboard-apk.yml) workflow. Open the latest successful run on the [Actions page](https://github.com/benstream/benboard/actions), download the `benboard` artifact, unzip it, and install `benboard.apk` on an arm64 Android phone. Test builds use a different signing key from releases, so uninstall one before installing the other.

benboard uses the application ID `io.github.benstream.benboard`, so it installs beside the official FUTO Keyboard (and beside the official nightly) without replacing it. After installing:

1. Open Android Settings → System → Languages & input → On-screen keyboard → Manage on-screen keyboards.
2. Turn on **benboard**.
3. Switch to **benboard** from the keyboard switcher or the input method picker.

On first launch for an English locale, benboard selects the **SwiftKey** layout and the **SwiftKey Dark** theme automatically. Both are built into the app; no layout or theme files need to be imported. FUTO's other layouts and themes are still available in Settings → Languages & Models and Settings → Themes.

benboard is a dark keyboard: a near-black background, rounded dark-grey keys with small gaps, white letters and icons, and small grey symbols above the letters (for example `%` above Q and `*` above F). It has a number row at the top, a suggestion bar with three word predictions above the keys, and a bottom row with `123`, emoji, comma, a space bar labelled "benboard", period, and Enter. Swipe typing and offline word predictions work the same way as in FUTO Keyboard. Voice typing adds live dictation: hold the comma key (the microphone hint above it) and words appear in the text box as you speak; tap **Stop** in the suggestion bar or hold the comma key again to stop. With **Show words while you speak** switched off in Settings → Voice Input, voice typing uses the regular voice window instead. Dictation is faster on most phones from about 2018 on. Pressing a key while speaking can leave a wrong word or a few wrong words at that spot.

There are no automatic updates: come back to the [Releases page](https://github.com/benstream/benboard/releases) to download newer versions, which install as updates over earlier releases. Voice typing works offline with the built-in English model; larger voice models are available from FUTO at [keyboard.futo.tech/voice-input-models](https://keyboard.futo.tech/voice-input-models) and can be imported from Settings → Languages & Models → Import resource file. To import words learned in SwiftKey, open Settings → Text Prediction → Personal dictionary → Import SwiftKey words and pick `vocabulary.txt` from SwiftKey's OneDrive backup.

## Changes from FUTO Keyboard

Everything not listed below — including offline predictions, swipe typing, voice typing, and the rest of the keyboard — comes from FUTO Keyboard. The entries below are benboard's own changes and additions.

Based on FUTO Keyboard `master` at commit [`d1a27c820`](https://github.com/futo-org/android-keyboard/commit/d1a27c820908d7eccdf2758dea832b0b40c0d2c8) (2026-12-24). Later versions of benboard should add a new subsection here describing what changed from the previous version.

### Version 1 (2026-12-24)

- Added a built-in **SwiftKey** layout (`java/assets/swiftkey/swiftkey_parity.yaml`): SwiftKey hint map (`Q% W^ E~ R| T[ Y] U< I> O{ P}` / `A@ S# D& F* G- H+ J= K( L)` / `Z_ X$ C" V' B: N; M/`), lowercase letter labels that switch to capitals when Shift or Caps Lock is on (hints stay the same in both states), number row with no hints, bottom row order `123`, emoji, comma, space, period, Enter, "benboard" space label, mic hint above comma, and `,!?` period hint.
- Added SwiftKey-style **symbols pages** (`swiftkey_symbols.yaml` and `swiftkey_symbols_shift.yaml`), opened from the `123` key. Page 1: `1-0`, `@ # $ & _ - ( ) = %`, `{&=`, `" * ' : / ! ? +`, Backspace, then `abc`, comma, space, period, Enter. Page 2 (opened by `{&=`): `£ € ¥ ¢ © ® ™ ~ ¿`, Tab, `[ ] { } < > ^ ¡`, `123`, `` ` ; ÷ \ | ¦ ¬ ``, Backspace, then `abc`, space, `× § ¶ °`, Enter. Both pages use four equal-height rows, no separate number row, no hints, a plain space-bar icon instead of a text label, and an empty suggestion bar with only the expand caret. Page 2's first and last columns are wider than the middle ones. FUTO's other layouts keep their own symbols pages.
- Added SwiftKey-style **key pop-ups** for the SwiftKey layout: letter and number long-presses show a vertical grey panel the width of the key with the alternate symbol centred in the upper row (for example `F` shows only `*`); the period long-press shows a four-column panel with `! , . ?`, with `.` above the period key and highlighted as the starting choice. Shift and Enter keep FUTO's normal pop-ups.
- Added **Caps Lock** styling: Shift shows a plain outline when off, an outline with a bar when on, and a filled arrow with a bar for Caps Lock, using the normal key colour.
- Added a built-in **SwiftKey Dark** theme: `#141414` keyboard background, `#232323` keys, white letters and icons, `#777777` key hints, `#949494` secondary text (space label and non-centre suggestions), rounded corners, centred hints, and a dark rounded-rectangle Enter key.
- Made the SwiftKey layout and theme the defaults for English on a fresh install; FUTO's other layouts and themes remain selectable.
- Set fresh-install defaults to match the SwiftKey setup, all still changeable in Settings: number row on, numbers at the top of the symbols layout, long-press symbols on, accented characters off, arrow keys off, key pop-ups on, large key text off, and long-press duration 167 ms (the setting's range was widened to allow it).
- Source changes for the main typing view: 6 dp horizontal and 7 dp vertical key gaps, 49 dp suggestion bar, no suggestion separators, the centre prediction always emphasised, a plain up-chevron expand button without the circle, no pinned microphone action by default, Enter key using the key colour and corner radius, grey spacebar label positioned lower, centred hints aligned with SwiftKey, and the `123` key sized to match.
- Added the `swiftkey` product flavor with application ID `io.github.benstream.benboard`, app name **benboard**, arm64-v8a only, and FUTO's update checking disabled so it never offers an official FUTO build.
- Added a GitHub Actions workflow that builds and uploads `benboard.apk`.
- Added the modified-software notice to this README and to the in-app About/Credits and Settings home screens.
- Replaced upstream download, signing, and issue-reporting text in this README so this fork's APK is not mistaken for an official FUTO build.

Known differences from SwiftKey in this version: the pop-up panels are drawn by FUTO's pop-up code with SwiftKey-like colours and geometry, so their exact gradients, shadows and glyph sizes are close approximations rather than pixel-identical; the accented-character and "large key text" options have no separate effect on the SwiftKey layout (accents are off because the layout lists only its explicit alternates, and the theme uses normal text size); the symbols pages are fixed to the SwiftKey layout; and the theme is dark only for now.

### Version 1.1 (2026-12-24)

Phone-test fixes for version 1:

- **Keyboard height and gaps**: the SwiftKey layout now uses a 48.29 dp base row height (169 px at 3.5 density), a 5.7 dp horizontal gap (20 px) and a 6 dp vertical gap (21 px), plus 5 dp of bottom padding on the SwiftKey layout and its symbols pages. At 1440×3120 this gives 148 px letter keys, a 123 px number row, 124 px keys with 20 px gaps, the bottom row ending at y=2933 and the number row starting at y=2135, matching SwiftKey's measured positions. The suggestion bar is 38 dp (133 px) plus the 4 dp gap, so it starts at y=1988 as in SwiftKey. The change applies on a fresh install and on an in-place update because the saved sizing setting stores only a multiplier (default 1.0), not an absolute height.
- **Text weight and size**: SwiftKey Dark uses regular weight (400) for key text and hints, a 0.90 text-size multiplier, and SwiftKey-specific ratios for digits, `123`, comma, period and the period hint; the space-bar label is larger and semibold (600).
- **Suggestion bar**: removed the small indicator line under predictions, set suggestion letter spacing to 0, and reduced the bar height to 38 dp.
- **Enter key**: the SwiftKey layout shows the return arrow for done fields (the tick in the v1 screenshot was a done action); search, send, next and go keep FUTO's search, send, next and go icons because there is no SwiftKey reference for those fields.
- **Caret and icons**: the expand caret is smaller and shifted left to match SwiftKey; key icons (Backspace, Shift, Enter, emoji) are scaled to 70 px at 3.5 density and hint icons (microphone) to 44 px.
- **Period pop-up**: the period key's `.` alternate was being dropped as a duplicate of the key's own code, so the pop-up only had three columns (`! , ?`) and the default column under the finger was `?`; the `.` alternate is now kept, giving the four SwiftKey columns (`! , . ?`) with `.` as the default column. The highlight now follows the finger and is redrawn when the selection changes. The four-column panel is 132 px per column (528 px wide); single-key pop-ups match the key width and multi-key letter/number pop-ups use 132 px columns. Added a unit test for the period pop-up column geometry.
- **Pop-up geometry**: the pop-up panel height now uses the SwiftKey layout's 6 dp vertical gap (317 px at 3.5 density), the label centre sits at 0.575 of the key height (~85 px from the panel top), and the drawn highlight is inset by 2 dp on each side (118 px inside the 132 px column); touch areas stay at full column width.

### Version 2 (2026-12-24)

- Changed fresh-install defaults to match SwiftKey, all still changeable in Settings: clipboard history on, pinned clips kept on top, unpinned clips expire after 1 hour, holding space moves the cursor while swiping space switches language, and holding or swiping backspace deletes whole words.
- Added **quick prediction insert** (off by default): when enabled, pressing space while a prediction is shown inserts the top prediction instead of a space. Toggle in Settings → Text Prediction → Quick prediction insert.
- Added an **Incognito Mode** action (in the default Favorites): toggling it stops learning from typed words, stops saving new clipboard clips and screenshots, stops adding to recent emojis, and hides the quick clip in the suggestion bar. While incognito is on, the suggestion bar shows an "Incognito" badge and uses a purple tint. The setting persists until turned off.
- Added **clipboard shortcuts**: any text clip in the clipboard manager can be given a single-word shortcut. Typing that shortcut offers the clip text in the suggestion bar; tapping it inserts the clip without adding it to the learning dictionary. Shortcuts are single words, case-insensitive, can be removed from the same dialog, and are kept when the same text is copied again. Clips with a shortcut are exempt from the unpinned age and count limits; deleting the clip still removes it.
- Added **pinned clip reordering**: pinned clips show up and down buttons in the clipboard manager when "Keep pinned clips on top" is enabled. Copying a pinned clip again keeps its position.
- Updated the clipboard manager's disabled message to show the retention time in hours instead of days.

### Version 3 (2026-12-25)

- Added **SwiftKey word import**: Settings → Text Prediction → Personal dictionary → **Import SwiftKey words** lets you pick `vocabulary.txt` from SwiftKey's OneDrive backup, shows how many words were found, how many are already in the dictionary and how many lines were skipped, and asks before adding anything. Words are added to the personal dictionary for the current keyboard language, so they are suggested, left alone by autocorrect and available to swipe typing. Imported words are marked so they do not fill the transformer model's personal-dictionary glossary, and words you added yourself are kept. The import runs off the main thread with progress and needs no internet access or Microsoft sign-in.
- Added **Undo import** on the result screen and **Remove imported SwiftKey words** on the Personal dictionary screen. Undo removes only words added by the importer (matched by their import frequency marker), never words added by hand.
- The importer reads plain text word lists in UTF-8 (with or without BOM), UTF-16 LE/BE (with or without BOM) or Windows-1252, with LF, CRLF or CR line endings. It keeps capitals, apostrophes, hyphens, dots inside a word (like `Google.com`) and `#hashtags`, skips blank lines, `# ` comments, numbers, phrases with spaces, overlong entries and non-words, and only strips a trailing, leading or comma-separated count when nearly every line in the file has one in the same position. It rejects SwiftKey's binary `dynamic.lm` typing model with a message pointing to `vocabulary.txt`.
- Getting the file out of OneDrive: on a computer or in a browser, sign in to OneDrive with the Microsoft account SwiftKey uses, open **Apps → SwiftKey** (some accounts show **Apps → SwiftKey Keyboard → Dictionary**), download `vocabulary.txt`, copy it to the phone, then pick it in benboard. `dynamic.lm` is not needed and cannot be imported.
- Added unit tests for the word-list parser, duplicate handling, skipped entries, import planning, the import marker and the transformer glossary filter.

### Version 4 (2026-12-25)

- Added **live dictation**: holding the comma key (the microphone hint above it) keeps the normal keyboard on screen and writes the words into the text box while you speak. A small **Listening** sign with a **Stop** button appears in the suggestion bar; tap **Stop** or hold the comma key again to stop. The words already written stay in the message.
- Live dictation keeps listening through pauses until you stop it. As a safety stop it ends by itself after 30 seconds without speech, typing or new words, and keeps the last words. The old voice window keeps its own settings.
- Voice typing has two modes. By default words appear while you speak. With **Show words while you speak** switched off in Settings → Voice Input (the switch right below External engine), benboard uses the regular voice window, which waits until you stop talking and then types everything at once. Number, password and visible-password boxes always use the voice window.
- The long-press time is short by default (167 ms) and can be changed in Settings → Keyboard & Typing → Long-Press Keys & Spacebar → Long Press Duration (the slider goes from 100 to 700 ms; tap the number to type a value from 25 to 1200 ms).
- Dictation is faster on most phones from about 2018 on. Pressing a key while speaking can leave a wrong word or a few wrong words at that spot.
- Works with any imported voice model, including the bundled one, and needs no new permissions or internet access.

## Licence and notices

**Modified software notice.** benboard is a modified copy of FUTO Keyboard. The original FUTO Keyboard is Copyright FUTO Holdings, Inc. and is licensed under the [FUTO Source First License 1.1-kb](LICENSE.md). This fork is distributed free of charge for non-commercial use, keeps FUTO's copyright, licence and attribution notices, and leaves FUTO's payment functionality in place. The original [NOTICE](NOTICE) file is retained.

FUTO Keyboard itself is a fork of [LatinIME, The Android Open-Source Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME), with significant changes made by FUTO. See the in-app Credits screen for FUTO's credits and third-party notices.

Swipe typing is powered by FUTO Swipe technology. The FUTO Swipe model weights are Copyright FUTO Holdings, Inc. and are licensed under the [FUTO Model Weights License 1.0](https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md).

## Reporting issues

Report bugs in **this fork** at [https://github.com/benstream/benboard/issues](https://github.com/benstream/benboard/issues). Please do not send benboard bugs to FUTO; the upstream project has its own issue tracker and asks for no AI-generated pull requests or issues.

## Building

When cloning the repository, you must perform a recursive clone to fetch all dependencies:
```
git clone --recursive https://github.com/benstream/benboard.git
```
If you forgot to specify recursive clone, use this to fetch submodules:
```
git submodule update --init --recursive
```
The swipe models are stored with Git LFS. If they are still 132-byte pointer files, fetch them with:
```
git -C java/assets/futo-swipe lfs pull --include="*.pte"
```
You can then open the project in Android Studio and build it that way, or use gradle commands:
```
./gradlew assembleSwiftkeyDebug
./gradlew testSwiftkeyDebugUnitTest
```
The GitHub Actions workflow runs both and uploads the APK as the `benboard` artifact. The build needs JDK 21, Android SDK platform 37.1, build-tools 37.0.0, NDK 28.2.13676358, and CMake 3.22.1.

## Releasing

Release APKs are built and signed by the [Release benboard APK](.github/workflows/release-benboard.yml) workflow, which creates a **draft** GitHub release with `benboard.apk` and its SHA-256. The release key is kept in the GitHub environment `release` (the repository owner approves each run) and is not in this repository.

Releases are started by pushing a tag starting with `benboard-v`, for example `benboard-v1.0`. The workflow also has a "Run workflow" button once it is on the default branch (`master`), but the `release` environment only allows `benboard-v*` tags, so start releases by pushing a tag (or dispatching the workflow on a tag ref). Drafts are never published automatically.

## APK signing

This fork's APK is **not** signed with FUTO's official signing key. Release APKs are signed with a private release key that is not in this repository, so Android treats benboard as a separate app from the official FUTO Keyboard. Test builds from the [Build benboard APK](.github/workflows/build-benboard-apk.yml) workflow are signed with the debug keystore already present in the upstream repository (`java/shared.keystore`); because the two keys differ, uninstall one build before installing the other. FUTO's official signing key fingerprints apply only to official FUTO builds and are not reproduced here; verify official builds through FUTO's own channels.

## Layouts

The SwiftKey layout lives in `java/assets/swiftkey/` in this repository, outside the `java/assets/layouts` submodule. FUTO's layouts are in the [layouts repo](https://github.com/futo-org/futo-keyboard-layouts); the layouts and themes submodules are unchanged.

## Maven repository

FUTO's maven repository is used for a few customized dependencies and libraries. The source code for each one is available on FUTO's [Forgejo](https://code.futo.org/keyboard/-/packages).
