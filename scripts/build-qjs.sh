#!/usr/bin/env bash
# Baut QuickJS (qjs) für Android und legt es als libqjs.so in app/src/main/jniLibs/<abi>/ ab.
#
# Warum? YouTube verlangt von yt-dlp inzwischen eine JavaScript-Laufzeit. Auf Android gibt es
# kein Node/Deno, deshalb wird das kleine QuickJS mit in die App gepackt. Android erlaubt nur
# Dateien aus dem App-Installationsordner auszuführen -> Dateiname "lib*.so".
#
# Läuft auf GitHub Actions (dort ist das Android-NDK vorinstalliert) oder lokal unter Linux/macOS
# mit gesetztem ANDROID_NDK_LATEST_HOME bzw. ANDROID_HOME.
set -euo pipefail

QJS_TAG="${QJS_TAG:-v0.17.0}"
ABIS="${ABIS:-arm64-v8a}"      # muss zu abiFilters in app/build.gradle.kts passen
API_LEVEL=24

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_ROOT:-${ANDROID_NDK_HOME:-}}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
  NDK="$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -n1 || true)"
fi
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  echo "Kein Android-NDK gefunden. Setze ANDROID_NDK_LATEST_HOME." >&2
  exit 1
fi
echo "NDK:      $NDK"
echo "QuickJS:  $QJS_TAG"
echo "ABIs:     $ABIS"

git clone --depth 1 --branch "$QJS_TAG" https://github.com/quickjs-ng/quickjs "$WORK/quickjs"

HOST_TAG="linux-x86_64"
[ "$(uname -s)" = "Darwin" ] && HOST_TAG="darwin-x86_64"
STRIP="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin/llvm-strip"

for ABI in $ABIS; do
  echo "=== Baue qjs für $ABI ==="
  B="$WORK/build-$ABI"
  cmake -S "$WORK/quickjs" -B "$B" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM="android-$API_LEVEL" \
    -DCMAKE_BUILD_TYPE=Release \
    -DQJS_BUILD_EXAMPLES=OFF \
    -DCMAKE_EXE_LINKER_FLAGS="-Wl,-z,max-page-size=16384"

  cmake --build "$B" --target qjs_exe -j"$(nproc 2>/dev/null || echo 2)" \
    || cmake --build "$B" -j"$(nproc 2>/dev/null || echo 2)"

  BIN="$(find "$B" -maxdepth 2 -type f -name qjs | head -n1)"
  if [ -z "$BIN" ]; then
    echo "qjs-Binary für $ABI nicht gefunden." >&2
    exit 1
  fi

  DEST="$ROOT/app/src/main/jniLibs/$ABI"
  mkdir -p "$DEST"
  cp "$BIN" "$DEST/libqjs.so"
  [ -x "$STRIP" ] && "$STRIP" "$DEST/libqjs.so" || true
  chmod 755 "$DEST/libqjs.so"
  file "$DEST/libqjs.so" 2>/dev/null || true
  ls -la "$DEST/libqjs.so"
done

echo "Fertig."
