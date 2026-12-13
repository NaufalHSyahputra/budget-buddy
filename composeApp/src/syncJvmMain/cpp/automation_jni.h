#pragma once

#include <jni.h>
#include <algorithm>
#include <chrono>
#include <string>
#include <thread>

inline std::string bytes(JNIEnv *env, jbyteArray array) {
    const auto size = env->GetArrayLength(array);
    std::string value(size, '\0');
    env->GetByteArrayRegion(array, 0, size, reinterpret_cast<jbyte *>(value.data()));
    return value;
}

inline jbyteArray utf8(JNIEnv *env, const std::string &value) {
    auto result = env->NewByteArray(static_cast<jsize>(value.size()));
    if (result != nullptr) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(value.size()),
                                reinterpret_cast<const jbyte *>(value.data()));
    }
    return result;
}

inline int inference_threads() {
    return static_cast<int>(std::clamp(std::thread::hardware_concurrency(), 1u, 6u));
}

using time_point = std::chrono::steady_clock::time_point;

inline bool timed_out(void *deadline) {
    return std::chrono::steady_clock::now() >= *static_cast<time_point *>(deadline);
}

inline time_point make_deadline(jlong millis) {
    return std::chrono::steady_clock::now() + std::chrono::milliseconds(millis);
}
