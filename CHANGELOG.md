# Changelog

benboard's own changes are listed here, newest first. Everything else comes from FUTO Keyboard.

benboard is based on FUTO Keyboard's `master` branch at commit [`d1a27c820`](https://github.com/futo-org/android-keyboard/commit/d1a27c820908d7eccdf2758dea832b0b40c0d2c8) (December 24, 2026).

## 1.0

The first public release. It contains everything from test versions 1 to 4 below, plus these changes.

### Added

- Signed releases on GitHub, with a new signing key. Test builds have to be uninstalled before installing a release.
- A new logo and app icon.

### Changed

- The app uses benboard's name, links, and artwork in place of FUTO's. The credit to FUTO, the license notices, and FUTO's payment screen are still there.
- The space bar label is larger and centered.
- Tapping Shift steps through off, Shift, and Caps Lock at any speed, so Caps Lock no longer needs a quick double tap.
- When Shift turns on by itself, such as at the start of a sentence, one tap now turns on Caps Lock.
- Dictation uses a faster build of the speech code on phones whose processors support it, which includes most phones from about 2018 on.

### Fixed

- Swipe typing no longer crashes. benboard's earlier test builds were missing the real swipe models.
- A quick slide from the period or comma key no longer starts swipe typing. Sliding left from the period types `!`, and sliding from the comma types a comma.
- Dictation is much less likely to repeat words after a key press.
- Dictation no longer capitalizes words in the middle of a sentence after a pause.
- The app's normal log messages no longer include typed words, key codes, or touch positions.

### Known issues

- Pressing a key while dictating can leave a wrong word, or a few, at that spot.
- Live dictation can occasionally replace words it got right with a short phrase you didn't say, most likely after a pause. With **Settings > Voice Input > Show words while you speak** turned off, your words appear only after you finish speaking.

## Test versions

These came before the first release and were only available as test builds. Measurements describe each version as it was at the time.

### Version 4 (December 25, 2026)

- Added live dictation. Holding the comma key keeps the keyboard open and writes words into the text box as you speak. A **Listening** sign and a **Stop** button appear in the suggestion bar.
- Dictation continues through pauses until you tap **Stop** or hold the comma key again. It also stops after 30 seconds without speech, typing, or new words, and keeps what it has written.
- Added **Settings > Voice Input > Show words while you speak**. Turning it off brings back the voice window, which types everything once you finish. Number and password boxes always use the voice window.
- Live dictation works with the built-in voice model and with imported ones. It needs no new permissions.

### Version 3 (December 25, 2026)

- Added **Import SwiftKey words** in **Settings > Text Prediction > Personal dictionary**. It reads `vocabulary.txt` from SwiftKey's OneDrive backup, shows how many words are new, already known, or skipped, and asks before adding anything.
- Imported words go into the personal dictionary for the current keyboard language, where predictions, autocorrect, and swipe typing can use them. They are marked as imported and left out of the word list given to the language model.
- Added **Undo import** and **Remove imported SwiftKey words**. Both remove only imported words and keep the ones you added yourself.
- The importer reads UTF-8, UTF-16, and Windows-1252 text with any common line ending. It keeps capitals, apostrophes, hyphens, dots inside words, and hashtags. It skips blank lines, comments, numbers, phrases, very long entries, and anything that isn't a word. It strips word counts only when nearly every line has one in the same place.
- SwiftKey's other backup file, `dynamic.lm`, can't be imported. Choosing it shows a message that points to `vocabulary.txt`.

### Version 2 (December 24, 2026)

- Added quick prediction insert, off by default. Pressing space while a prediction is showing inserts the top prediction.
- Added incognito mode. It stops learning from typing, saving clipboard items and screenshots, and adding to recent emoji, and it hides the clipboard suggestion. The suggestion bar turns purple and shows an "Incognito" badge until you turn it off.
- Added clipboard shortcuts. A shortcut is one word, ignores capitals, and stays with the clip if you copy the same text again. Clips with a shortcut don't expire.
- Added buttons to move pinned clips up and down when **Keep pinned clips on top** is on.
- Changed the defaults for new installs to match SwiftKey: clipboard history is on, pinned clips stay on top, unpinned clips expire after an hour, holding space moves the cursor, swiping space changes the language, and holding or swiping backspace deletes whole words.
- The clipboard manager now shows how long clips are kept in hours instead of days.

### Version 1.1 (December 24, 2026)

Sizes and positions adjusted to match SwiftKey on a 1440 × 3120 screen.

- **Height and gaps:** 48.29 dp base row height, 5.7 dp horizontal gaps, 6 dp vertical gaps, and 5 dp of padding at the bottom. That gives letter keys 148 px tall, a 123 px number row, and keys 124 px wide with 20 px between them.
- **Suggestion bar:** 38 dp tall, with no line under the predictions and no extra letter spacing.
- **Text:** regular weight for keys and symbols, a 0.90 size multiplier, and separate sizes for digits, `123`, comma, and period. The space bar label became larger and semibold.
- **Icons:** key icons are 70 px and the microphone is 44 px. The arrow in the suggestion bar is smaller and further left.
- **Enter key:** shows the return arrow where FUTO Keyboard shows a check mark. Search, send, next, and go keep FUTO's icons.
- **Period pop-up:** now has all four choices (`! , . ?`) and starts on the period. The highlight follows your finger. Each column is 132 px wide.
- **Pop-up size:** 317 px tall with the 6 dp gap. The highlight is inset by 2 dp on each side, and the touch areas still fill the column.

### Version 1 (December 24, 2026)

- Added the SwiftKey layout, now the default for English. It has a number row, a symbol on every letter key, and a bottom row of `123`, emoji, comma, space, period, and Enter. Letters are lowercase until you press Shift or Caps Lock.

  ```
  Q% W^ E~ R| T[ Y] U< I> O{ P}
   A@ S# D& F* G- H+ J= K( L)
     Z_ X$ C" V' B: N; M/
  ```

- Added two symbols pages, opened with `123` and then `{&=`:

  ```
  Page 1                 Page 2
  1 2 3 4 5 6 7 8 9 0    £ € ¥ ¢ © ® ™ ~ ¿
  @ # $ & _ - ( ) = %    Tab [ ] { } < > ^ ¡
  {&= " * ' : / ! ? +    123 ` ; ÷ \ | ¦ ¬
  abc , space .          abc space × § ¶ °
  ```

- Added the SwiftKey Dark theme, now the default: `#141414` background, `#232323` keys, white letters and icons, `#777777` key symbols, and `#949494` secondary text.
- Added SwiftKey-style pop-ups for letters, numbers, and the period key. Shift and Enter keep FUTO's pop-ups.
- Added separate Shift icons for off, on, and Caps Lock.
- Changed the defaults for new installs: number row on, long-press symbols on, accented characters off, arrow keys off, key pop-ups on, and a 167 ms long press instead of 300 ms. The long-press slider now moves smoothly instead of in fixed steps.
- Removed the suggestion separators and the pinned microphone button. The middle prediction is always emphasized.
- Gave the app its own name and application ID, `io.github.benstream.benboard`, so it installs alongside FUTO Keyboard. It's built for arm64-v8a only, and FUTO's update check is off.
- Added a GitHub Actions workflow that builds the APK.
- Added the modified-software notice to the README and the app's Settings and Credits screens.

Known differences from SwiftKey: pop-ups are close but not identical in shading and size, accented characters and large key text have no effect on the SwiftKey layout, and there is no light theme.
