#!/usr/bin/env bash
set -euo pipefail

# -----------------------------------------------------------------------------
# AntiGem APK Build & Output Packager
# Builds the app (ai.antigem). --x86_64 builds the x86_64 APK instead of the arm64 one (gradle -Pabi=x86_64);
# --chroot builds the arm64 APK with the Ubuntu chroot's Linux bridge (gradle -Pchroot=true). The normal arm64 release
# leaves that bridge out; the x86_64 APK always has it. Debug builds have it unless gradle -Pchroot=false.
# -----------------------------------------------------------------------------

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
OUTPUT_DIR="${ROOT_DIR}/output"

# Binaries are stored in the repo as .b64 text (connector push limit). CI decodes
# them but leaves the .b64 files behind, and Android's resource merger rejects
# e.g. res/mipmap-*/ic_launcher.png.b64 ("file name must end with .xml or .png").
# Decode anything not yet decoded, then delete every .b64 so only real binaries
# (res pngs, assets tar.xz, gradle-wrapper.jar, docs images) remain.
while IFS= read -r -d '' f; do
    if [[ ! -f "${f%.b64}" ]]; then
        base64 -d "$f" > "${f%.b64}"
    fi
    rm -f "$f"
done < <(find "${ROOT_DIR}" -name '*.b64' -print0)

MODE="debug"
ABI="arm64"
CHROOT=""
for arg in "$@"; do
    case "$arg" in
        --release|-r) MODE="release" ;;
        --x86_64) ABI="x86_64" ;;
        --chroot) CHROOT="true" ;;
    esac
done
# file names: the arm64 build has none of these suffixes (the in-app updater asks for the name of its own build)
SUFFIX=""
ARCHIVE="fastAi"
BRIDGE_ARCH="arm64"
GRADLE_ARGS=(-Pabi="${ABI}")
if [[ "${ABI}" == "x86_64" ]]; then
    SUFFIX="-x86_64"
    ARCHIVE="fastAi-x86_64"
    BRIDGE_ARCH="amd64"
elif [[ "${CHROOT}" == "true" ]]; then
    SUFFIX="-chroot"
    ARCHIVE="fastAi-chroot"
    GRADLE_ARGS+=(-Pchroot=true)
fi

echo "================================================================="
echo "🚀 Building Fast AI Packages in [${MODE^^}] mode for ${ABI}${SUFFIX:+ (${SUFFIX#-})}"
echo "================================================================="

# The version from version.json: the newer of its stable release and its beta, like the Gradle build. A missing or
# broken file stops here (Gradle says what is wrong with it).
VERSION_NAME=$(python3 "${SCRIPT_DIR}/release_version.py" name "${ROOT_DIR}/version.json")
VERSION_CODE=$(python3 "${SCRIPT_DIR}/release_version.py" code "${ROOT_DIR}/version.json")
CHANNEL=$(python3 "${SCRIPT_DIR}/release_version.py" channel "${ROOT_DIR}/version.json")

echo "📦 Version Name: v${VERSION_NAME} (Code: ${VERSION_CODE}, ${CHANNEL})"
mkdir -p "${OUTPUT_DIR}"

# The Termux sources must be the exact pinned commits this app was written against
# (termux-app v0.118.1, see termux-terminal-emulator-build/README.md). CI clones the
# upstream HEAD, whose terminal API has moved on (androidx.annotation, new interface
# methods) and breaks compilation, so pin both checkouts here before Gradle runs.
pin_submodule() {
    local dir="$1" url="$2" sha="$3"
    if [[ -d "${ROOT_DIR}/${dir}/.git" ]]; then
        if git -C "${ROOT_DIR}/${dir}" fetch --depth 1 origin "${sha}" 2>/dev/null; then
            git -C "${ROOT_DIR}/${dir}" checkout -q FETCH_HEAD
            echo "📌 ${dir} pinned to ${sha}"
            return 0
        fi
    fi
    rm -rf "${ROOT_DIR:?}/${dir}"
    git clone -q "${url}" "${ROOT_DIR}/${dir}"
    git -C "${ROOT_DIR}/${dir}" checkout -q "${sha}"
    echo "📌 ${dir} cloned and pinned to ${sha}"
}
pin_submodule "termux-terminal-emulator" "https://github.com/termux/termux-app.git" "43317b78c920a48254f8846f5e14b5f873faa271"
pin_submodule "termux-am" "https://github.com/termux/TermuxAm.git" "fdc83ef1f3c70b04a19c04e5acd159609a7e5a1d"

# Make sure the exact SDK platform / NDK the build asks for are installed (CI runners
# ship a different default set; AGP's own auto-download needs accepted licences).
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -n "${SDK_ROOT}" && -x "${SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager" ]]; then
    yes | "${SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null 2>&1 || true
    # API 37 platforms carry a minor version: there is no "platforms;android-37" package.
    # app uses compileSdk 37 + compileSdkMinor 1 (android-37.1), the terminal module
    # compileSdk 37 with no minor (android-37.0), termux-am compileSdk 36.
    # Not silenced: if a package name is wrong, fail here with sdkmanager's own message
    # instead of an obscure Gradle SDK error minutes later.
    "${SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager" \
        "platforms;android-37.1" "platforms;android-37.0" "platforms;android-36" \
        "build-tools;37.0.0" "ndk;27.1.12297006"
fi

APKS_SRC="${ROOT_DIR}/app/build/outputs/apk"
if [[ "${MODE}" == "release" ]]; then
    echo "🔨 Compiling Release (:app:assembleRelease)..."
    "${ROOT_DIR}/gradlew" -p "${ROOT_DIR}" :app:assembleRelease --stacktrace "${GRADLE_ARGS[@]}"
    # the release asset; the in-app updater downloads releases/download/v<version>/FastAI-v<version><suffix>.apk
    cp "${APKS_SRC}/release/${ARCHIVE}-release.apk" "${OUTPUT_DIR}/FastAI-v${VERSION_NAME}${SUFFIX}.apk"
else
    echo "🔨 Compiling Debug (:app:assembleDebug)..."
    "${ROOT_DIR}/gradlew" -p "${ROOT_DIR}" :app:assembleDebug --stacktrace "${GRADLE_ARGS[@]}"
    cp "${APKS_SRC}/debug/${ARCHIVE}-debug.apk" "${OUTPUT_DIR}/FastAI-v${VERSION_NAME}${SUFFIX}-debug.apk"

    # the APK ships the bridge xz-compressed; the uncompressed build is kept under app/build
    if [[ -f "${ROOT_DIR}/app/build/intermediates/agyIdeBridge/agy_ide_bridge" ]]; then
        cp "${ROOT_DIR}/app/build/intermediates/agyIdeBridge/agy_ide_bridge" "${OUTPUT_DIR}/agy_ide_bridge-v${VERSION_NAME}-android-${BRIDGE_ARCH}"
    fi
fi

echo ""
echo "================================================================="
echo "✅ Build Complete! Generated Artifacts in: ${OUTPUT_DIR}"
echo "================================================================="
ls -lh "${OUTPUT_DIR}"/* 2>/dev/null || true
echo "================================================================="
