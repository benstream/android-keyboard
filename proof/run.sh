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
CORE="lib/kotlinx-coroutines-core-jvm-$V.jar"
sha256sum lib/*.jar | tee out/jars.sha256
kotlinc/bin/kotlinc -nowarn -Xfriend-paths="$CORE" -cp "$CP" -d build/permit.jar proof/LostPermit.kt
kotlinc/bin/kotlinc -nowarn -cp "$CP" -d build/deadlock.jar proof/MainDeadlock.kt

hangs=0
for n in $(seq 1 $RUNS); do
  timeout 180 java -cp "build/permit.jar:$CP" LostPermitKt 1000000 60 > "out/permit-$n.log" 2>&1
  r=$(grep '^RESULT' "out/permit-$n.log")
  echo "library test run $n: $r"
  case "$r" in "RESULT hang"*) hangs=$((hangs+1)); [ "$hangs" -le 2 ] && cat "out/permit-$n.log" ;; esac
done

main_hangs=0
io_hangs=0
for n in $(seq 1 $RUNS); do
  for where in main io; do
    timeout 120 java -cp "build/deadlock.jar:$CP" MainDeadlockKt "$where" > "out/deadlock-$where-$n.log" 2>&1
    r=$(grep '^RESULT' "out/deadlock-$where-$n.log")
    case "$r" in
      "RESULT hang"*) if [ "$where" = main ]; then main_hangs=$((main_hangs+1)); else io_hangs=$((io_hangs+1)); fi ;;
    esac
  done
done
cat out/deadlock-main-1.log

summary="coroutines $V: library test hung in $hangs of $RUNS runs; datastore deadlock with main-thread collector $main_hangs of $RUNS, with IO collector $io_hangs of $RUNS"
echo "$summary" | tee out/summary.txt
echo "$summary" >> "$GITHUB_STEP_SUMMARY"
echo "::notice title=proof $V::$summary"

case "$V" in
  1.12.0-rc01) [ "$hangs" -eq 0 ] ;;
  *) [ "$hangs" -gt 0 ] ;;
esac
[ "$io_hangs" -eq 0 ]
