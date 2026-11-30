#include <jni.h>
#include <android/log.h>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>

#include "kokoro.h"
#include "orpheus.h"
#include "ggml-backend.h"

#define LOG_TAG "edgetts-jni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::string jstr_to_utf8(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    if (!chars || env->ExceptionCheck()) {
        return {};
    }
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

void throw_illegal_arg(JNIEnv* env, const char* msg) {
    jclass ex = env->FindClass("java/lang/IllegalArgumentException");
    if (ex != nullptr) {
        env->ThrowNew(ex, msg);
        env->DeleteLocalRef(ex);
    }
}

struct KokoroHandle {
    kokoro_context* ctx = nullptr;
    std::mutex mu;
};

struct OrpheusHandle {
    orpheus_context* ctx = nullptr;
    std::mutex mu;
    std::mutex state_mu;
};

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeInitKokoro(
    JNIEnv* env, jobject /*thiz*/,
    jstring modelPath, jstring voicePathOrId, jstring lang, jint threads, jboolean useGpu) {
    std::string m_path = jstr_to_utf8(env, modelPath);
    std::string v_arg = jstr_to_utf8(env, voicePathOrId);
    std::string l_arg = jstr_to_utf8(env, lang);
    if (m_path.empty()) {
        throw_illegal_arg(env, "Kokoro model path cannot be empty");
        return 0L;
    }

    kokoro_context_params params = kokoro_context_default_params();
    params.n_threads = threads > 0 ? threads : 4;
    params.use_gpu = (useGpu == JNI_TRUE);
    params.verbosity = 0;
    if (!l_arg.empty() && l_arg.size() < sizeof(params.espeak_lang)) {
        std::strncpy(params.espeak_lang, l_arg.c_str(), sizeof(params.espeak_lang) - 1);
        params.espeak_lang[sizeof(params.espeak_lang) - 1] = '\0';
    }

    kokoro_context* ctx = kokoro_init_from_file(m_path.c_str(), params);
    if (!ctx) {
        LOGE("Failed to initialize Kokoro from %s", m_path.c_str());
        return 0L;
    }

    if (!v_arg.empty()) {
        if (v_arg.find('/') != std::string::npos || v_arg.find(".gguf") != std::string::npos) {
            kokoro_load_voice_pack(ctx, v_arg.c_str());
        } else {
            kokoro_select_embedded_voice(ctx, v_arg.c_str());
        }
    }

    auto* handle = new KokoroHandle();
    handle->ctx = ctx;
    return reinterpret_cast<jlong>(handle);
}

