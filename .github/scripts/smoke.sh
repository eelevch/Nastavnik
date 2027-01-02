#!/usr/bin/env bash
# Дымовые тесты на эмуляторе: запускает androidTest, отслеживает падение раннера и печатает logcat в лог CI.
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

args=("-Pandroid.testInstrumentationRunnerArguments.timeout_msec=180000")
if [[ -n "${SHARD_INDEX:-}" ]]; then
    args+=("-Pandroid.testInstrumentationRunnerArguments.numShards=${SHARD_COUNT:?}"
           "-Pandroid.testInstrumentationRunnerArguments.shardIndex=$SHARD_INDEX")
fi
# Show the running test even if Gradle hangs and Actions terminates the job.
adb logcat -v brief TestRunner:I AndroidRuntime:E '*:S' &
progress=$!

./gradlew --no-daemon :app:connectedSiriusDebugAndroidTest "${args[@]}" &
gradle_pid=$!

# Fail fast if AndroidJUnitRunner crashes on startup instead of hanging until job timeout.
runner_crashed=0
while kill -0 "$gradle_pid" 2>/dev/null; do
    if grep -qE "AndroidJUnitRunner\.onCreate|java\.lang\.NoClassDefFoundError: Failed resolution of: L(androidx/(tracing|test)|kotlin)/" smoke-logcat.txt 2>/dev/null; then
        echo "::error::AndroidJUnitRunner crashed during instrumentation startup — aborting early!"
        runner_crashed=1
        kill "$gradle_pid" 2>/dev/null || true
        sleep 2
        kill -9 "$gradle_pid" 2>/dev/null || true
        break
    fi
    sleep 5
done

wait "$gradle_pid"
code=$?
if [[ "$runner_crashed" -eq 1 ]]; then
    code=1
fi

sleep 2
kill "$progress" "$logpid" 2>/dev/null || true
echo "===== logcat (SmokeTest / System.out / ошибки) ====="
cat smoke-logcat.txt
exit $code
