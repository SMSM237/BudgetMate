#!/usr/bin/env bash
set -e
cd "$(dirname "$0")/.."
mkdir -p build/logic
java -m jdk.compiler/com.sun.tools.javac.Main -cp build/deps/onnxruntime-1.22.0.jar -encoding UTF-8 -d build/logic app/src/main/java/kr/smsm/budgetmateplus/{Ledger,Billing,CardBudget,Repayments,Installments,LocalAI,CardHint,NoticeParser,E5,Semantic,Search}.java tests/Logic.java tests/RepaymentStress.java tests/BillingStress.java tests/FirstPaymentChecks.java tests/PaydayChecks.java
java -cp build/logic:build/deps/onnxruntime-1.22.0.jar kr.smsm.budgetmateplus.Logic
java -Xmx384m -Duser.timezone=Asia/Seoul -cp build/logic kr.smsm.budgetmateplus.RepaymentStress
java -Xmx384m -Duser.timezone=Asia/Seoul -cp build/logic kr.smsm.budgetmateplus.BillingStress
java -Xmx384m -Duser.timezone=Asia/Seoul -cp build/logic kr.smsm.budgetmateplus.FirstPaymentChecks
java -Xmx384m -Duser.timezone=Asia/Seoul -cp build/logic kr.smsm.budgetmateplus.PaydayChecks
