cmake_minimum_required(VERSION 3.22)
project(BudgetBuddyAutomation LANGUAGES C CXX)

include(FetchContent)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(GGML_CUDA OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)

if(NOT ANDROID)
    find_package(JNI REQUIRED)
endif()

if(BACKEND STREQUAL "llama")
    set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
    FetchContent_Declare(runtime
        URL https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b6745
        URL_HASH SHA256=ac2644d8235f2a18210df45ab4fa8b49f865117718fe87f51670ea03e1ea5fe0
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
elseif(BACKEND STREQUAL "whisper")
    set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
    FetchContent_Declare(runtime
        URL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.8.1
        URL_HASH SHA256=b7c6b05635e5fda85cbcc5a012d29b3a4ca1cc22d9fa54d5b6c33e4ac271e5e0
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
else()
    message(FATAL_ERROR "Set BACKEND to llama or whisper")
endif()

FetchContent_MakeAvailable(runtime)
add_library(budgetbuddy_${BACKEND} SHARED ${BACKEND}_bridge.cpp)
target_include_directories(budgetbuddy_${BACKEND} PRIVATE ${JNI_INCLUDE_DIRS})
target_link_libraries(budgetbuddy_${BACKEND} PRIVATE ${BACKEND})
set_target_properties(budgetbuddy_${BACKEND} PROPERTIES CXX_STANDARD 17)
if(CMAKE_SYSTEM_NAME STREQUAL "Linux" OR ANDROID)
    target_link_options(budgetbuddy_${BACKEND} PRIVATE "-Wl,--exclude-libs,ALL")
endif()
install(TARGETS budgetbuddy_${BACKEND} LIBRARY DESTINATION . COMPONENT budgetbuddy-runtime RUNTIME DESTINATION . COMPONENT budgetbuddy-runtime)
