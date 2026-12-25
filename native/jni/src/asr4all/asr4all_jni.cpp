#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <iterator>
#include <string>
#include <vector>

#include "transcribe.h"
#include "transcribe/asr4all.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "asr4all", __VA_ARGS__)

namespace {

constexpr int64_t SAMPLES_PER_MS = 16;
constexpr int64_t SAMPLES_PER_COMMIT_FRAME = 40 * SAMPLES_PER_MS;
constexpr int64_t SAMPLES_PER_FEATURE_FRAME = 20 * SAMPLES_PER_MS;

struct Stream {
    transcribe_session *session = nullptr;
    std::atomic<bool> cancelled{false};
    int64_t commit_samples = 0;
    int64_t fed_samples = 0;
    int64_t covered_samples = 0;
};

void log_message(transcribe_log_level level, const char *message, void *) {
    if (level == TRANSCRIBE_LOG_LEVEL_ERROR) LOGE("%s", message);
}

transcribe_status begin(Stream *stream, int commit_frames, int right_context_frames, const char *dictionary) {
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

    return transcribe_stream_begin(stream->session, &run, &params);
}

jlong open_model(JNIEnv *env, jobject, jstring path) {
    const char *chars = env->GetStringUTFChars(path, nullptr);
    if (chars == nullptr) return 0;

    transcribe_model_load_params params;
    transcribe_model_load_params_init(&params);
    params.backend = TRANSCRIBE_BACKEND_CPU;

    transcribe_model *model = nullptr;
    const transcribe_status status = transcribe_model_load_file(chars, &params, &model);
    env->ReleaseStringUTFChars(path, chars);

    if (status != TRANSCRIBE_OK) {
        LOGE("Failed to load model: %s", transcribe_status_string(status));
        return 0;
    }
    return reinterpret_cast<jlong>(model);
}

void close_model(JNIEnv *, jobject, jlong model) {
    transcribe_model_free(reinterpret_cast<transcribe_model *>(model));
}

jlong open_stream(JNIEnv *env, jobject, jlong model, jint threads, jint commit_frames, jint right_context_frames, jbyteArray dictionary) {
    std::string words(env->GetArrayLength(dictionary), '\0');
    env->GetByteArrayRegion(dictionary, 0, static_cast<jsize>(words.size()), reinterpret_cast<jbyte *>(words.data()));

    transcribe_session_params params;
    transcribe_session_params_init(&params);
    params.n_threads = threads;

    auto *stream = new Stream();
    stream->commit_samples = commit_frames * SAMPLES_PER_COMMIT_FRAME;

    transcribe_status status = transcribe_session_init(reinterpret_cast<transcribe_model *>(model), &params, &stream->session);
    if (status == TRANSCRIBE_OK) {
        transcribe_set_abort_callback(stream->session, [](void *data) {
            return static_cast<Stream *>(data)->cancelled.load();
        }, stream);
        status = begin(stream, commit_frames, right_context_frames, words.c_str());
        // The dictionary only helps with spelling, so a refused one must not stop voice typing
        if (status != TRANSCRIBE_OK && !words.empty()) status = begin(stream, commit_frames, right_context_frames, nullptr);
    }

    if (status != TRANSCRIBE_OK) {
        LOGE("Failed to open stream: %s", transcribe_status_string(status));
        transcribe_session_free(stream->session);
        delete stream;
        return 0;
    }
    return reinterpret_cast<jlong>(stream);
}

void close_stream(JNIEnv *, jobject, jlong handle) {
    auto *stream = reinterpret_cast<Stream *>(handle);
    transcribe_session_free(stream->session);
    delete stream;
}

void cancel(JNIEnv *, jobject, jlong handle) {
    reinterpret_cast<Stream *>(handle)->cancelled.store(true);
}

jint feed(JNIEnv *env, jobject, jlong handle, jfloatArray samples, jboolean decode_tail) {
    auto *stream = reinterpret_cast<Stream *>(handle);

    std::vector<float> pcm(env->GetArrayLength(samples));
    env->GetFloatArrayRegion(samples, 0, static_cast<jsize>(pcm.size()), pcm.data());

    transcribe_stream_update update;
    transcribe_stream_update_init(&update);

    if (!pcm.empty()) {
        const transcribe_status status = transcribe_stream_feed(stream->session, pcm.data(), static_cast<int>(pcm.size()), &update);
        if (status != TRANSCRIBE_OK) return status;
        stream->fed_samples += static_cast<int64_t>(pcm.size());
        // New committed text replaces the old tail, so the text now ends where the committed audio does
        if (update.result_changed) stream->covered_samples = update.audio_committed_ms * SAMPLES_PER_MS;
    }

    if (decode_tail) {
        const transcribe_status status = transcribe_stream_feed(stream->session, nullptr, 0, &update);
        if (status != TRANSCRIBE_OK) return status;
        // The tail is at most one commit long. Audio after that is only context and has no text yet.
        const int64_t whole_frames = stream->fed_samples / SAMPLES_PER_FEATURE_FRAME * SAMPLES_PER_FEATURE_FRAME;
        stream->covered_samples = std::min(whole_frames, update.audio_committed_ms * SAMPLES_PER_MS + stream->commit_samples);
    }
    return TRANSCRIBE_OK;
}

jint finish(JNIEnv *, jobject, jlong handle) {
    auto *stream = reinterpret_cast<Stream *>(handle);
    const transcribe_status status = transcribe_stream_finalize(stream->session, nullptr);
    if (status == TRANSCRIBE_OK) stream->covered_samples = stream->fed_samples;
    return status;
}

jlong covered_samples(JNIEnv *, jobject, jlong handle) {
    return reinterpret_cast<Stream *>(handle)->covered_samples;
}

// UTF-8 bytes, because NewStringUTF only takes Java's modified UTF-8
jbyteArray text(JNIEnv *env, jobject, jlong handle) {
    transcribe_stream_text text;
    transcribe_stream_text_init(&text);
    const transcribe_status status = transcribe_stream_get_text(reinterpret_cast<Stream *>(handle)->session, &text);

    const jsize size = status == TRANSCRIBE_OK ? static_cast<jsize>(text.full_text_bytes) : 0;
    jbyteArray result = env->NewByteArray(size);
    if (result != nullptr && size > 0) {
        env->SetByteArrayRegion(result, 0, size, reinterpret_cast<const jbyte *>(text.full_text));
    }
    return result;
}

const JNINativeMethod METHODS[] = {
        {"openModel", "(Ljava/lang/String;)J", reinterpret_cast<void *>(open_model)},
        {"closeModel", "(J)V", reinterpret_cast<void *>(close_model)},
        {"openStream", "(JIII[B)J", reinterpret_cast<void *>(open_stream)},
        {"closeStream", "(J)V", reinterpret_cast<void *>(close_stream)},
        {"feed", "(J[FZ)I", reinterpret_cast<void *>(feed)},
        {"finish", "(J)I", reinterpret_cast<void *>(finish)},
        {"cancel", "(J)V", reinterpret_cast<void *>(cancel)},
        {"coveredSamples", "(J)J", reinterpret_cast<void *>(covered_samples)},
        {"text", "(J)[B", reinterpret_cast<void *>(text)},
};

} // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;

    jclass clazz = env->FindClass("org/futo/voiceinput/shared/asr4all/Asr4AllNative");
    if (clazz == nullptr) return JNI_ERR;
    if (env->RegisterNatives(clazz, METHODS, static_cast<jint>(std::size(METHODS))) != JNI_OK) return JNI_ERR;

    transcribe_log_set(log_message, nullptr);
    return JNI_VERSION_1_6;
}
