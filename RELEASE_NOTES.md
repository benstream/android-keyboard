# benboard 1.0

**benboard is an unofficial, free, modified version of [FUTO Keyboard](https://keyboard.futo.tech/).** FUTO made the keyboard — including offline predictions, swipe typing, and voice typing. benboard changes how it looks to match the Microsoft SwiftKey layout and dark theme, and adds a few features on top. It is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation.

- benboard source code and issues: https://github.com/benstream/benboard
- FUTO Keyboard: https://keyboard.futo.tech/ (source: https://github.com/futo-org/android-keyboard)

## What it looks like

benboard is a dark keyboard: a near-black background, rounded dark-grey keys with small gaps, white letters and icons, and small grey symbols above the letters (for example `%` above Q and `*` above F). It has a number row at the top, a suggestion bar with three word predictions above the keys, and a bottom row with `123`, emoji, comma, a space bar labelled "benboard", period, and Enter. Swipe typing and offline word predictions work the same way as in FUTO Keyboard; voice typing adds live dictation (see below).

## What's in this release

This is the first release of benboard. It includes:

### Look and layout

- Built-in **SwiftKey** layout and **SwiftKey Dark** theme, selected by default for English on a fresh install.
- SwiftKey hint map, number row, bottom-row order, "benboard" spacebar label, centred hints, key gaps, rounded dark keys, suggestion bar, SwiftKey-style symbols pages, and SwiftKey-style key pop-ups.
- Caps Lock styling, Enter key, caret and icon sizing, and period pop-up fixes from phone testing.
- Short long-press time by default (167 ms), so symbols and pop-ups open quickly. You can change it in Settings → Keyboard & Typing → Long-Press Keys & Spacebar → Long Press Duration (the slider goes from 100 to 700 ms; tap the number to type a value from 25 to 1200 ms).

### Features added on top of FUTO Keyboard

- **Live dictation**: hold the comma key (the microphone hint above it) to start voice typing. The keyboard stays open and your words appear in the text box as you speak. A small **Listening** sign with a **Stop** button appears in the suggestion bar; tap **Stop** or hold the comma key again to stop. The words already written stay in the message. Live dictation keeps listening through pauses until you stop it, and as a safety stop it ends by itself after 30 seconds without speech, typing or new words, keeping the last words. Dictation is faster on most phones from about 2018 on. Pressing a key while speaking can leave a wrong word or a few wrong words at that spot.
- **Two voice typing modes**: by default words appear while you speak. If you switch off **Show words while you speak** in Settings → Voice Input (the switch right below External engine), benboard uses the regular voice window instead, which waits until you stop talking and then types everything at once. Number, password and visible-password boxes always use the voice window.
- **Quick prediction insert** (off by default): pressing space while a prediction is shown inserts the top prediction instead of a space.
- **Incognito Mode** action: stops learning from typed words, stops saving new clipboard clips and screenshots, stops adding to recent emojis, and shows an Incognito badge.
- **Clipboard shortcuts**: type a single-word shortcut to offer a clip in the suggestion bar.
- **Pinned clip reordering** in the clipboard manager.
- **Import SwiftKey learned words** from `vocabulary.txt` (Settings → Text Prediction → Personal dictionary → Import SwiftKey words), with undo and remove.
- Fresh-install defaults matched to SwiftKey, all still changeable in Settings.

Everything not listed here — including offline predictions, swipe typing, voice typing, and the rest of the keyboard — comes from FUTO Keyboard.

## Phones it works on

- 64-bit ARM Android phones (arm64-v8a).
- Android 7.0 (API 24) and newer.
- It installs beside the official FUTO Keyboard (application ID `io.github.benstream.benboard`), so you can try it without removing FUTO Keyboard.

## Install and switch to it

1. Download `benboard.apk` from this release.
2. Android will warn that this app is being installed from outside the Play Store. Allow the install for your browser or file manager when prompted.
3. If you have an older benboard test build installed, uninstall it first: this release is signed with a new release key, so Android will not install it over the old build. Save your data first (see below), then import it after installing.
4. Install `benboard.apk`.
5. Open Android Settings → System → Languages & input → On-screen keyboard → Manage on-screen keyboards, turn on **benboard**, and switch to it from the keyboard switcher or the input method picker.
6. On first launch for an English locale, benboard selects the SwiftKey layout and SwiftKey Dark theme automatically. Other layouts and themes are in Settings → Languages & Models and Settings → Themes.

### Moving from an older benboard test build

Uninstalling the old build removes benboard's settings, clipboard history, learned words, and downloaded resources. To keep them:

1. In the old build, open Settings → Miscellaneous → Settings Backup → Export configuration and save the backup file.
2. Uninstall the old build, then install `benboard.apk` from this release.
3. Open Settings → Miscellaneous → Settings Backup → Import configuration and pick the backup file. Importing replaces the current settings and data with the backup.

The backup keeps your settings, personal dictionary (including words imported from SwiftKey), clipboard history, learned words, downloaded dictionaries and prediction models, and custom themes. Downloaded voice input models are not in the backup; download and import them again from Settings → Languages & Models → Explore voice input models.

The backup file contains your clipboard and personal words, so keep it private and delete it after importing. Your personal dictionary is stored by Android and may survive the uninstall on its own; the backup carries it too.

## Updates

There are no automatic updates. Come back to the [Releases page](https://github.com/benstream/benboard/releases) to download newer versions; they install as updates over this one.

## Voice typing and models

Voice typing works offline with the built-in English model. Larger voice models are available from FUTO at https://keyboard.futo.tech/voice-input-models; download one and import it from Settings → Languages & Models → Import resource file (or pick it for your language under Voice Input).

By default, holding the comma key (the microphone hint above it) starts live dictation: the keyboard stays open and words appear in the text box as you speak. Tap **Stop** in the suggestion bar or hold the comma key again to stop; live dictation also stops by itself after 30 seconds without speech, typing or new words, keeping the last words. To use the regular voice window instead (it waits until you stop talking and then types everything at once), switch off **Show words while you speak** in Settings → Voice Input (the switch right below External engine). Number, password and visible-password boxes always use the voice window. Dictation is faster on most phones from about 2018 on. Pressing a key while speaking can leave a wrong word or a few wrong words at that spot.

The long-press time is short by default (167 ms) and can be changed in Settings → Keyboard & Typing → Long-Press Keys & Spacebar → Long Press Duration.

## Importing your SwiftKey words

Settings → Text Prediction → Personal dictionary → Import SwiftKey words lets you pick `vocabulary.txt` from SwiftKey's OneDrive backup and add your learned words to benboard's personal dictionary. It needs no internet access or Microsoft sign-in, and you can undo the import.

## Report problems

Report bugs in benboard at https://github.com/benstream/benboard/issues. Please do not send benboard bugs to FUTO; the upstream project has its own issue tracker.

## Licence and notices

benboard is a modified copy of FUTO Keyboard. The original FUTO Keyboard is Copyright FUTO Holdings, Inc. and is licensed under the [FUTO Source First License 1.1-kb](https://github.com/benstream/benboard/blob/master/LICENSE.md). This fork is distributed free of charge for non-commercial use, keeps FUTO's copyright, licence and attribution notices, and leaves FUTO's payment functionality in place. The original [NOTICE](https://github.com/benstream/benboard/blob/master/NOTICE) file is retained. A copy of the licence terms and the notice is attached to this release.

Swipe typing is powered by FUTO Swipe technology. The FUTO Swipe model weights are Copyright FUTO Holdings, Inc. and are licensed under the FUTO Model Weights License 1.0 (https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md); a copy is attached to this release as `FUTO-Swipe-LICENSE.md`.

## APK

- File: `benboard.apk`
- SHA-256: see the attached `benboard.apk.sha256` file (also printed below by the release workflow).
