#include "automation_jni.h"
#include "llama.h"
#include <cmath>
#include <memory>
#include <vector>

static llama_token sample_constrained(llama_context *context, const llama_vocab *vocab,
                                      llama_sampler *grammar, llama_sampler *constrained) {
    const auto *logits = llama_get_logits_ith(context, -1);
    if (!logits) return LLAMA_TOKEN_NULL;
    const auto *best = std::max_element(logits, logits + llama_vocab_n_tokens(vocab));
    llama_token_data candidate{static_cast<llama_token>(best - logits), *best, 0.0f};
    if (std::isfinite(candidate.logit)) {
        // A valid highest-scoring token wins the constrained greedy choice as well.
        llama_token_data_array single{&candidate, 1, -1, true};
        llama_sampler_apply(grammar, &single);
        if (std::isfinite(candidate.logit)) {
            llama_sampler_accept(constrained, candidate.id);
            return candidate.id;
        }
    }
    return llama_sampler_sample(constrained, context, -1);
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_financialgps_automation_BudgetBuddyLlama_load(JNIEnv *env, jobject, jbyteArray path, jlong timeout) {
    static const bool initialized = [] { llama_backend_init(); return true; }();
    if (!initialized || timeout <= 0) return 0;
    auto deadline = make_deadline(timeout);
    auto params = llama_model_default_params();
    params.n_gpu_layers = 0;
    params.progress_callback = [](float, void *data) { return !timed_out(data); };
    params.progress_callback_user_data = &deadline;
    return reinterpret_cast<jlong>(llama_model_load_from_file(bytes(env, path).c_str(), params));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_financialgps_automation_BudgetBuddyLlama_complete(JNIEnv *env, jobject, jlong handle, jbyteArray user,
                                                           jbyteArray grammar, jlong timeout) {
    auto *model = reinterpret_cast<llama_model *>(handle);
    if (!model || timeout <= 0) return nullptr;
    auto deadline = make_deadline(timeout);
    const auto *vocab = llama_model_get_vocab(model);
    const auto request = bytes(env, user);
    const auto rules = bytes(env, grammar);
    const auto prompt = "<|im_start|>system\nYou are BudgetBuddy's local classifier. Return one JSON tool call.<|im_end|>\n"
        "<|im_start|>user\n" + request + "<|im_end|>\n<|im_start|>assistant\n";
    std::vector<llama_token> tokens(1536);
    const auto count = llama_tokenize(vocab, prompt.data(), static_cast<int>(prompt.size()), tokens.data(),
                                      static_cast<int>(tokens.size()), false, true);
    if (count <= 0) return nullptr;
    tokens.resize(count);
    auto settings = llama_context_default_params();
    settings.n_ctx = 2048;
    settings.n_batch = 1536;
    settings.n_threads = settings.n_threads_batch = inference_threads();
    std::unique_ptr<llama_context, decltype(&llama_free)> context(llama_init_from_model(model, settings), llama_free);
    if (!context) return nullptr;
    llama_set_abort_callback(context.get(), timed_out, &deadline);
    if (llama_decode(context.get(), llama_batch_get_one(tokens.data(), count)) != 0) return nullptr;

    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    auto *constraint = llama_sampler_init_grammar(vocab, rules.c_str(), "root");
    if (!sampler || !constraint) return nullptr;
    llama_sampler_chain_add(sampler.get(), constraint);
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());

    std::string response;
    for (int index = 0; index < 384 && !timed_out(&deadline); ++index) {
        auto token = sample_constrained(context.get(), vocab, constraint, sampler.get());
        if (token < 0) return nullptr;
        if (llama_vocab_is_eog(vocab, token)) return utf8(env, response);
        char piece[512];
        const auto length = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (length < 0) return nullptr;
        response.append(piece, static_cast<size_t>(length));
        if (response.size() > 4096) return nullptr;
        if (llama_decode(context.get(), llama_batch_get_one(&token, 1)) != 0) break;
    }
    return timed_out(&deadline) ? nullptr : utf8(env, response);
}

extern "C" JNIEXPORT void JNICALL
Java_app_financialgps_automation_BudgetBuddyLlama_free(JNIEnv *, jobject, jlong handle) {
    if (handle != 0) llama_model_free(reinterpret_cast<llama_model *>(handle));
}
