#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
javac -d "$D" app/src/main/java/com/recoverit/app/RecoveryRules.java tests/RecoveryRulesTest.java app/src/main/java/com/recoverit/app/Carver.java tests/CarverTest.java
java -cp "$D" com.recoverit.app.RecoveryRulesTest

java -cp "$D" com.recoverit.app.CarverTest
