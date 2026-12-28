#!/usr/bin/env bash
# Only run in the empty, rooted GitHub Actions emulator. Never target a user's device.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
pkg=com.picalibrary.android
adb root
adb wait-for-device
test "$(adb shell id -u | tr -d '\r')" = 0
adb install "$RUNNER_TEMP/v57.apk"
start_app() {
  adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null
  for _ in {1..15}; do if adb shell pidof "$pkg" >/dev/null; then return 0; fi; sleep 1; done
  return 1
}
start_app
adb shell am force-stop "$pkg"
adb shell dumpsys package "$pkg" > "$RUNNER_TEMP/v57-state"
grep -Eq 'versionCode=57([[:space:]]|$)' "$RUNNER_TEMP/v57-state"
data=/data/user/0/$pkg
prefs="$data/shared_prefs/reader-bookmarks-v1.xml"
# Synthetic data belongs solely to this freshly installed v57 on the throwaway emulator.
adb shell "mkdir -p $data/shared_prefs"
printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes"?><map><string name="recent:qa:synthetic-comic">chapter-7</string></map>' > "$RUNNER_TEMP/test-bookmark.xml"
adb push "$RUNNER_TEMP/test-bookmark.xml" "$prefs"
adb shell "chown \$(stat -c %u:%g $data) $prefs && chmod 600 $prefs && restorecon $prefs"
hash_prefs(){ adb shell "sha256sum $prefs" | tr -d '\r' | cut -d' ' -f1; }
before=$(hash_prefs)
test "$before" = "$(sha256sum "$RUNNER_TEMP/test-bookmark.xml" | cut -d' ' -f1)"
adb shell "mkdir -p $data/files"
printf '%s\n' '{"shelves":[{"id":"qa-shelf","name":"Test","items":[{"comicId":"qa:synthetic-comic","title":"fixture"}]}]}' > "$RUNNER_TEMP/portable-shelves-v1.json"
printf '%s\n' '<?xml version="1.0" encoding="utf-8" standalone="yes"?><map><string name="mode">dark</string></map>' > "$RUNNER_TEMP/appearance-v1.xml"
printf '%s\n' 'offline synthetic data v57' > "$RUNNER_TEMP/offline-sample.bin"
samples="files/portable-shelves-v1.json shared_prefs/appearance-v1.xml files/offline-sample.bin"
for f in $samples; do
  adb push "$RUNNER_TEMP/${f##*/}" "$data/$f"
  adb shell "chown \$(stat -c %u:%g $data) $data/$f && chmod 600 $data/$f && restorecon $data/$f"
done
verify_samples(){
  for f in $samples; do
    test "$(adb shell "sha256sum $data/$f" | tr -d '\r' | cut -d' ' -f1)" = "$(sha256sum "$RUNNER_TEMP/${f##*/}" | cut -d' ' -f1)"
  done
}
verify_samples
adb install -r candidate/Pica-Library-Android-v58.apk
adb shell dumpsys package "$pkg" > "$RUNNER_TEMP/v58-state"
grep -Eq 'versionCode=58([[:space:]]|$)' "$RUNNER_TEMP/v58-state"
for field in firstInstallTime dataDir; do
  first="$(sed -n "s/^[[:space:]]*$field=//p" "$RUNNER_TEMP/v57-state" | head -1)"
  next="$(sed -n "s/^[[:space:]]*$field=//p" "$RUNNER_TEMP/v58-state" | head -1)"
  test -n "$first" && test "$first" = "$next" || exit 1
done
start_app
sleep 2
adb shell pidof "$pkg"
test "$(hash_prefs)" = "$before"
verify_samples
adb shell am force-stop "$pkg"
start_app
sleep 3
adb shell pidof "$pkg"
verify_samples
test "$(hash_prefs)" = "$before"
echo 'SHELF_APPEARANCE_FILE_AND_RESTART=PASS'
echo 'ANDROID_V57_TO_V58_INPLACE_AND_BOOKMARK=PASS'
