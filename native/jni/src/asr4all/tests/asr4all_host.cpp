// Feeds a recording to the engine as fast as it can, and prints the words and how long they took.
// With --splits 1, it also starts again after every preview, the way the keyboard does when a key is
// pressed: the words shown so far, then a new stream from the first sample they don't cover. With
// --splits 2 the words shown are one preview too old, to prove that lost words would be noticed.

#include <sys/resource.h>

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

#include "asr4all_stream.h"

namespace {

double now_ms() {
    return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

std::string read_file(const char *path) {
    std::ifstream in(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(in), {}};
}

struct Split {
    size_t start;
    std::string shown;
};

[[noreturn]] void fail(const char *what) {
    std::fprintf(stderr, "%s failed\n", what);
    std::exit(1);
}

} // namespace

int main(int argc, char **argv) {
    if (argc < 3) {
        std::fprintf(stderr, "Usage: %s <model.gguf> <16 kHz mono float samples> [--option value]...\n", argv[0]);
        return 2;
    }
    int commit = 16, right = 4, threads = 4, step_ms = 125, preview_ms = 250, seconds = 0, splits = 0;
    bool timeline = false;
    std::string dictionary;
    for (int i = 3; i + 1 < argc; i += 2) {
        const std::string name = argv[i];
        const int value = std::atoi(argv[i + 1]);
        if (name == "--commit") commit = value;
        else if (name == "--right") right = value;
        else if (name == "--threads") threads = value;
        else if (name == "--step") step_ms = value;
        else if (name == "--preview") preview_ms = value;
        else if (name == "--seconds") seconds = value;
        else if (name == "--splits") splits = value;
        else if (name == "--timeline") timeline = value != 0;
        else if (name == "--dictionary") dictionary = read_file(argv[i + 1]);
        else fail(name.c_str());
    }

    const std::string bytes = read_file(argv[2]);
    std::vector<float> audio(bytes.size() / sizeof(float));
    std::memcpy(audio.data(), bytes.data(), audio.size() * sizeof(float));
    if (seconds > 0) audio.resize(std::min(audio.size(), static_cast<size_t>(seconds) * 16000));

    transcribe_log_set([](transcribe_log_level level, const char *message, void *) {
        if (level == TRANSCRIBE_LOG_LEVEL_ERROR || level == TRANSCRIBE_LOG_LEVEL_WARN) std::fprintf(stderr, "%s\n", message);
    }, nullptr);

    double start = now_ms();
    transcribe_model_load_params params;
    transcribe_model_load_params_init(&params);
    params.backend = TRANSCRIBE_BACKEND_CPU;
    transcribe_model *model = nullptr;
    if (transcribe_model_load_file(argv[1], &params, &model) != TRANSCRIBE_OK) fail("Loading the model");
    const double load_ms = now_ms() - start;

    start = now_ms();
    auto stream = Asr4AllStream::open(model, threads, commit, right, dictionary);
    if (stream == nullptr) fail("Opening the stream");
    const double open_ms = now_ms() - start;

    const size_t step = static_cast<size_t>(step_ms) * 16;
    const size_t preview_step = static_cast<size_t>(preview_ms) * 16;
    double feed_ms = 0, previews_ms = 0, longest_ms = 0;
    size_t previewed = 0;
    int previews = 0;
    std::string shown, previous;
    std::vector<Split> split_points;
    for (size_t fed = 0; fed < audio.size();) {
        const size_t count = std::min(step, audio.size() - fed);
        start = now_ms();
        if (stream->feed(audio.data() + fed, static_cast<int>(count)) != TRANSCRIBE_OK) fail("feed");
        double took = now_ms() - start;
        feed_ms += took;
        fed += count;
        if (preview_step > 0 && fed - previewed >= preview_step) {
            start = now_ms();
            if (stream->preview() != TRANSCRIBE_OK) fail("preview");
            const double preview_took = now_ms() - start;
            previews_ms += preview_took;
            took += preview_took;
            previewed = fed;
            previews++;
            if (splits > 0) split_points.push_back({static_cast<size_t>(stream->covered_samples()), splits == 2 ? previous : stream->text()});
            previous = stream->text();
            if (timeline && stream->text() != shown) {
                shown = stream->text();
                std::printf("%6zu ms heard, %6lld ms covered: %s\n", fed / 16, static_cast<long long>(stream->covered_samples() / 16), shown.c_str());
            }
        }
        longest_ms = std::max(longest_ms, took);
    }
    start = now_ms();
    if (stream->finish() != TRANSCRIBE_OK) fail("finish");
    const double finish_ms = now_ms() - start;

    rusage usage{};
    getrusage(RUSAGE_SELF, &usage);
    const double audio_ms = static_cast<double>(audio.size()) / 16;
    std::fprintf(stderr,
                 "commit %d right %d threads %d: load %.0f ms, open %.0f ms, %.0f s of audio: feed %.0f ms, %d previews %.0f ms "
                 "(%.1f each), finish %.0f ms, longest step %.0f ms, %.1f times faster than speech, peak memory %ld MB\n",
                 commit, right, threads, load_ms, open_ms, audio_ms / 1000, feed_ms, previews, previews_ms,
                 previews > 0 ? previews_ms / previews : 0.0, finish_ms, longest_ms,
                 audio_ms / (feed_ms + previews_ms + finish_ms), usage.ru_maxrss / 1024);
    std::printf("%s\n", stream->text().c_str());

    stream.reset();
    for (const Split &split : split_points) {
        auto next = Asr4AllStream::open(model, threads, commit, right, dictionary);
        if (next == nullptr) fail("Opening the next stream");
        const int left = static_cast<int>(audio.size() - split.start);
        if (next->feed(audio.data() + split.start, left) != TRANSCRIBE_OK) fail("feed after a split");
        if (next->finish() != TRANSCRIBE_OK) fail("finish after a split");
        std::printf("%zu\t%s\t%s\n", split.start / 16, split.shown.c_str(), next->text().c_str());
    }
    transcribe_model_free(model);
}
