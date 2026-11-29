#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <cstring>
#include <string>
#include "whisper.h"

static std::atomic<bool> g_abort(false);

struct CbData { JNIEnv* env; jobject cb; jmethodID mid; };

static void progress_cb(struct whisper_context*, struct whisper_state*, int progress, void* ud) {
    CbData* d = (CbData*) ud;
    if (d && d->cb && d->mid) d->env->CallVoidMethod(d->cb, d->mid, (jint) progress);
}
static bool abort_cb(void*) { return g_abort.load(); }

extern "C" {

JNIEXPORT jlong JNICALL Java_com_aikaraoke_studio_core_WhisperNative_nativeLoad(JNIEnv* env, jobject, jstring path) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    struct whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    struct whisper_context* ctx = whisper_init_from_file_with_params(p, cp);
    env->ReleaseStringUTFChars(path, p);
    return (jlong) ctx;
}

JNIEXPORT void JNICALL Java_com_aikaraoke_studio_core_WhisperNative_nativeFree(JNIEnv*, jobject, jlong h) {
    if (h) whisper_free((struct whisper_context*) h);
}

JNIEXPORT void JNICALL Java_com_aikaraoke_studio_core_WhisperNative_nativeCancel(JNIEnv*, jobject) {
    g_abort.store(true);
}

JNIEXPORT jobjectArray JNICALL Java_com_aikaraoke_studio_core_WhisperNative_nativeRun(
        JNIEnv* env, jobject, jlong h, jfloatArray audio, jstring lang, jint threads, jobject cb) {
    struct whisper_context* ctx = (struct whisper_context*) h;
    jsize n = env->GetArrayLength(audio);
    jfloat* data = env->GetFloatArrayElements(audio, nullptr);
    const char* l = env->GetStringUTFChars(lang, nullptr);

    struct whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wp.print_realtime = false; wp.print_progress = false; wp.print_timestamps = false; wp.print_special = false;
    wp.translate = false;
    wp.language = l;
    wp.detect_language = (strcmp(l, "auto") == 0);
    wp.n_threads = threads;
    // kelime bazlı zaman damgası: her segment tek kelime
    wp.token_timestamps = true;
    wp.max_len = 1;
    wp.split_on_word = true;

    CbData cbd{env, cb, nullptr};
    if (cb) {
        jclass c = env->GetObjectClass(cb);
        cbd.mid = env->GetMethodID(c, "onProgress", "(I)V");
    }
    wp.progress_callback = progress_cb;
    wp.progress_callback_user_data = &cbd;
    wp.abort_callback = abort_cb;
    wp.abort_callback_user_data = nullptr;

    g_abort.store(false);
    int rc = whisper_full(ctx, wp, data, (int) n);
    env->ReleaseFloatArrayElements(audio, data, JNI_ABORT);
    env->ReleaseStringUTFChars(lang, l);
    if (rc != 0) return nullptr;

    int ns = whisper_full_n_segments(ctx);
    jclass sc = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(ns, sc, nullptr);
    for (int i = 0; i < ns; i++) {
        long long t0 = whisper_full_get_segment_t0(ctx, i) * 10LL;
        long long t1 = whisper_full_get_segment_t1(ctx, i) * 10LL;
        std::string s = std::to_string(t0) + "|" + std::to_string(t1) + "|" + whisper_full_get_segment_text(ctx, i);
        env->SetObjectArrayElement(arr, i, env->NewStringUTF(s.c_str()));
    }
    return arr;
}

}