JNIEXPORT jfloatArray JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSynthesizeKokoro(
    JNIEnv* env, jobject /*thiz*/, jlong handlePtr, jstring text, jfloat speed) {
    auto* handle = reinterpret_cast<KokoroHandle*>(handlePtr);
    if (!handle || !handle->ctx) {
        throw_illegal_arg(env, "Invalid Kokoro handle");
        return nullptr;
    }
    std::string input = jstr_to_utf8(env, text);
    if (input.empty()) {
        return env->NewFloatArray(0);
    }

    std::lock_guard<std::mutex> lock(handle->mu);
    if (speed > 0.25f && speed <= 4.0f) {
        // Kokoro length_scale: >1.0 = slower, <1.0 = faster
        kokoro_set_length_scale(handle->ctx, 1.0f / speed);
    }
    int n_samples = 0;
    float* pcm = kokoro_synthesize(handle->ctx, input.c_str(), &n_samples);
    if (!pcm || n_samples <= 0) {
        if (pcm) kokoro_pcm_free(pcm);
        return env->NewFloatArray(0);
    }

    jfloatArray out = env->NewFloatArray(n_samples);
    if (out != nullptr && !env->ExceptionCheck()) {
        env->SetFloatArrayRegion(out, 0, n_samples, pcm);
    }
    kokoro_pcm_free(pcm);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSetKokoroVoice(
    JNIEnv* env, jobject /*thiz*/, jlong handlePtr, jstring voicePathOrId) {
    auto* handle = reinterpret_cast<KokoroHandle*>(handlePtr);
    if (!handle || !handle->ctx) return -1;
    std::string v_arg = jstr_to_utf8(env, voicePathOrId);
    if (v_arg.empty()) return -1;
    std::lock_guard<std::mutex> lock(handle->mu);
    if (v_arg.find('/') != std::string::npos || v_arg.find(".gguf") != std::string::npos) {
        return kokoro_load_voice_pack(handle->ctx, v_arg.c_str());
    }
    return kokoro_select_embedded_voice(handle->ctx, v_arg.c_str());
}

JNIEXPORT jint JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSetKokoroLanguage(
    JNIEnv* env, jobject /*thiz*/, jlong handlePtr, jstring lang) {
    auto* handle = reinterpret_cast<KokoroHandle*>(handlePtr);
    if (!handle || !handle->ctx) return -1;
    std::string l_arg = jstr_to_utf8(env, lang);
    if (l_arg.empty()) return -1;
    std::lock_guard<std::mutex> lock(handle->mu);
    return kokoro_set_language(handle->ctx, l_arg.c_str());
}

JNIEXPORT void JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeFreeKokoro(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handlePtr) {
    auto* handle = reinterpret_cast<KokoroHandle*>(handlePtr);
    if (!handle) return;
    {
        std::lock_guard<std::mutex> lock(handle->mu);
        if (handle->ctx) {
            kokoro_free(handle->ctx);
            handle->ctx = nullptr;
        }
    }
    delete handle;
}

JNIEXPORT jlong JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeInitOrpheus(
    JNIEnv* env, jobject /*thiz*/,
    jstring modelPath, jstring snacPath, jint threads, jboolean useGpu, jfloat temperature) {
    std::string m_path = jstr_to_utf8(env, modelPath);
    std::string s_path = jstr_to_utf8(env, snacPath);
    if (m_path.empty() || s_path.empty()) {
        throw_illegal_arg(env, "Orpheus model and SNAC codec paths cannot be empty");
        return 0L;
    }

    orpheus_context_params params = orpheus_context_default_params();
    params.n_threads = threads > 0 ? threads : 4;
    params.use_gpu = (useGpu == JNI_TRUE);
    params.temperature = temperature > 0.0f ? temperature : 0.6f;
    params.verbosity = 0;

    orpheus_context* ctx = orpheus_init_from_file(m_path.c_str(), params);
    if (!ctx) {
        LOGE("Failed to initialize Orpheus from %s", m_path.c_str());
        return 0L;
    }
    if (orpheus_set_codec_path(ctx, s_path.c_str()) != 0) {
        LOGE("Failed to set SNAC codec path %s", s_path.c_str());
        orpheus_free(ctx);
        return 0L;
    }

    auto* handle = new OrpheusHandle();
    handle->ctx = ctx;
    return reinterpret_cast<jlong>(handle);
}

JNIEXPORT jfloatArray JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSynthesizeOrpheus(
    JNIEnv* env, jobject /*thiz*/, jlong handlePtr, jstring text, jstring speakerOrEmpty) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle || !handle->ctx) {
        throw_illegal_arg(env, "Invalid Orpheus handle");
        return nullptr;
    }
    std::string input = jstr_to_utf8(env, text);
    std::string speaker = jstr_to_utf8(env, speakerOrEmpty);
    if (input.empty()) {
        return env->NewFloatArray(0);
    }

    std::lock_guard<std::mutex> lock(handle->mu);
    if (!speaker.empty()) {
        orpheus_set_speaker_by_name(handle->ctx, speaker.c_str());
    } else {
        orpheus_clear_speaker(handle->ctx);
    }
    int n_samples = 0;
    float* pcm = orpheus_synthesize(handle->ctx, input.c_str(), &n_samples);
    if (!pcm || n_samples <= 0) {
        if (pcm) orpheus_pcm_free(pcm);
        return env->NewFloatArray(0);
    }

    jfloatArray out = env->NewFloatArray(n_samples);
    if (out != nullptr && !env->ExceptionCheck()) {
        env->SetFloatArrayRegion(out, 0, n_samples, pcm);
    }
    orpheus_pcm_free(pcm);
    return out;
}

