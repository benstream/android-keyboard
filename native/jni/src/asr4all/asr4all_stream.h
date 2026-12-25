#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <string>

#include "transcribe.h"

/** One recording. Everything except cancel() must be called from one thread at a time. */
class Asr4AllStream {
public:
    /** Returns null if the stream could not be opened. The model must outlive the stream. */
    static std::unique_ptr<Asr4AllStream> open(
            transcribe_model *model, int threads, int commit_frames, int right_context_frames, const std::string &dictionary);
    ~Asr4AllStream();

    Asr4AllStream(const Asr4AllStream &) = delete;
    Asr4AllStream &operator=(const Asr4AllStream &) = delete;

    /** Takes 16 kHz mono audio. Does not change text(). */
    transcribe_status feed(const float *samples, int count);

    /** Updates text() with the newest audio. The words at its end may still change. */
    transcribe_status preview();

    /** Updates text() with all audio. Nothing can be fed after this. */
    transcribe_status finish();

    /** Makes the call that is running, and every later one, fail quickly. */
    void cancel() { cancelled = true; }

    const std::string &text() const { return shown_text; }

    /** text() has every word in this many samples from the start of the recording, and no later ones. */
    int64_t covered_samples() const { return shown_samples; }

private:
    Asr4AllStream() = default;
    transcribe_status begin(int commit_frames, int right_context_frames, const char *dictionary);
    transcribe_status show(int64_t samples);

    transcribe_session *session = nullptr;
    std::atomic<bool> cancelled{false};
    int64_t commit_samples = 0;
    int64_t fed_samples = 0;
    std::string shown_text;
    int64_t shown_samples = 0;
};
