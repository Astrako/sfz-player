cmake_minimum_required(VERSION 3.22.1)
project(sfzplayer LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

add_library(sfzplayer SHARED
    jni_bridge.cpp
    engine.cpp
    sfz.cpp
    sf2.cpp
    sample.cpp
    path_utils.cpp
    effects.cpp
    metronome.cpp
    recorder.cpp
    voice.cpp
    third_party/stb_vorbis.c
)

set_source_files_properties(third_party/stb_vorbis.c PROPERTIES LANGUAGE C)

target_compile_options(sfzplayer PRIVATE
    -O3
    -flto
    -ffast-math
    -fno-exceptions
    -fno-rtti
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_options(sfzplayer PRIVATE -flto)

find_package(oboe REQUIRED CONFIG)

target_link_libraries(sfzplayer PRIVATE
    oboe::oboe
    android
    log
    m
)
