#!/bin/sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
source=$(cd "${1:?pass the path to tensorflow 2.19.0}" && pwd)
flat=$(dirname "$(command -v flatc)")
flatc --version | grep -q '24.3.25'
mkdir -p "$here/../../../build/photo"
cd "$here/../../../build/photo"
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
  cmake -G Ninja -B "$abi" -S "$here" \
    -DTENSORFLOW="$source" \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_HOME/ndk/28.2.13676358/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$abi" \
    -DANDROID_PLATFORM=android-24 \
    -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=MinSizeRel \
    -DBUILD_SHARED_LIBS=OFF \
    -DTFLITE_ENABLE_NNAPI=OFF \
    -DTFLITE_ENABLE_XNNPACK=ON \
    -DXNNPACK_ENABLE_KLEIDIAI=OFF \
    -DXNNPACK_ENABLE_ARM_BF16=OFF \
    -DXNNPACK_ENABLE_AVXVNNI=OFF \
    -DXNNPACK_ENABLE_AVX512F=OFF \
    -DXNNPACK_ENABLE_AVX512SKX=OFF \
    -DXNNPACK_ENABLE_AVX512VBMI=OFF \
    -DXNNPACK_ENABLE_AVX512VNNI=OFF \
    -DXNNPACK_ENABLE_AVX512VNNIGFNI=OFF \
    -DXNNPACK_ENABLE_AVX512AMX=OFF \
    -DXNNPACK_ENABLE_AVX512FP16=OFF \
    -DXNNPACK_ENABLE_AVX512BF16=OFF \
    -DTFLITE_ENABLE_RESOURCE=OFF \
    -DTFLITE_ENABLE_EXTERNAL_DELEGATE=OFF \
    -DTFLITE_ENABLE_RUY=ON \
    -DFETCHCONTENT_BASE_DIR="$PWD/$abi/deps" \
    -DCMAKE_POLICY_VERSION_MINIMUM=3.10 \
    -DTFLITE_HOST_TOOLS_DIR="$flat"
  cmake --build "$abi" --target photo --parallel "${JOBS:-2}"
  mkdir -p "$here/../jniLibs/$abi"
  cp "$abi/libphoto.so" "$here/../jniLibs/$abi/"
done
