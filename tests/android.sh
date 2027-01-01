#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
: "${ROBO:?Local directory containing Android 17 Robolectric jar and deps/ required}"
# ScreenTest compares the app's local model to the desktop evaluation.
[ -s build/results.tsv ] || ./tests/evaluate.sh
OUT="$PWD/build/robo"
mkdir -p "$OUT"/com/android/tools "$OUT"/pictures
cat > "$OUT/com/android/tools/test_config.properties" <<EOF
android_merged_manifest=$PWD/app/src/main/AndroidManifest.xml
android_merged_resources=$PWD/app/src/main/res
android_merged_assets=$PWD/build/ml/assets
android_resource_apk=${RESOURCE_APK:-$PWD/build/aligned.apk}
android_custom_package=kr.smsm.budgetmateplus
EOF
CP="$OUT:$PWD/build/deps/onnxruntime-1.22.0.jar:$PWD/build/classes:$(printf "%s:" "$ROBO"/deps/*.jar)$ANDROID_JAR"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "$CP" -d "$OUT" $(find app/src/test -name '*.java')
java --add-opens=java.base/java.io=ALL-UNNAMED --add-opens=java.base/java.nio=ALL-UNNAMED -Xmx2200m -Djava.awt.headless=true -Drobolectric.graphicsMode=NATIVE -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO" -Duser.language=ko -Duser.country=KR -Duser.timezone=Asia/Seoul -cp "$CP" org.junit.runner.JUnitCore kr.smsm.budgetmateplus.AppTest kr.smsm.budgetmateplus.ScreenTest kr.smsm.budgetmateplus.CatTest kr.smsm.budgetmateplus.HistoryTest kr.smsm.budgetmateplus.PaymentTest kr.smsm.budgetmateplus.SmsInboxTest kr.smsm.budgetmateplus.ExtrasTest kr.smsm.budgetmateplus.CategoryTest kr.smsm.budgetmateplus.RepaymentTest kr.smsm.budgetmateplus.BillingTest kr.smsm.budgetmateplus.FirstPaymentTest kr.smsm.budgetmateplus.RepaymentDateTest kr.smsm.budgetmateplus.IncomeTest kr.smsm.budgetmateplus.WidgetMotionTest kr.smsm.budgetmateplus.IncreaseTest kr.smsm.budgetmateplus.BackupTest kr.smsm.budgetmateplus.IssuerTest kr.smsm.budgetmateplus.ReviewTest kr.smsm.budgetmateplus.PaydayTest
