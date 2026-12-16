#!/bin/bash
# README screenshots: install a debug build on an emulator, fill it with sample chats, photograph real screens.
# Usage: screenshots.sh <debug apk>
set -eu
PKG=dev.basalt.nearchat; OUT=screenshots
mkdir -p "$OUT"
adb wait-for-device
adb install -r -g "$1"

# A tidy status bar: the real time (it must match the chats), full battery, no notification icons.
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
clean_bar() {
  demo enter
  demo clock -e hhmm "$(adb shell date +%H%M | tr -d '\r')"
  demo battery -e level 100 -e plugged false
  demo network -e wifi hide -e mobile hide -e airplane show
  demo notifications -e visible false
}

adb logcat -c
adb shell am broadcast -f 32 -n "$PKG/.DemoSeedReceiver"
for i in $(seq 1 20); do
  LINE=$(adb logcat -d -s NearchatDemo:I | grep 'seeded' | tail -1 || true)
  [ -n "$LINE" ] && break
  sleep 2
done
[ -n "$LINE" ] || { adb logcat -d -s NearchatDemo:* AndroidRuntime:E; echo "::error::sample chats were not created"; exit 1; }
DIRECT=$(echo "$LINE" | sed -E 's/.*direct=([^ ]+).*/\1/' | tr -d '\r')
GROUP=$(echo "$LINE" | sed -E 's/.*group=([^ ]+).*/\1/' | tr -d '\r')

# snap <file name> [nearchat:// link]
snap() {
  adb shell am force-stop "$PKG"; sleep 1
  if [ -n "${2:-}" ]; then adb shell am start -W -a android.intent.action.VIEW -d "nearchat://$2" -n "$PKG/.MainActivity" >/dev/null
  else adb shell am start -W -n "$PKG/.MainActivity" >/dev/null; fi
  sleep 8
  clean_bar; sleep 2
  adb exec-out screencap -p > "$OUT/$1.png"
}

snap warm-up
rm "$OUT/warm-up.png"
snap chats
snap chat "chat/$DIRECT"
snap group "chat/$GROUP"
snap nearby nearby
snap sos sos
adb shell am broadcast -f 32 -n "$PKG/.DemoSeedReceiver" --ei theme 2 >/dev/null; sleep 2
adb shell cmd uimode night yes; sleep 2
snap chat-dark "chat/$DIRECT"
snap chats-dark
ls -la "$OUT"
