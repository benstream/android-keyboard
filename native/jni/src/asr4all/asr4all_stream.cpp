#include "asr4all_stream.h"

#include <algorithm>

#include "transcribe/asr4all.h"

namespace {

constexpr int64_t SAMPLES_PER_MS = 16;
constexpr int64_t SAMPLES_PER_COMMIT_FRAME = 40 * SAMPLES_PER_MS;
constexpr int64_t SAMPLES_PER_FEATURE_FRAME = 20 * SAMPLES_PER_MS;

} // namespace

std::unique_ptr<Asr4AllStream> Asr4AllStream::open(
        transcribe_model *model, int threads, int commit_frames, int right_context_frames, const std::string &dictionary) {
    transcribe_session_params params;
    transcribe_session_params_init(&params);
    params.n_threads = threads;

    std::unique_ptr<Asr4AllStream> stream(new Asr4AllStream());
    if (transcribe_session_init(model, &params, &stream->session) != TRANSCRIBE_OK) return nullptr;
    transcribe_set_abort_callback(stream->session, [](void *data) {
        return static_cast<Asr4AllStream *>(data)->cancelled.load();
    }, stream.get());

    stream->commit_samples = commit_frames * SAMPLES_PER_COMMIT_FRAME;
    transcribe_status status = stream->begin(commit_frames, right_context_frames, dictionary.c_str());
    // The dictionary only helps with spelling, so a refused one must not stop voice typing
    if (status != TRANSCRIBE_OK && !dictionary.empty()) {
        status = stream->begin(commit_frames, right_context_frames, nullptr);
    }
    return status == TRANSCRIBE_OK ? std::move(stream) : nullptr;
}

Asr4AllStream::~Asr4AllStream() {
    transcribe_session_free(session);
}

transcribe_status Asr4AllStream::begin(int commit_frames, int right_context_frames, const char *dictionary) {
    transcribe_asr4all_stream_ext asr4all;
    transcribe_asr4all_stream_ext_init(&asr4all);
    asr4all.commit_frames = commit_frames;
    asr4all.right_ctx_frames = right_context_frames;
    asr4all.custom_dictionary = dictionary;

    transcribe_run_params run;
    transcribe_run_params_init(&run);
    run.language = "en";

    transcribe_stream_params params;
    transcribe_stream_params_init(&params);
    params.family = &asr4all.ext;

    return transcribe_stream_begin(session, &run, &params);
}

transcribe_status Asr4AllStream::feed(const float *samples, int count) {
    if (count == 0) return TRANSCRIBE_OK;
    const transcribe_status status = transcribe_stream_feed(session, samples, count, nullptr);
    if (status == TRANSCRIBE_OK) fed_samples += count;
    return status;
}

transcribe_status Asr4AllStream::preview() {
    transcribe_stream_update update;
    transcribe_stream_update_init(&update);
    const transcribe_status status = transcribe_stream_feed(session, nullptr, 0, &update);
    if (status != TRANSCRIBE_OK) return status;

    // audio_committed_ms counts audio whose words are held back for the dictionary. Only this tail
    // decode adds those words to the text, so feed() must not report progress. The tail is at most one
    // commit long, and audio after it is only context that has no text yet.
    const int64_t whole_frames = fed_samples / SAMPLES_PER_FEATURE_FRAME * SAMPLES_PER_FEATURE_FRAME;
    return show(std::min(whole_frames, update.audio_committed_ms * SAMPLES_PER_MS + commit_samples));
}

transcribe_status Asr4AllStream::finish() {
    const transcribe_status status = transcribe_stream_finalize(session, nullptr);
    return status == TRANSCRIBE_OK ? show(fed_samples) : status;
}

transcribe_status Asr4AllStream::show(int64_t samples) {
    transcribe_stream_text text;
    transcribe_stream_text_init(&text);
    const transcribe_status status = transcribe_stream_get_text(session, &text);
    if (status != TRANSCRIBE_OK) return status;
    shown_text.assign(text.full_text, text.full_text_bytes);
    shown_samples = samples;
    return status;
}
