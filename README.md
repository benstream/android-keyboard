<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <img src="docs/images/logo-light.svg" alt="benboard" width="440">
  </picture>
</h1>

<p align="center">
  A dark, SwiftKey-style keyboard for Android with live dictation and no internet permission.
</p>

<p align="center">
  <a href="https://github.com/benstream/benboard/releases"><b>Download</b></a> ·
  <a href="#install">Install</a> ·
  <a href="#features">Features</a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="https://github.com/benstream/benboard/issues">Report a problem</a>
</p>

benboard is a free Android keyboard built on [FUTO Keyboard](https://keyboard.futo.tech/) and styled after Microsoft SwiftKey. Word predictions, swipe typing, and dictation all run on your phone.

It was designed for Ben, by Ben, and it's shared here for anyone who likes their keyboard the same way.

> [!NOTE]
> **benboard is an unofficial, modified version of FUTO Keyboard.** FUTO made the keyboard underneath, including its predictions, swipe typing, and voice typing. benboard changes the look and adds a few features. It is not affiliated with, endorsed by, or supported by FUTO Holdings, Inc. or Microsoft Corporation.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/images/typing.png" alt="The main keyboard: a number row, letter keys with small gray symbols above each letter, and three word predictions along the top"></td>
    <td width="50%"><img src="docs/images/dictation.png" alt="The same keyboard during dictation, with a Listening sign and a Stop button in place of the predictions"></td>
  </tr>
  <tr>
    <td align="center">Typing</td>
    <td align="center">Dictation</td>
  </tr>
  <tr>
    <td><img src="docs/images/symbols-1.png" alt="The first symbols page, with numbers and common punctuation"></td>
    <td><img src="docs/images/symbols-2.png" alt="The second symbols page, with currency signs, brackets, and a Tab key"></td>
  </tr>
  <tr>
    <td align="center">Symbols, page 1</td>
    <td align="center">Symbols, page 2</td>
  </tr>
</table>

## Features

benboard adds:

- **A SwiftKey-style layout and dark theme**, with a number row and a symbol on every letter key. Hold a key to type its symbol.
- **Live dictation.** Your words appear in the text box as you speak, and the keyboard stays open.
- **Incognito mode**, which stops the keyboard from learning words or saving what you copy until you turn it off.
- **Clipboard shortcuts.** Give a saved clip a one-word shortcut, and the clip is offered above the keys whenever you type that word.
- **Pinned clips you can reorder.**
- **SwiftKey word import**, which adds the words SwiftKey learned from you to your personal dictionary.
- **Quick prediction insert**, an optional setting that lets the space bar accept the top prediction.

FUTO Keyboard provides everything else, including offline predictions, autocorrect, swipe typing, clipboard history, and a choice of other layouts and themes.

## Install

You need a 64-bit ARM phone (arm64-v8a) running Android 7.0 or later.

1. Download `benboard.apk` from the [Releases page](https://github.com/benstream/benboard/releases) and open it. If Android asks, allow your browser or file manager to install apps.
2. Open benboard, tap **Open Input Method Settings**, and turn on benboard.
3. Go back to benboard, tap **Switch Input Methods**, and choose benboard.

benboard installs alongside FUTO Keyboard and doesn't replace it. English starts with the SwiftKey layout and dark theme. You can change them in **Settings > Languages & Models** and **Settings > Theme**.

If you already have a test build of benboard, follow [Moving from a test build](RELEASE_NOTES.md#moving-from-a-test-build) first, or you'll lose your settings.

### Updates

benboard doesn't update itself. To update, download the new APK from the [Releases page](https://github.com/benstream/benboard/releases) and install it over the version you have.

## Using benboard

### Dictation

Hold the comma key and start talking. To finish, tap **Stop** or hold the comma key again. Dictation also stops after 30 seconds without speech or typing.

The first time, benboard needs access to your microphone. Tap the message that asks for it, allow access, and hold the comma key again.

English works as soon as you install benboard. FUTO offers [larger voice models](https://keyboard.futo.tech/voice-input-models) that are more accurate but more demanding. Download one, then add it in **Settings > Languages & Models > Import resource file**.

To see your words only after you finish speaking, turn off **Settings > Voice Input > Show words while you speak**.

> [!TIP]
> Try not to type while you're speaking. A key press in the middle of a sentence can leave a wrong word at that spot.

### SwiftKey words

If you back up SwiftKey to OneDrive, your learned words should be in a file called `vocabulary.txt`, usually under **Apps > SwiftKey**.

1. Copy `vocabulary.txt` to your phone.
2. In benboard, open **Settings > Text Prediction > Personal dictionary > Import SwiftKey words** and pick the file.
3. Check the word count, then confirm.

To take the imported words out again, go back to **Personal dictionary** and choose **Remove imported SwiftKey words**.

### Other settings

| To do this | Go here |
| --- | --- |
| Turn incognito mode on or off | Tap the arrow at the left of the suggestion bar, then **Incognito Mode** |
| Give a saved clip a shortcut | Tap the same arrow, open **Clipboard Manager**, and tap the pencil on the clip |
| Change how long you hold a key for its symbol | **Settings > Keyboard & Typing > Long-Press Keys & Spacebar > Long Press Duration** |
| Accept predictions with the space bar | **Settings > Text Prediction > Quick prediction insert** |
| Back up or restore your settings | **Settings > Miscellaneous** |

## Reporting problems

Open an issue on [benboard's issue page](https://github.com/benstream/benboard/issues) with your phone model, your Android version, and what happened. Please don't report benboard problems to FUTO.

## Building from source

```
git clone --recursive https://github.com/benstream/benboard.git
cd benboard
git -C java/assets/futo-swipe lfs pull --include="*.pte"
./gradlew assembleSwiftkeyDebug
```

[Building benboard](docs/building.md) lists the tools you need and covers tests, signing, and releases.

## Credits and license

benboard is a modified copy of [FUTO Keyboard](https://github.com/futo-org/android-keyboard), Copyright FUTO Holdings, Inc., used under the [FUTO Source First License 1.1-kb](LICENSE.md). The license lets you use benboard for any purpose, and modify or share it for free and non-commercially. FUTO's copyright and license notices are intact, and so is its payment screen, which pays FUTO.

FUTO Keyboard is itself based on [LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME), the Android Open Source Project's keyboard. The [NOTICE](NOTICE) for that code is included here, and the app's Credits screen lists FUTO's contributors.

Swipe typing is powered by FUTO Swipe technology. The FUTO Swipe model weights are Copyright FUTO Holdings, Inc. and are licensed under the [FUTO Model Weights License 1.0](https://huggingface.co/futo-org/futo-swipe/blob/main/LICENSE.md).

"FUTO" and "SwiftKey" are used here only to say what benboard is based on and what it looks like.
