#include "automation_jni.h"
#include "whisper.h"
#include <memory>
#include <vector>

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_financialgps_automation_BudgetBuddyWhisper_transcribe(JNIEnv *env, jobject, jbyteArray path,
                                                               jfloatArray samples, jint count, jbyteArray vocabulary) {
    if (count <= 0 || count > env->GetArrayLength(samples) || count > 480000) return nullptr;
    auto context_params = whisper_context_default_params();
    context_params.use_gpu = false;
    std::unique_ptr<whisper_context, decltype(&whisper_free)> context(
        whisper_init_from_file_with_params(bytes(env, path).c_str(), context_params), whisper_free);
    if (!context) return nullptr;
    auto prompt = bytes(env, vocabulary);
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = inference_threads();
    params.language = "id";
    params.initial_prompt = prompt.c_str();
    params.print_progress = params.print_realtime = params.print_timestamps = false;
    params.no_context = true;
    std::vector<float> pcm(count);
    env->GetFloatArrayRegion(samples, 0, count, pcm.data());
    const int result = whisper_full(context.get(), params, pcm.data(), count);
    std::fill(pcm.begin(), pcm.end(), 0.0f);
    if (result != 0) return nullptr;
    std::string output;
    for (int i = 0; i < whisper_full_n_segments(context.get()); ++i) {
        output += whisper_full_get_segment_text(context.get(), i);
    }
    return utf8(env, output);
}
