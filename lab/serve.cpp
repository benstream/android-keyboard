#include "ggml/whisper.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>
// stdin: int samples, int beam, floats ; stdout: one line of text
int main(int argc, char **argv) {
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    whisper_context *ctx = whisper_init_from_file_with_params(argv[1], cp);
    if (!ctx) return 2;
    int h[2];
    while (fread(h, 4, 2, stdin) == 2) {
        std::vector<float> buf(h[0]);
        if (fread(buf.data(), 4, h[0], stdin) != (size_t)h[0]) return 3;
        int n = h[0];
        whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        p.print_progress = p.print_realtime = p.print_special = p.print_timestamps = false;
        p.max_tokens = 256;
        p.n_threads = 4;
        p.audio_ctx = std::max(160, std::min(1500, (int)ceil(n / 320.0) + 32));
        p.temperature_inc = 0.f;
        if (h[1]) { p.strategy = WHISPER_SAMPLING_BEAM_SEARCH; p.beam_search.beam_size = 5; p.greedy.best_of = 5; }
        else p.greedy.best_of = 1;
        p.suppress_blank = false;
        p.suppress_non_speech_tokens = true;
        p.no_timestamps = n < 16000 * 25;
        p.language = "en";
        whisper_full(ctx, p, buf.data(), n);
        std::string out;
        int c = whisper_full_n_segments(ctx);
        for (int i = 0; i < c; i++) {
            std::string g = whisper_full_get_segment_text(ctx, i);
            if (g == " you" && i == c - 1) continue;
            out += g;
        }
        for (char &ch : out) if (ch == '\n') ch = ' ';
        puts(out.c_str());
        fflush(stdout);
    }
}
