#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./tests/logic.sh
cp=build/logic:build/deps/onnxruntime-1.22.0.jar
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$cp" -encoding UTF-8 -d build/logic tools/Pack.java tests/Evaluation.java
java -cp "$cp" kr.smsm.budgetmateplus.Evaluation "$@" > build/results.tsv
awk -F'\t' '$9=="false" {print} {n[$2]++;if($9=="true")p[$2]++} END {for(k in n)if(k!="12")print k,p[k]+0"/"n[k]}' build/results.tsv
