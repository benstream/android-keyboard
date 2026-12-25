# libasr4all.so: FUTO's asr4all speech engine from transcribe.cpp, see README.md.
#
# transcribe.cpp needs a much newer ggml than the one in libjni_latinime.so. Both define the same
# symbols, so this is a separate library that exports nothing except JNI_OnLoad.

set(ASR4ALL_COMMIT 2763a3e277ce18aba356ea6cefd6deb5e2bd0de8)
set(TRANSCRIBE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/transcribe.cpp)

# Drop the keyboard's warning flags, and always optimise because recognition runs in real time
set_directory_properties(PROPERTIES COMPILE_OPTIONS "")
foreach(config DEBUG RELEASE RELWITHDEBINFO MINSIZEREL)
    set(CMAKE_C_FLAGS_${config} "-O3 -DNDEBUG")
    set(CMAKE_CXX_FLAGS_${config} "-O3 -DNDEBUG")
endforeach()

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

# The same ggml options as transcribe.cpp's own CMakeLists.txt. No CPU features are turned on here:
# the code runs on any 64-bit ARM phone, and linear_i8.cpp picks faster kernels at runtime.
set(BUILD_SHARED_LIBS OFF)
set(GGML_NATIVE OFF)
set(GGML_LLAMAFILE ON)
set(GGML_OPENMP OFF)
set(GGML_CCACHE OFF)
set(GGML_ALL_WARNINGS OFF)
set(GGML_BUILD_TESTS OFF)
set(GGML_BUILD_EXAMPLES OFF)
add_subdirectory(${TRANSCRIBE_DIR}/ggml EXCLUDE_FROM_ALL)

file(GLOB TRANSCRIBE_SOURCES CONFIGURE_DEPENDS
        ${TRANSCRIBE_DIR}/src/*.cpp
        ${TRANSCRIBE_DIR}/src/conformer/*.cpp
        ${TRANSCRIBE_DIR}/src/arch/asr4all/*.cpp)

add_library(asr4all_engine STATIC
        asr4all_stream.cpp
        asr4all_registry.cpp
        ${TRANSCRIBE_SOURCES})

target_compile_features(asr4all_engine PUBLIC cxx_std_17)
target_compile_definitions(asr4all_engine PRIVATE
        TRANSCRIBE_BUILD
        TRANSCRIBE_COMMIT="${ASR4ALL_COMMIT}")
target_include_directories(asr4all_engine
        PUBLIC ${CMAKE_CURRENT_SOURCE_DIR} ${TRANSCRIBE_DIR}/include
        PRIVATE ${TRANSCRIBE_DIR}/src)
target_link_libraries(asr4all_engine PRIVATE ggml)

# tests/CMakeLists.txt uses the engine without Android
if(NOT ANDROID)
    return()
endif()

add_library(asr4all SHARED asr4all_jni.cpp)
target_link_libraries(asr4all PRIVATE asr4all_engine log)

set(ASR4ALL_EXPORTS ${CMAKE_CURRENT_SOURCE_DIR}/exports.map)
target_link_options(asr4all PRIVATE
        -Wl,--version-script=${ASR4ALL_EXPORTS}
        -Wl,--gc-sections)
set_target_properties(asr4all PROPERTIES LINK_DEPENDS ${ASR4ALL_EXPORTS})
