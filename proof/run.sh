#!/usr/bin/env bash
set -euo pipefail
V="$1"
RUNS=20
mkdir -p lib out build
central=https://repo1.maven.org/maven2
google=https://dl.google.com/dl/android/maven2
get() { curl -sSfL --retry 3 -o "lib/$(basename "$1")" "$1"; }
get "$central/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/$V/kotlinx-coroutines-core-jvm-$V.jar"
get "$central/org/jetbrains/kotlin/kotlin-stdlib/2.5.0/kotlin-stdlib-2.5.0.jar"
get "$central/org/jetbrains/annotations/23.0.0/annotations-23.0.0.jar"
get "$google/androidx/datastore/datastore-core-jvm/1.3.0/datastore-core-jvm-1.3.0.jar"
get "$google/androidx/annotation/annotation-jvm/1.9.1/annotation-jvm-1.9.1.jar"
curl -sSfL --retry 3 -o kotlinc.zip https://github.com/JetBrains/kotlin/releases/download/v2.5.0/kotlin-compiler-2.5.0.zip
unzip -q kotlinc.zip
CP=$(ls lib/*.jar | tr '\n' ':')
sha256sum lib/*.jar | tee out/jars.sha256
kotlinc/bin/kotlinc -nowarn -cp "$CP" -d build/deadlock.jar proof/MainDeadlock.kt

unexpected=0
table="coroutines $V, DataStore 1.3.0, $RUNS runs per case:"
for spec in main:hang io:ok fixed:ok damaged:ok offmain:hang write:hang write-io:ok; do
  case_name=${spec%:*}
  expected=${spec#*:}
  hang=0; ok=0; other=0
  for n in $(seq 1 $RUNS); do
    log="out/$case_name-$n.log"
    timeout 60 java -cp "build/deadlock.jar:$CP" MainDeadlockKt "$case_name" > "$log" 2>&1 || true
    if grep -q '^RESULT hang' "$log"; then hang=$((hang+1))
    elif grep -q '^RESULT ok' "$log"; then ok=$((ok+1))
    else other=$((other+1))
    fi
  done
  echo "=== $case_name: first run"
  cat "out/$case_name-1.log"
  line="$case_name: hang $hang, ok $ok, other $other (expected $expected)"
  echo "$line"
  table="$table $line;"
  if [ "$expected" = hang ]; then [ "$hang" -eq $RUNS ] || unexpected=1; else [ "$ok" -eq $RUNS ] || unexpected=1; fi
done

echo "$table" | tee out/summary.txt
echo "$table" >> "$GITHUB_STEP_SUMMARY"
echo "::notice title=deadlock $V::$table"
exit $unexpected
