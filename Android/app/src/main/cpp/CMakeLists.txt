cmake_minimum_required(VERSION 3.22.1)
project(vocalchat_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ============ 1) 原有库：voicebox_silk（SILK 编解码）============
file(GLOB SILK_SOURCES CONFIGURE_DEPENDS "third_party/silk/src/*.c")
add_library(voicebox_silk SHARED qq_silk.cpp ${SILK_SOURCES})
target_include_directories(voicebox_silk PRIVATE third_party/silk/interface third_party/silk/src)
target_compile_definitions(voicebox_silk PRIVATE NO_ASM)

# ============ 2) 原有库：voicebox_device_npu（高通 Hexagon NPU 探测）============
add_library(voicebox_device_npu SHARED device_npu.cpp)
target_link_libraries(voicebox_device_npu PRIVATE dl)

# ============ 3) 新增库：vocalchat-llm（llama.cpp GGUF 本地推理）============
# 裁剪 llama.cpp：只留 CPU 推理核心，砍掉 server/common/openssl/openmp
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI       OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)
set(LLAMA_ALL_WARNINGS   OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE          OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS     OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES  OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS    OFF)

add_subdirectory(llama.cpp)

add_library(vocalchat-llm SHARED llm_bridge.cpp)
target_link_libraries(vocalchat-llm PRIVATE llama)
target_compile_options(vocalchat-llm PRIVATE -O2 -Wno-deprecated-declarations)