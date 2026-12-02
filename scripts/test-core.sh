#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
compiler="${JAVAC:-javac}"
runtime="${JAVA:-java}"
mkdir -p build/core-tests
"$compiler" --release 21 -encoding UTF-8 -d build/core-tests src/main/java/dev/dieofdeath/core/*.java src/test/java/dev/dieofdeath/core/CoreTest.java
"$runtime" -cp build/core-tests dev.dieofdeath.core.CoreTest
