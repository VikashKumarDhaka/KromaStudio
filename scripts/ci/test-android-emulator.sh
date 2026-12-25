#!/usr/bin/env bash
# Test only the runner helper using an isolated fake adb. These are not Android
# instrumentation results; the separate connected test step remains mandatory.
set -Eeuo pipefail
script="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/android-emulator.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/bin" "$tmp/offline" "$tmp/online" "$tmp/hung" "$tmp/missing"
cat > "$tmp/bin/adb" <<'MOCK'
#!/usr/bin/env bash
case "$*" in
  "devices -l") printf 'List of devices attached\n' ;;
  *"get-state")
    if [[ "${MOCK_STATE:-offline}" == hang ]]; then sleep 60; fi
    printf '%s\n' "${MOCK_STATE:-offline}" ;;
  *"logcat"*) printf 'fixture log\n' ;;
  *"exec-out"*)
    if [[ "$*" == *"review_home_portrait"* ]]; then printf 'shell screenshot fixture'; else exit 1; fi ;;
  *) exit 0 ;;
esac
MOCK
chmod +x "$tmp/bin/adb"
export PATH="$tmp/bin:$PATH"
bash -n "$script"
(
  cd "$tmp/offline"
  MOCK_STATE=offline bash "$script" capture
  grep -q 'runtime evidence unavailable' android-device.log
  test -z "$(ls -A screenshots)"
)
(
  cd "$tmp/online"
  MOCK_STATE=device bash "$script" capture
  grep -q 'fixture log' android-device.log
  test -s screenshots/review_home_portrait.png
  test ! -e screenshots/review_print_landscape.png
  test ! -e screenshots/review_diagnostics_portrait.png
)
(
  cd "$tmp/hung"
  MOCK_STATE=hang timeout --kill-after=2s 15s bash "$script" capture
  grep -q 'runtime evidence unavailable' android-device.log
)
(
  cd "$tmp/missing"
  if ANDROID_HOME="$tmp/missing-sdk" bash "$script" start; then
    echo "A missing emulator must not report readiness" >&2
    exit 1
  fi
)
if bash "$script" invalid; then exit 1; else test "$?" -eq 2; fi
echo "CI emulator helper checks passed"
