// Replaces transcribe.cpp's src/transcribe-arch.cpp, which lists every model family. Only asr4all is
// built here, so any other model file is refused instead of loaded.

#include "transcribe-arch.h"
#include "arch/whisper/bin_load.h"

#include <cstring>

namespace transcribe {

namespace asr4all {
extern const Arch arch;
}

const Arch *find_arch(const char *name) {
    return name != nullptr && std::strcmp(name, asr4all::arch.name) == 0 ? &asr4all::arch : nullptr;
}

namespace whisper {

transcribe_status load_from_bin(const char *, const transcribe_model_load_params *, transcribe_model **out_model) {
    *out_model = nullptr;
    return TRANSCRIBE_ERR_UNSUPPORTED_ARCH;
}

} // namespace whisper

} // namespace transcribe
