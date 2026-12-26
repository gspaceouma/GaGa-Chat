#!/usr/bin/env bash
# Continue independent modules after a failure and collect screenshots before
# emulator shutdown. Preserve Gradle's exit code so failed tests stay failed.
set -uo pipefail

# ---------------------------------------------------------------------------
# Raise the emulator's per-process heap ceiling before any test runs.
#
# Run 47335989288 failed three Compose UI suites with:
#   java.lang.OutOfMemoryError: Failed to allocate a 2408 byte allocation
#   with 1392 free bytes ... target footprint 16777216, growth limit 16777216
#
# 16777216 bytes is 16 MiB: the AVD booted with a tiny `dalvik.vm.heapgrowthlimit`
# because the emulator was started without an explicit RAM size. That is a device
# property, not an application bug, so the fix belongs here rather than in the
# tests. `adb root` works on the `default` (AOSP) system image the workflow uses;
# on an image that refuses root the setprop calls are simply skipped and the
# emulator keeps its stock limits.
# ---------------------------------------------------------------------------
heap_growth="${GAGA_EMULATOR_HEAP_GROWTH_LIMIT:-256m}"
heap_max="${GAGA_EMULATOR_HEAP_SIZE:-512m}"

if adb root >/dev/null 2>&1; then
  sleep 2
  adb wait-for-device >/dev/null 2>&1 || true
  adb shell setprop dalvik.vm.heapgrowthlimit "$heap_growth" >/dev/null 2>&1 || true
  adb shell setprop dalvik.vm.heapsize "$heap_max" >/dev/null 2>&1 || true
  # dalvik.vm.* is read when the runtime starts, so bounce the framework once.
  adb shell stop >/dev/null 2>&1 || true
  sleep 1
  adb shell start >/dev/null 2>&1 || true
  adb wait-for-device >/dev/null 2>&1 || true
  for _ in $(seq 1 90); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 2
  done
  adb shell wm size 360x800 >/dev/null 2>&1 || true
  adb shell wm density 160 >/dev/null 2>&1 || true
  echo "Emulator heap limits: growth=${heap_growth} max=${heap_max}"
else
  echo "adb root unavailable; keeping the emulator's default heap limits"
fi

# ---------------------------------------------------------------------------
# Keep host memory for the emulator. The previous invocation asked Gradle for a
# 3 GiB heap and left the Kotlin daemon uncapped on the same runner that also
# hosts the AVD; trimming both leaves headroom for the guest.
# ---------------------------------------------------------------------------
# Maven Central and Google Maven can briefly rate-limit CI runners. Retry the
# complete connected-test invocation only when Gradle reports an HTTP 429/5xx
# dependency fetch failure. Genuine compilation, assertion, and device-test
# failures are returned immediately and are never hidden by retries.
run_visual_gradle() {
  local attempt=1
  local max_attempts=3
  local log_file
  local gradle_status

  while [ "$attempt" -le "$max_attempts" ]; do
    log_file="$(mktemp)"
    echo "Visual test attempt ${attempt}/${max_attempts}"
    gradle -p android-native --no-daemon --max-workers=1 --continue \
      '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8' \
      '-Dkotlin.daemon.jvm.options=-Xmx1024m' \
      -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
      :core:ui:connectedDebugAndroidTest \
      :feature:chat:connectedDebugAndroidTest \
      :feature:contacts:connectedDebugAndroidTest \
      :feature:profile:connectedDebugAndroidTest \
      :feature:calls:connectedDebugAndroidTest \
      :feature:wallet:connectedDebugAndroidTest \
      :feature:qr:connectedDebugAndroidTest 2>&1 | tee "$log_file"
    gradle_status=${PIPESTATUS[0]}

    if [ "$gradle_status" -eq 0 ]; then
      rm -f "$log_file"
      return 0
    fi

    if [ "$attempt" -lt "$max_attempts" ] &&
      grep -Eiq 'Received status code (429|5[0-9][0-9])|HTTP (429|5[0-9][0-9])' "$log_file"; then
      echo "Transient Maven/Google repository rate limit detected; retrying after backoff."
      rm -f "$log_file"
      sleep $((attempt * 30))
      attempt=$((attempt + 1))
      continue
    fi

    rm -f "$log_file"
    return "$gradle_status"
  done

  return 1
}

result=0
run_visual_gradle || result=$?

mkdir -p visual-checks
for package in app.gagachat.core.ui app.gagachat.core.ui.test app.gagachat.feature.chat.test app.gagachat.feature.profile.test app.gagachat.feature.wallet.test; do
  adb pull "/sdcard/Android/data/$package/files/screenshots" "visual-checks/$package" || true
done
exit "$result"
