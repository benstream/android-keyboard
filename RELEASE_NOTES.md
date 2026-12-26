This is the first public release of benboard, an Android keyboard with a dark, SwiftKey-style look and live dictation.

**benboard is an unofficial, modified version of [FUTO Keyboard](https://keyboard.futo.tech/).** FUTO made the keyboard underneath, including its predictions, swipe typing, and voice typing. benboard is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation.

> [!IMPORTANT]
> **If you have a test build of benboard, back it up before you install this release.** The release is signed with a different key, so you have to uninstall the test build first. The steps are under "Moving from a test build" below.

## What's new

- **SwiftKey-style layout and dark theme**, with a number row, a symbol on every letter key, and two symbols pages. English uses them from the start.
- **Live dictation.** Hold the comma key and talk. Your words appear in the text box as you speak, and the keyboard stays open.
- **Incognito mode.** The keyboard stops learning words and saving what you copy until you turn it off.
- **Clipboard shortcuts.** Give a saved clip a one-word shortcut, and the clip is offered above the keys whenever you type that word.
- **Pinned clips you can reorder.**
- **SwiftKey word import** from `vocabulary.txt` in SwiftKey's OneDrive backup, with undo.
- **Quick prediction insert.** An optional setting that lets the space bar accept the top prediction.

The [README](https://github.com/benstream/benboard#readme) shows what it looks like and how to use it. The [changelog](https://github.com/benstream/benboard/blob/master/CHANGELOG.md) has the full details.

## Install

You need a 64-bit ARM phone (arm64-v8a) running Android 7.0 or later.

1. Download `benboard.apk` below and open it. If Android asks, allow your browser or file manager to install apps.
2. Open benboard, tap **Open Input Method Settings**, and turn on benboard.
3. Go back to benboard, tap **Switch Input Methods**, and choose benboard.

benboard installs alongside FUTO Keyboard and doesn't replace it.

There are no automatic updates. When a new version comes out, download it from the [Releases page](https://github.com/benstream/benboard/releases) and install it over this one.

## Moving from a test build

Uninstalling the test build deletes its settings, clipboard history, and learned words, so back them up first.

1. In the test build, open **Settings > Miscellaneous > Export configuration** and save the backup file.
2. Uninstall the test build.
3. Install `benboard.apk` from this release and set it up as described above.
4. Open **Settings > Miscellaneous > Import configuration** and pick the backup file. This replaces everything in the new install with the backup.
5. Delete the backup file. It contains your clipboard and personal words.

The backup covers your settings, personal dictionary, clipboard history, learned words, custom themes, and any dictionaries or models you imported.

You only need to do this once. Later releases use the same key as this one.

## Known issues

Pressing a key while you're dictating can leave a wrong word, or a few, at that spot. Finish speaking before you type.

Live dictation can occasionally replace words it got right with a short phrase you didn't say, most likely after a pause. If that bothers you, turn off **Settings > Voice Input > Show words while you speak**. Your words then appear only after you finish speaking.

## Reporting problems

Open an issue on [benboard's issue page](https://github.com/benstream/benboard/issues) with your phone model, your Android version, and what happened. Please don't report benboard problems to FUTO.

## License

benboard is a modified copy of FUTO Keyboard, Copyright FUTO Holdings, Inc., shared free of charge for non-commercial use under the [FUTO Source First License 1.1-kb](https://github.com/benstream/benboard/blob/master/LICENSE.md). FUTO's notices and payment screen are still in place. The [NOTICE](https://github.com/benstream/benboard/blob/master/NOTICE) for the original Android keyboard code is included.

Swipe typing is powered by FUTO Swipe technology. The FUTO Swipe model weights are Copyright FUTO Holdings, Inc. and are licensed under the [FUTO Model Weights License 1.0](https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md).

Copies of both licenses and the NOTICE are attached to this release.

## Checksum

To check your download, compare it with `benboard.apk.sha256` or with the value at the end of these notes.
