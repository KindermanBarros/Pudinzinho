cmake_minimum_required(VERSION 3.22.1)
project(edgetts LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Always compile GGML tensor kernels with full optimization, even in Debug APKs.
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG")
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG")
add_compile_options(-O3 -DNDEBUG)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
endif()

# 16 KB page alignment for Android 15+
add_link_options(
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
    "-Wl,--exclude-libs,ALL"
)

option(EDGETTS_VULKAN "Enable Vulkan GGML backend when available" OFF)

# Build minimal GGML (CPU + optional Vulkan, no CUDA/Metal/tests/examples)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_STATIC ON CACHE BOOL "" FORCE)
set(GGML_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN ${EDGETTS_VULKAN} CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

add_subdirectory(ggml)

add_library(edgetts_core STATIC
    src/core/gguf_loader.cpp
    src/core/rvq.cpp
    src/core/kaldi_fbank.cpp
    src/core/audio_resample.cpp
    src/core/snac.cpp
    src/crispasr_imatrix.cpp
    src/phonemizer.cpp
    src/kokoro.cpp
    src/orpheus.cpp
)

target_include_directories(edgetts_core PUBLIC
    src
    ggml/include
    ggml/src
)

target_compile_options(edgetts_core PRIVATE
    -O3
    -fvisibility=hidden
    -Wno-unused-parameter
    -Wno-unused-function
    -Wno-sign-compare
)

target_link_libraries(edgetts_core PUBLIC
    ggml
    ggml-base
    ggml-cpu
)

add_library(edgetts SHARED
    jni/edgetts_jni.cpp
)

find_library(log-lib log)

target_include_directories(edgetts PRIVATE
    src
    ggml/include
)

target_compile_options(edgetts PRIVATE
    -O3
    -fvisibility=hidden
)

target_link_libraries(edgetts PRIVATE
    edgetts_core
    ${log-lib}
)
