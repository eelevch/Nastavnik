#!/usr/bin/env bash
# Дымовые тесты на эмуляторе: запускает androidTest и печатает нужную часть logcat в лог CI.
set -u
adb logcat -c || true
# Скриншоты печатаются в журнал — буфер побольше, чтобы ранние тесты не вытеснялись.
adb logcat -G 16M || true
# Системные окна «… isn't responding» на медленном эмуляторе перекрывают экран и ломают тесты.
adb shell settings put global hide_error_dialogs 1 || true
# Журнал пишем в файл по ходу тестов: снимков много, и кольцевой буфер logcat вытеснял ранние.
adb logcat -v brief SmokeTest:I MentorFlowTest:I Nastavnik:I System.out:I TestRunner:I AndroidRuntime:E '*:S' > smoke-logcat.txt &
logpid=$!

export GRADLE_OPTS="-Dorg.gradle.jvmargs=-Xmx2048m"

args=("-Pandroid.testInstrumentationRunnerArguments.timeout_msec=300000")
if [[ -n "${SHARD_INDEX:-}" ]]; then
    args+=("-Pandroid.testInstrumentationRunnerArguments.numShards=${SHARD_COUNT:?}"
           "-Pandroid.testInstrumentationRunnerArguments.shardIndex=$SHARD_INDEX")
fi
# Show the running test even if Gradle hangs and Actions terminates the job.
adb logcat -v brief TestRunner:I AndroidRuntime:E '*:S' &
progress=$!
./gradlew --no-daemon :app:connectedSiriusReleaseAndroidTest "${args[@]}"
code=$?

sleep 2
kill "$progress" "$logpid" 2>/dev/null || true
echo "===== logcat (SmokeTest / System.out / ошибки) ====="
cat smoke-logcat.txt
exit $code
