#!/usr/bin/env bash
# Runs the tests on the PC and shows only what matters. Usage: bash tools/test.sh ['*PayTest' ...]
cd "$(dirname "$0")/.." || exit 1
rm -rf android/app/build/test-results/testDebugUnitTest
args=(); for t in "$@"; do args+=(--tests "$t"); done
bash tools/gradle.sh testDebugUnitTest -Pforks="${FORKS:-5}" -Proborazzi.test.record=true "${args[@]}" > android/app/build/test.log 2>&1; code=$?
grep -E "^e: |^BUILD|went wrong" -A1 android/app/build/test.log | grep -v "^--\|^$\|^\* Try" | sed 's#file://.*/nl/nbroers/reageren/##' | cut -c1-260 | head -${LINES_MAX:-30}
python tools/results.py; exit $code
