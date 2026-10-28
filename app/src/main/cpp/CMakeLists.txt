cmake_minimum_required(VERSION 3.22.1)
project(sfzplayer LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_STANDARD 11)

# Audio codecs for FLAC and OGG Vorbis recording. They are built statically and
# hidden inside libsfzplayer; the recorder feeds them from its writer thread.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_CXXLIBS OFF CACHE BOOL "" FORCE)
set(BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(BUILD_UTILS OFF CACHE BOOL "" FORCE)
set(WITH_OGG OFF CACHE BOOL "" FORCE)
set(INSTALL_MANPAGES OFF CACHE BOOL "" FORCE)
set(INSTALL_PKGCONFIG_MODULES OFF CACHE BOOL "" FORCE)
set(INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(WITH_ASM OFF CACHE BOOL "" FORCE)

add_subdirectory(third_party/ogg EXCLUDE_FROM_ALL)
add_subdirectory(third_party/vorbis EXCLUDE_FROM_ALL)
add_subdirectory(third_party/flac EXCLUDE_FROM_ALL)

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

target_include_directories(sfzplayer PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/flac/include
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/ogg/include
    ${CMAKE_CURRENT_BINARY_DIR}/third_party/ogg/include
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/vorbis/include
)

target_link_libraries(sfzplayer PRIVATE
    oboe::oboe
    FLAC
    vorbis
    vorbisenc
    Ogg::ogg
    android
    log
    m
)