JNIEXPORT jfloatArray JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSynthesizeOrpheusZeroShot(
    JNIEnv* env, jobject /*thiz*/, jlong handlePtr, jstring refTranscript, jintArray refTokenNums, jstring targetText) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle || !handle->ctx) {
        throw_illegal_arg(env, "Invalid Orpheus handle");
        return nullptr;
    }
    std::string ref_tr = jstr_to_utf8(env, refTranscript);
    std::string tgt = jstr_to_utf8(env, targetText);
    if (tgt.empty()) {
        return env->NewFloatArray(0);
    }
    jsize n_ref = refTokenNums ? env->GetArrayLength(refTokenNums) : 0;
    jint* ref_ptr = (refTokenNums && n_ref > 0) ? env->GetIntArrayElements(refTokenNums, nullptr) : nullptr;

    std::lock_guard<std::mutex> lock(handle->mu);
    int n_samples = 0;
    float* pcm = orpheus_synthesize_zero_shot(
        handle->ctx, ref_tr.c_str(), reinterpret_cast<const int32_t*>(ref_ptr), static_cast<int>(n_ref), tgt.c_str(), &n_samples);
    if (ref_ptr) {
        env->ReleaseIntArrayElements(refTokenNums, ref_ptr, JNI_ABORT);
    }
    if (!pcm || n_samples <= 0) {
        if (pcm) orpheus_pcm_free(pcm);
        return env->NewFloatArray(0);
    }

    jfloatArray out = env->NewFloatArray(n_samples);
    if (out != nullptr && !env->ExceptionCheck()) {
        env->SetFloatArrayRegion(out, 0, n_samples, pcm);
    }
    orpheus_pcm_free(pcm);
    return out;
}

JNIEXPORT jfloat JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeGetOrpheusProgress(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handlePtr) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle) return 0.0f;
    std::lock_guard<std::mutex> state_lock(handle->state_mu);
    if (!handle->ctx) return 0.0f;
    const int permille = orpheus_get_progress_permille(handle->ctx);
    return static_cast<jfloat>(permille) / 1000.0f;
}

JNIEXPORT void JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeAbortOrpheus(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handlePtr) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle) return;
    std::lock_guard<std::mutex> state_lock(handle->state_mu);
    if (handle->ctx) {
        orpheus_request_abort(handle->ctx);
    }
}

JNIEXPORT void JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeSetOrpheusThreads(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handlePtr, jint threads) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle) return;
    std::lock_guard<std::mutex> lock(handle->mu);
    if (handle->ctx && threads > 0) {
        orpheus_set_n_threads(handle->ctx, threads);
    }
}

JNIEXPORT void JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeFreeOrpheus(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handlePtr) {
    auto* handle = reinterpret_cast<OrpheusHandle*>(handlePtr);
    if (!handle) return;
    {
        std::lock_guard<std::mutex> lock(handle->mu);
        std::lock_guard<std::mutex> state_lock(handle->state_mu);
        if (handle->ctx) {
            orpheus_free(handle->ctx);
            handle->ctx = nullptr;
        }
    }
    delete handle;
}

JNIEXPORT jstring JNICALL
Java_com_kinderman_pudinzinho_data_tts_EdgeTtsBridge_nativeGetSystemInfo(
    JNIEnv* env, jobject /*thiz*/) {
    std::string info = "EdgeTTS GGML (Kokoro-82M + Orpheus-3B + SNAC-24kHz) | Backends: ";
    const size_t n_devs = ggml_backend_dev_count();
    if (n_devs == 0) {
        info += "CPU";
    } else {
        for (size_t i = 0; i < n_devs; ++i) {
            if (i > 0) info += ", ";
            ggml_backend_dev_t dev = ggml_backend_dev_get(i);
            const char* name = dev ? ggml_backend_dev_name(dev) : nullptr;
            info += (name && *name) ? name : "CPU";
        }
    }
    return env->NewStringUTF(info.c_str());
}

} // extern "C"
