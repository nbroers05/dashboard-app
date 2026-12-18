#!/usr/bin/env bash
# Runs Gradle on the PC (GitHub Actions has its own). Usage: bash tools/gradle.sh testDebugUnitTest
cd "$(dirname "$0")/../android" || exit 1
export ANDROID_HOME="${ANDROID_HOME:-$(cygpath -m "$LOCALAPPDATA")/Android/Sdk}"
GRADLE=$(ls -d ~/.gradle/wrapper/dists/gradle-8.11.1-bin/*/gradle-8.11.1/bin/gradle | head -1)
"$GRADLE" --console=plain --build-cache --configuration-cache --parallel "$@"
