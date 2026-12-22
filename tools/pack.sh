#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
HOST=build/deps/onnxruntime-1.22.0.jar
mkdir -p build/prep
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$HOST" -d build/prep app/src/main/java/kr/smsm/budgetmateplus/E5.java tools/Pack.java
java -cp "build/prep:$HOST" kr.smsm.budgetmateplus.Pack "$@"
