cmake_minimum_required(VERSION 3.22.1)
project(suaraKitaEspeak LANGUAGES C CXX)

if(NOT DEFINED ESPEAK_DATA_OUTPUT)
    message(FATAL_ERROR "ESPEAK_DATA_OUTPUT must point to the Gradle generated data directory")
endif()

set(ESPEAK_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/third_party/espeak-ng")
if(NOT EXISTS "${ESPEAK_ROOT}/CMakeLists.txt")
    message(FATAL_ERROR "eSpeak NG source is missing. The Android workflow must check out espeak-ng into app/src/main/cpp/third_party/espeak-ng")
endif()

# eSpeak NG is used only as a text-to-phoneme frontend here. Audio synthesis
# is performed by the ArboTTS ONNX model, so playback-oriented features are off.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTS OFF CACHE BOOL "" FORCE)
set(USE_ASYNC OFF CACHE BOOL "" FORCE)
set(USE_MBROLA OFF CACHE BOOL "" FORCE)
set(USE_LIBSONIC OFF CACHE BOOL "" FORCE)
set(USE_SPEECHPLAYER OFF CACHE BOOL "" FORCE)
set(COMPILE_INTONATIONS OFF CACHE BOOL "" FORCE)

add_subdirectory("${ESPEAK_ROOT}" "${CMAKE_CURRENT_BINARY_DIR}/espeak-ng")

add_library(suara_espeak SHARED espeak_ng_jni.cpp)
target_compile_features(suara_espeak PRIVATE cxx_std_17)
target_include_directories(suara_espeak PRIVATE "${ESPEAK_ROOT}/src/include")
find_library(ANDROID_LOG_LIB log)
target_link_libraries(suara_espeak PRIVATE espeak-ng ${ANDROID_LOG_LIB})

# Build Indonesian voice data with the host compiler. This mirrors the upstream
# Android project's native-data build, but packages only the data folder needed
# by the app at runtime.
set(ESPEAK_HOST_BUILD "${CMAKE_CURRENT_BINARY_DIR}/espeak-host-data-build")
add_custom_target(espeak-data
    COMMAND ${CMAKE_COMMAND} -S "${ESPEAK_ROOT}" -B "${ESPEAK_HOST_BUILD}"
        -DENABLE_TESTS=OFF
        -DUSE_ASYNC=OFF
        -DUSE_MBROLA=OFF
        -DUSE_LIBSONIC=OFF
        -DUSE_SPEECHPLAYER=OFF
        -DCOMPILE_INTONATIONS=ON
    COMMAND ${CMAKE_COMMAND} --build "${ESPEAK_HOST_BUILD}" --target data
    COMMAND ${CMAKE_COMMAND} -E make_directory "${ESPEAK_DATA_OUTPUT}"
    COMMAND ${CMAKE_COMMAND} -E copy_directory
        "${ESPEAK_HOST_BUILD}/espeak-ng-data"
        "${ESPEAK_DATA_OUTPUT}/espeak-ng-data"
    COMMENT "Building offline eSpeak NG voice data"
    VERBATIM
)
add_dependencies(suara_espeak espeak-data)
