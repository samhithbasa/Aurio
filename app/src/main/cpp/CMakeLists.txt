cmake_minimum_required(VERSION 3.22.1)
project("voice_canceller")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(voice_canceller SHARED
    echo_canceller.cpp
    spatial_engine.cpp
    voice_canceller_jni.cpp
)

target_compile_options(voice_canceller PRIVATE -O3 -ffast-math)

target_include_directories(voice_canceller PRIVATE .)

find_library(log-lib log)
target_link_libraries(voice_canceller ${log-lib})
