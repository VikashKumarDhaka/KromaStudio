#!/usr/bin/env bash
# Dedicated GitHub Actions runner only. All adb calls have a hard timeout; an
# unavailable emulator is a real test failure, never an instrumentation pass.
set -Eeuo pipefail

serial=emulator-5554
log=emulator.log

adb_bounded() {
  timeout --kill-after=2s 8s adb -s "$serial" "$@"
}

show_emulator_failure() {
  local status=$?
  if (( status != 0 )); then
    echo "::error::Android emulator did not become ready (exit $status)"
    timeout --kill-after=2s 8s adb devices -l || true
    if [[ -f "$log" ]]; then tail -n 160 "$log"; fi
  fi
}

start_emulator() {
  trap show_emulator_failure EXIT
  : > "$log"
  local emulator="${ANDROID_HOME:?Android SDK not resolved}/emulator/emulator"
  test -x "$emulator"
  test -e /dev/kvm || { echo "KVM unavailable on this runner"; return 1; }
  sudo chmod a+rw /dev/kvm
  "$emulator" -version
  "$emulator" -accel-check
  timeout --kill-after=2s 15s adb start-server
  timeout --kill-after=2s 8s adb devices -l

  # Explicit serial and port, independent of the runner shell's stdin.
  # 'software' selects an available software GPU backend; KVM is still required.
  nohup "$emulator" -avd kroma_api36 -port 5554 -accel on \
    -no-window -no-boot-anim -no-audio -no-snapshot -gpu software \
    -memory 3072 -cores 2 </dev/null > "$log" 2>&1 &
  local emulator_pid=$!
  local deadline=$((SECONDS + 360))
  local state boot
  while (( SECONDS < deadline )); do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then
      echo "Emulator process exited before Android was ready"
      wait "$emulator_pid" || true
      return 1
    fi
    state="$(adb_bounded get-state 2>/dev/null || true)"
    if [[ "$state" == device ]]; then
      boot="$(adb_bounded shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      if [[ "$boot" == 1 ]] && adb_bounded shell pm path android >/dev/null 2>&1; then
        adb_bounded shell wm dismiss-keyguard
        adb_bounded shell settings put global window_animation_scale 0
        adb_bounded shell settings put global transition_animation_scale 0
        adb_bounded shell settings put global animator_duration_scale 0
        if [[ -n "${GITHUB_ENV:-}" ]]; then
          echo "ANDROID_SERIAL=$serial" >> "$GITHUB_ENV"
        fi
        echo "Android boot and package manager verified for $serial"
        trap - EXIT
        return 0
      fi
    fi
    sleep 4
  done
  echo "Android boot deadline exceeded"
  return 1
}

capture_evidence() {
  mkdir -p screenshots
  if [[ -f "$log" ]]; then
    echo "Last emulator output:"
    tail -n 160 "$log"
  fi
  timeout --kill-after=2s 8s adb devices -l > android-device.log 2>&1 || true
  if [[ "$(adb_bounded get-state 2>/dev/null || true)" != device ]]; then
    echo "No online Android emulator; runtime evidence unavailable." | tee -a android-device.log
    return 0
  fi
  timeout --kill-after=3s 25s adb -s "$serial" logcat -d -t 10000 >> android-device.log 2>&1 || true
  for name in review_print_landscape review_home_portrait review_diagnostics_portrait; do
    if ! adb_bounded exec-out run-as com.aistudio.kromastudio.xrkmpz.review cat "cache/$name.png" > "screenshots/$name.png" ||
      [[ ! -s "screenshots/$name.png" ]]; then
      rm -f "screenshots/$name.png"
    fi
  done
}

stop_emulator() {
  adb_bounded emu kill || true
  # GitHub Actions also cleans up child processes when the job exits.
}

case "${1:-}" in
  start) start_emulator ;;
  capture) capture_evidence ;;
  stop) stop_emulator ;;
  *) echo "Usage: $0 start|capture|stop" >&2; exit 2 ;;
esac
