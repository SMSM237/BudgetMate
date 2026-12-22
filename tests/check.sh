#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cp=build/logic:build/deps/onnxruntime-1.22.0.jar
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$cp" -d build/logic tests/Check.java
java -cp "$cp" kr.smsm.budgetmateplus.Check > build/check.tsv
awk -F'\t' '{n[$1]++;r[$1]+=($3==$4);m[$1]+=($3==$5);if($3!=$5)print $0} END{for(i in n)print i,"N",n[i],"rules",r[i],"hybrid",m[i]}' build/check.tsv
