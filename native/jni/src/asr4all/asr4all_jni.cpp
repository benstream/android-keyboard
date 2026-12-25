#include <android/log.h>
#include <jni.h>

#include <cstdint>
#include <iterator>
#include <string>
#include <vector>

#include "asr4all_stream.h"

namespace {

void log_message(transcribe_log_level level, const char *message, void *) {
    if (level == TRANSCRIBE_LOG_LEVEL_ERROR) __android_log_write(ANDROID_LOG_ERROR, "asr4all", message);
}

Asr4AllStream *as_stream(jlong handle) {
    return reinterpret_cast<Asr4AllStream *>(handle);
}

jlong open_model(JNIEnv *env, jobject, jstring path) {
    const char *chars = env->GetStringUTFChars(path, nullptr);
    if (chars == nullptr) return 0;

    transcribe_model_load_params params;
    transcribe_model_load_params_init(&params);
    params.backend = TRANSCRIBE_BACKEND_CPU;

    transcribe_model *model = nullptr;
    transcribe_model_load_file(chars, &params, &model);
    env->ReleaseStringUTFChars(path, chars);
    return reinterpret_cast<jlong>(model);
}

void close_model(JNIEnv *, jobject, jlong model) {
    transcribe_model_free(reinterpret_cast<transcribe_model *>(model));
}

jlong open_stream(JNIEnv *env, jobject, jlong model, jint threads, jint commit_frames, jint right_context_frames, jbyteArray dictionary) {
    std::string words(env->GetArrayLength(dictionary), '\0');
    env->GetByteArrayRegion(dictionary, 0, static_cast<jsize>(words.size()), reinterpret_cast<jbyte *>(words.data()));
    return reinterpret_cast<jlong>(Asr4AllStream::open(
            reinterpret_cast<transcribe_model *>(model), threads, commit_frames, right_context_frames, words).release());
}

void close_stream(JNIEnv *, jobject, jlong handle) {
    delete as_stream(handle);
}

jint feed(JNIEnv *env, jobject, jlong handle, jfloatArray samples) {
    std::vector<float> pcm(env->GetArrayLength(samples));
    env->GetFloatArrayRegion(samples, 0, static_cast<jsize>(pcm.size()), pcm.data());
    return as_stream(handle)->feed(pcm.data(), static_cast<int>(pcm.size()));
}

jint preview(JNIEnv *, jobject, jlong handle) {
    return as_stream(handle)->preview();
}

jint finish(JNIEnv *, jobject, jlong handle) {
    return as_stream(handle)->finish();
}

void cancel(JNIEnv *, jobject, jlong handle) {
    as_stream(handle)->cancel();
}

jlong covered_samples(JNIEnv *, jobject, jlong handle) {
    return as_stream(handle)->covered_samples();
}

// UTF-8 bytes, because NewStringUTF only takes Java's modified UTF-8
jbyteArray text(JNIEnv *env, jobject, jlong handle) {
    const std::string &text = as_stream(handle)->text();
    const auto size = static_cast<jsize>(text.size());
    jbyteArray result = env->NewByteArray(size);
    if (result != nullptr) env->SetByteArrayRegion(result, 0, size, reinterpret_cast<const jbyte *>(text.data()));
    return result;
}

const JNINativeMethod METHODS[] = {
        {"openModel", "(Ljava/lang/String;)J", reinterpret_cast<void *>(open_model)},
        {"closeModel", "(J)V", reinterpret_cast<void *>(close_model)},
        {"openStream", "(JIII[B)J", reinterpret_cast<void *>(open_stream)},
        {"closeStream", "(J)V", reinterpret_cast<void *>(close_stream)},
        {"feed", "(J[F)I", reinterpret_cast<void *>(feed)},
        {"preview", "(J)I", reinterpret_cast<void *>(preview)},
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
