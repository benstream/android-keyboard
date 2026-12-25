# benboard 1.0

**benboard is an unofficial, free, modified version of [FUTO Keyboard](https://keyboard.futo.tech/).** FUTO made the keyboard — including offline predictions, swipe typing, and voice typing. benboard changes how it looks to match the Microsoft SwiftKey layout and dark theme, and adds a few features on top. It is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation.

- benboard source code and issues: https://github.com/benstream/benboard
- FUTO Keyboard: https://keyboard.futo.tech/ (source: https://github.com/futo-org/android-keyboard)

## What's in this release

This is the first release of benboard, covering versions 1, 1.1, 2, and 3.

### Look and layout (versions 1 and 1.1)

- Built-in **SwiftKey** layout and **SwiftKey Dark** theme, selected by default for English on a fresh install.
- SwiftKey hint map, number row, bottom-row order, "benboard" spacebar label, centred hints, key gaps, rounded dark keys, suggestion bar, SwiftKey-style symbols pages, and SwiftKey-style key pop-ups.
- Caps Lock styling, Enter key, caret and icon sizing, and period pop-up fixes from phone testing.

### Features added on top of FUTO Keyboard (versions 2 and 3)

- **Quick prediction insert** (off by default): pressing space while a prediction is shown inserts the top prediction instead of a space.
- **Incognito Mode** action: stops learning from typed words, stops saving new clipboard clips and screenshots, stops adding to recent emojis, and shows an Incognito badge.
- **Clipboard shortcuts**: type a single-word shortcut to offer a clip in the suggestion bar.
- **Pinned clip reordering** in the clipboard manager.
- **Import SwiftKey learned words** from `vocabulary.txt` (Settings → Text Prediction → Personal dictionary → Import SwiftKey words), with undo and remove.
- Fresh-install defaults matched to SwiftKey, all still changeable in Settings.

Everything not listed here — including offline predictions, swipe typing, voice typing, and the rest of the keyboard — comes from FUTO Keyboard.

## Install

1. Download `benboard.apk` from this release. It runs on 64-bit ARM phones only (arm64-v8a) and supports Android 7.0 (API 24) and newer.
2. Android will warn that this app is being installed from outside the Play Store. Allow the install for your browser or file manager when prompted.
3. If you have an older benboard test build installed, uninstall it first: this release is signed with a new release key, so Android will not install it over the old build. Save your data first (see below), then import it after installing.
4. Install `benboard.apk`.
5. Open Android Settings → System → Languages & input → On-screen keyboard → Manage on-screen keyboards, turn on **benboard**, and switch to it.

benboard uses the application ID `io.github.benstream.benboard`, so it installs beside the official FUTO Keyboard without replacing it.

### Moving from an older benboard test build

Uninstalling the old build removes benboard's settings, clipboard history, learned words, and downloaded resources. To keep them:

1. In the old build, open Settings → Miscellaneous → Settings Backup → Export configuration and save the backup file.
2. Uninstall the old build, then install `benboard.apk` from this release.
3. Open Settings → Miscellaneous → Settings Backup → Import configuration and pick the backup file. Importing replaces the current settings and data with the backup.

The backup file contains your clipboard and personal words, so keep it private and delete it after importing. Your personal dictionary is stored by Android and may survive the uninstall on its own; the backup carries it too.

## Updates

There are no automatic updates. Come back to the [Releases page](https://github.com/benstream/benboard/releases) to download newer versions; they install as updates over this one.

## Licence and notices

benboard is a modified copy of FUTO Keyboard. The original FUTO Keyboard is Copyright FUTO Holdings, Inc. and is licensed under the [FUTO Source First License 1.1-kb](https://github.com/benstream/benboard/blob/master/LICENSE.md). This fork is distributed free of charge for non-commercial use, keeps FUTO's copyright, licence and attribution notices, and leaves FUTO's payment functionality in place. The original [NOTICE](https://github.com/benstream/benboard/blob/master/NOTICE) file is retained.

## APK

- File: `benboard.apk`
