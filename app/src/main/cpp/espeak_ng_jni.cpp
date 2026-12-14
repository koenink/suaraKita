#include <jni.h>
#include <espeak-ng/speak_lib.h>
#include <mutex>
#include <string>

namespace {
std::mutex g_mutex;
bool g_initialized = false;
int g_sample_rate = 0;

std::string fromJava(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_id_suarakita_personaltts_EspeakNgNative_nativeInitialize(
        JNIEnv* env, jobject /* thiz */, jstring dataRoot) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_initialized) {
        const std::string root = fromJava(env, dataRoot);
        if (root.empty()) return JNI_FALSE;
        g_sample_rate = espeak_Initialize(
            AUDIO_OUTPUT_SYNCHRONOUS, 0, root.c_str(), espeakINITIALIZE_DONT_EXIT);
        if (g_sample_rate <= 0) return JNI_FALSE;
        g_initialized = true;
    }
    return espeak_SetVoiceByName("id") == EE_OK ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_id_suarakita_personaltts_EspeakNgNative_nativeTextToPhonemes(
        JNIEnv* env, jobject /* thiz */, jstring text) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_initialized || text == nullptr) return env->NewStringUTF("");

    const std::string source = fromJava(env, text);
    if (source.empty()) return env->NewStringUTF("");

    // The Python Arbo frontend uses eSpeak IPA with no phone tie and no
    // separator between individual IPA symbols. Keep clause outputs apart.
    const void* cursor = source.c_str();
    std::string output;
    int guard = 0;
    while (cursor != nullptr && guard++ < 4096) {
        const char* clause = espeak_TextToPhonemes(
            &cursor, espeakCHARS_UTF8, espeakPHONEMES_IPA);
        if (clause == nullptr) break;
        if (*clause != '\0') {
            if (!output.empty()) output.push_back(' ');
            output.append(clause);
        }
    }
    return env->NewStringUTF(output.c_str());
}
