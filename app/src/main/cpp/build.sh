#!/bin/sh
set -eu
here=$(cd "$(dirname "$0")" && pwd)
source=$(cd "${1:?pass the path to tensorflow 2.19.0}" && pwd)
test "$(git -C "$source" rev-parse HEAD)" = e36baa302922ea3c7131b302c2996bd2051ee5c4
git -C "$source" diff --quiet HEAD --
flat=$(dirname "$(command -v flatc)")
flatc --version | grep -q '24.3.25'
mkdir -p "$here/../../../build/photo"
cd "$here/../../../build/photo"
out="$here/../jniLibs"
stage=$(mktemp -d "$here/../../../build/photo/stage.XXXXXXXX")
trap 'if [ -d "$stage/previous" ] && [ ! -e "$out" ]; then mv "$stage/previous" "$out"; fi; rm -rf "$stage"' EXIT
cp -R "$out" "$stage/libs"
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
  test -s "$abi/libphoto.so"
  mkdir -p "$stage/libs/$abi"
  cp "$abi/libphoto.so" "$stage/libs/$abi/"
done
(cd "$stage/libs" && sha256sum */libphoto.so) > SHA256SUMS
mv "$out" "$stage/previous"
mv "$stage/libs" "$out"
