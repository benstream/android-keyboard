# Builds the engine for a computer, see run.sh
cmake_minimum_required(VERSION 3.22)
project(asr4all_host C CXX)

add_subdirectory(.. asr4all)
add_executable(asr4all_host asr4all_host.cpp)
target_link_libraries(asr4all_host PRIVATE asr4all_engine)
