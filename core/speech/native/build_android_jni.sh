#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
CRATE_DIR="$SCRIPT_DIR/tinyasr_static"
JNI_SRC="$SCRIPT_DIR/jni/tinyasr_jni.c"
VERSION_SCRIPT="$SCRIPT_DIR/jni/tinyasr_jni.map"

CARGO_BIN="${CARGO_BIN:-}"
if [[ -z "$CARGO_BIN" ]]; then
    if command -v cargo >/dev/null 2>&1; then
        CARGO_BIN="$(command -v cargo)"
    elif [[ -x "$HOME/.cargo/bin/cargo" ]]; then
        CARGO_BIN="$HOME/.cargo/bin/cargo"
    else
        echo "cargo not found on PATH or in \$HOME/.cargo/bin" >&2
        exit 1
    fi
fi

TARGET_DIR="${CARGO_TARGET_DIR:-$REPO_ROOT/core/speech/build/tinyasr-cargo-target}"
export CARGO_TARGET_DIR="$TARGET_DIR"

if [[ "${1:-}" == "--host" ]]; then
    OUT_DIR="${2:?Usage: $0 --host <out_dir>}"
    mkdir -p "$OUT_DIR"
    JAVA_INC_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
    if [[ ! -f "$JAVA_INC_HOME/include/jni.h" ]]; then
        echo "jni.h not found under JAVA_HOME=$JAVA_INC_HOME" >&2
        exit 1
    fi
    "$CARGO_BIN" build --manifest-path "$CRATE_DIR/Cargo.toml" --release --locked
    STATIC_LIB="$TARGET_DIR/release/libtinyasr_static.a"
    HOST_CC="${CC:-cc}"
    "$HOST_CC" \
        -shared -fPIC -O2 \
        -I"$JAVA_INC_HOME/include" \
        -I"$JAVA_INC_HOME/include/linux" \
        "$JNI_SRC" \
        "$STATIC_LIB" \
        -Wl,--gc-sections \
        -Wl,--version-script="$VERSION_SCRIPT" \
        -lm -ldl -lpthread \
        -o "$OUT_DIR/libtinyasr_jni.so"
    exit 0
fi

OUT_DIR="${1:?Usage: $0 <out_dir> [abis]}"
ABIS_RAW="${2:-${TINYASR_ABIS:-arm64-v8a,armeabi-v7a,x86_64,x86}}"
IFS=',' read -r -a ABIS <<< "$ABIS_RAW"

is_valid_ndk_r27_plus() {
    local candidate="$1"
    [[ -n "$candidate" && -d "$candidate/toolchains/llvm/prebuilt/linux-x86_64/bin" ]] || return 1
    local rev=""
    if [[ -f "$candidate/source.properties" ]]; then
        rev="$(sed -n 's/^Pkg\.Revision[[:space:]]*=[[:space:]]*//p' "$candidate/source.properties" | head -n 1 | tr -d '[:space:]')"
    fi
    if [[ -z "$rev" ]]; then
        rev="$(basename "$candidate")"
    fi
    local major="${rev%%.*}"
    [[ "$major" =~ ^[0-9]+$ && "$major" -ge 27 ]]
}

resolve_ndk_dir() {
    for candidate in "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}"; do
        if is_valid_ndk_r27_plus "$candidate"; then
            echo "$candidate"
            return 0
        fi
    done
    local sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [[ -z "$sdk_root" && -f "$REPO_ROOT/local.properties" ]]; then
        sdk_root="$(grep -E '^sdk\.dir=' "$REPO_ROOT/local.properties" | head -n 1 | cut -d'=' -f2- | sed 's/\\:/:/g; s/\\\\/\\/g' || true)"
    fi
    if [[ -n "$sdk_root" && -d "$sdk_root/ndk" ]]; then
        local best=""
        local entry
        while IFS= read -r entry; do
            if is_valid_ndk_r27_plus "$entry"; then
                best="$entry"
            fi
        done < <(find "$sdk_root/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V)
        if [[ -n "$best" ]]; then
            echo "$best"
            return 0
        fi
    fi
    return 1
}

NDK_DIR="$(resolve_ndk_dir)" || {
    echo "Android NDK r27+ not found. Set ANDROID_NDK_HOME or install ndk;27.1.12297006 under ANDROID_HOME." >&2
    exit 1
}
NDK_BIN="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin"
LLVM_AR="$NDK_BIN/llvm-ar"
LLVM_STRIP="$NDK_BIN/llvm-strip"

for abi in "${ABIS[@]}"; do
    abi="${abi// /}"
    [[ -z "$abi" ]] && continue
    extra_env=()
    case "$abi" in
        arm64-v8a)
            rust_triple="aarch64-linux-android"
            clang_bin="$NDK_BIN/aarch64-linux-android26-clang"
            env_suffix="aarch64_linux_android"
            linker_env="CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
            ;;
        armeabi-v7a)
            rust_triple="armv7-linux-androideabi"
            clang_bin="$NDK_BIN/armv7a-linux-androideabi26-clang"
            env_suffix="armv7_linux_androideabi"
            linker_env="CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER"
            extra_env=("CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS=-C target-feature=+neon")
            ;;
        x86_64)
            rust_triple="x86_64-linux-android"
            clang_bin="$NDK_BIN/x86_64-linux-android26-clang"
            env_suffix="x86_64_linux_android"
            linker_env="CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER"
            ;;
        x86)
            rust_triple="i686-linux-android"
            clang_bin="$NDK_BIN/i686-linux-android26-clang"
            env_suffix="i686_linux_android"
            linker_env="CARGO_TARGET_I686_LINUX_ANDROID_LINKER"
            ;;
        *)
            echo "Unsupported ABI: $abi" >&2
            exit 1
            ;;
    esac

    env \
        "CC_${env_suffix}=$clang_bin" \
        "AR_${env_suffix}=$LLVM_AR" \
        "${linker_env}=$clang_bin" \
        ${extra_env[@]+"${extra_env[@]}"} \
        "$CARGO_BIN" build --manifest-path "$CRATE_DIR/Cargo.toml" --release --locked --target "$rust_triple"

    static_lib="$TARGET_DIR/$rust_triple/release/libtinyasr_static.a"
    abi_out="$OUT_DIR/$abi"
    mkdir -p "$abi_out"
    so_out="$abi_out/libtinyasr_jni.so"
    "$clang_bin" \
        -shared -fPIC -O2 \
        "$JNI_SRC" \
        "$static_lib" \
        -Wl,-z,max-page-size=16384 \
        -Wl,-z,common-page-size=16384 \
        -Wl,--gc-sections \
        -Wl,--version-script="$VERSION_SCRIPT" \
        -llog -lm \
        -o "$so_out"
    "$LLVM_STRIP" --strip-unneeded "$so_out"
done
