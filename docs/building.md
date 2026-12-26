# Building benboard

## What you need

- JDK 21
- Git LFS, for the swipe typing models
- Android SDK platform 37.1 and build tools 37.0.0
- Android NDK 28.2.13676358
- CMake 3.22.1

These are the versions the GitHub Actions builds use.

## Get the source

FUTO's layouts, themes, translations, and models are Git submodules, so clone recursively:

```
git clone --recursive https://github.com/benstream/benboard.git
```

If you've already cloned without `--recursive`, fetch the submodules with:

```
git submodule update --init --recursive
```

The swipe models are stored in Git LFS. If the `.pte` files in `java/assets/futo-swipe` are only 132 bytes, they're placeholders, and the build will fail until you fetch the real ones:

```
git -C java/assets/futo-swipe lfs pull --include="*.pte"
```

## Build and test

Open the project in Android Studio, or use Gradle:

```
./gradlew assembleSwiftkeyDebug
./gradlew testSwiftkeyDebugUnitTest
```

The benboard build is the `swiftkey` product flavor. Its application ID is `io.github.benstream.benboard`, so it installs alongside the official FUTO Keyboard.

## Test builds

Every push runs the [Build benboard APK](../.github/workflows/build-benboard-apk.yml) workflow, which runs the unit tests and builds a debug APK. To install one, open a successful run on the [Actions page](https://github.com/benstream/benboard/actions), download the `benboard` artifact, and unzip it. You need to be signed in to GitHub.

## Signing

Test builds and releases use different keys, so Android won't install one over the other. Uninstall the one you have before you switch, and [back up your settings](../RELEASE_NOTES.md#moving-from-a-test-build) first.

| Build | Key |
| --- | --- |
| Test builds | The debug keystore that comes with FUTO's source, `java/shared.keystore` |
| Releases | A private key kept outside this repository |

Neither is FUTO's official signing key. FUTO's published fingerprints apply only to official FUTO Keyboard downloads.

## Releasing

1. Update [RELEASE_NOTES.md](../RELEASE_NOTES.md) and [CHANGELOG.md](../CHANGELOG.md). The workflow publishes RELEASE_NOTES.md as the release description and adds the APK's SHA-256 checksum at the end, so use full web addresses for links to other files.
2. Push a tag that starts with `benboard-v`, such as `benboard-v1.0`.
3. Approve the run of the [Release benboard APK](../.github/workflows/release-benboard.yml) workflow. The signing key is in the `release` environment, which only the repository owner can approve.
4. Check the draft release, then publish it. Drafts are never published automatically.

The workflow's **Run workflow** button appears once the file is on `master`. The `release` environment accepts only `benboard-v*` tags, so select a tag if you use it.

## Where things are

- The SwiftKey layout and symbols pages are in `java/assets/swiftkey/`.
- FUTO's layouts come from its [layouts repository](https://github.com/futo-org/futo-keyboard-layouts) through the `java/assets/layouts` submodule. benboard doesn't change them.
- A few customized libraries come from FUTO's Maven repository. Their source code is on [FUTO's Forgejo](https://code.futo.org/keyboard/-/packages).
