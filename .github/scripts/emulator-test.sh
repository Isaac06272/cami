#!/bin/bash
# Drives Mimi Cam on an emulator with a virtual camera: one photo per filter,
# each frame, the front camera and the gallery. Fails on a crash or a missing photo.
set -u
PKG=com.isaac.mimicam
OUT=shots
mkdir -p "$OUT"
FAIL=0

tap_desc() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys
xml = open("ui.xml", encoding="utf-8").read()
m = re.search(r'content-desc="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(sys.argv[1]), xml)
if m:
    a, b, c, d = map(int, m.groups())
    print((a + c) // 2, (b + d) // 2)
PY
)
  if [ -z "$xy" ]; then
    echo "!! could not find '$1' on screen"
    return 1
  fi
  adb shell input tap $xy
}

count_photos() {
  adb shell "ls /sdcard/Pictures/MimiCam 2>/dev/null | grep -c jpg" | tr -d '\r'
}

start_app() {
  adb shell am start -S -W -n $PKG/.MainActivity "$@" >/dev/null
  sleep 6
}

shoot() {
  local before after
  before=$(count_photos)
  tap_desc Shutter || { FAIL=1; return; }
  for _ in $(seq 1 15); do
    sleep 1
    after=$(count_photos)
    [ "$after" -gt "$before" ] && return
  done
  echo "!! no photo saved for $1"
  FAIL=1
}

adb install -r -g MimiCam.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb logcat -c

N=$(python3 -c "import re;print(len(re.findall(r'CamFilter\(\"', open('app/src/main/java/com/isaac/mimicam/Filters.kt').read())))")
echo "Testing $N filters"
for i in $(seq 0 $((N - 1))); do
  start_app --ei filter "$i"
  adb exec-out screencap -p > "$OUT/filter_$(printf %02d "$i").png"
  shoot "filter $i"
done

for f in 1 2 3; do
  start_app --ei filter 2 --ei frame "$f"
  adb exec-out screencap -p > "$OUT/frame_$f.png"
  shoot "frame $f"
done

start_app --ei filter 5 --ez front true
adb exec-out screencap -p > "$OUT/front.png"
shoot "front camera"

tap_desc Gallery && sleep 3
adb exec-out screencap -p > "$OUT/gallery.png"
tap_desc "Photo 1" && sleep 3
adb exec-out screencap -p > "$OUT/viewer.png"

TOTAL=$(count_photos)
echo "Photos saved: $TOTAL (expected $((N + 4)))"
[ "$TOTAL" -ge $((N + 4)) ] || FAIL=1

mkdir -p "$OUT/photos"
adb pull /sdcard/Pictures/MimiCam/. "$OUT/photos/" >/dev/null
adb logcat -d -b crash > "$OUT/crash.txt"
adb logcat -d | grep -iE "mimicam|AndroidRuntime|CameraX|ImageCapture" | tail -400 > "$OUT/log.txt"
if [ -s "$OUT/crash.txt" ]; then
  echo "!! app crashed:"; cat "$OUT/crash.txt"; FAIL=1
fi
echo "FAIL=$FAIL" > "$OUT/result.txt"
exit $FAIL
