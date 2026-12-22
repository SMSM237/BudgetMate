#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Android SDK path is required}"
T="${TOOLS:-$ANDROID_HOME/build-tools/37.0.0}"
J="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-37/android.jar}"
[ -f "$J" ] || J="$ANDROID_HOME/platforms/android-37.0/android.jar"
[ -e "$T/aapt2" ] || T="$ANDROID_HOME/build-tools/android-37.0"
rm -rf build/classes build/gen build/dex build/res.zip build/base.apk build/aligned.apk
mkdir -p build/{classes,gen,dex}
python3 tools/deps.py
./tools/pack.sh
cp -f app/src/main/assets/*.txt build/ml/assets/
"$T/aapt2" compile --dir app/src/main/res -o build/res.zip
"$T/aapt2" link --custom-package kr.smsm.budgetmateplus -I "$J" --manifest app/src/main/AndroidManifest.xml --java build/gen -o build/base.apk build/res.zip
java -m jdk.compiler/com.sun.tools.javac.Main -Xlint:-options -encoding UTF-8 -source 8 -target 8 -cp build/deps/android.jar -bootclasspath "$T/core-lambda-stubs.jar:$J" -d build/classes $(find app/src/main/java build/gen -name '*.java')
java -m jdk.jartool/sun.tools.jar.Main cf build/classes.jar -C build/classes .
"$T/d8" --release --min-api 29 --lib "$J" --output build/dex build/classes.jar build/deps/android.jar
(cd build/ml && zip -q -0 -r ../base.apk assets lib)
(cd build/dex && zip -q -0 ../base.apk classes*.dex)
"$T/zipalign" -P 16 -f 4 build/base.apk build/aligned.apk
if [ "${1:-}" = "--unsigned" ]; then
    # Resource and integration tests do not require release credentials.
    "$T/zipalign" -c -P 16 4 build/aligned.apk
    exit 0
fi
if [ -z "${BM_KEYSTORE:-}" ]; then
    BM_KEYSTORE="$HOME/.android/budgetmateplus-dev.p12"
    mkdir -p "$HOME/.android"
    export BM_PASSWORD=android
    if [ ! -e "$BM_KEYSTORE" ]; then
       keytool -genkeypair -keystore "$BM_KEYSTORE" -alias budgetmate -keyalg RSA -keysize 3072 -validity 10000 -storepass:env BM_PASSWORD -dname 'CN=SMSM, O=SMSM, C=KR'
    fi
fi
"$T/apksigner" sign --ks "$BM_KEYSTORE" --ks-pass env:BM_PASSWORD --out build/BudgetMate-0.7.1-dev.apk build/aligned.apk
"$T/apksigner" verify --verbose build/BudgetMate-0.7.1-dev.apk
"$T/zipalign" -c -P 16 4 build/BudgetMate-0.7.1-dev.apk
