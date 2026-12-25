# asr4all

`libasr4all.so` runs FUTO's asr4all speech models. It is separate from `libjni_latinime.so` because
the two contain different versions of ggml. It exports only `JNI_OnLoad`, and the build workflow
checks that with `.github/scripts/check-asr4all-library.sh`.

- `asr4all_jni.cpp`: the functions behind `Asr4AllNative.kt`.
- `asr4all_registry.cpp`: replaces `src/transcribe-arch.cpp` from transcribe.cpp, so that only the
  asr4all family is built.
- `transcribe.cpp/`: unmodified files from https://gitlab.futo.org/keyboard/transcribe.cpp at commit
  `2763a3e277ce18aba356ea6cefd6deb5e2bd0de8`, the commit FUTO Voice Input 2.1 uses. It is under the MIT
  licence (`transcribe.cpp/LICENSE`). Its copy of ggml is under the MIT licence too
  (`transcribe.cpp/ggml/LICENSE`), and `transcribe.cpp/ggml/UPSTREAM` names the ggml commit.

These parts of transcribe.cpp are left out: every other model family in `src/arch` (except the header
`whisper/bin_load.h`, which `transcribe.cpp` includes), `src/causal_lm`, `src/granite_conformer`,
`src/sanm`, miniz (only Whisper used it), `src/transcribe-arch.cpp`, ggml's GPU backends, and ggml's
CPU code for anything other than ARM and x86. x86 is only for running tests on an emulator.

To update, copy the same files from a newer commit, and change the commit here and in
`CMakeLists.txt`.

No model is included. The asr4all weights have their own licence, the FUTO Model Weights License.
