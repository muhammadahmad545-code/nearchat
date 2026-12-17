# End-to-end checks for Nearchat. Sourced by scripts/smoke.sh after the tab tour.
# The CI emulator has no second phone and fake radios, so this covers everything one phone can do.

swipe_up() {
  local size w h
  size=$(adb shell wm size | tr -d '\r' | awk '{print $NF}' | tail -1)
  w=${size%x*}; h=${size#*x}
  adb shell input swipe $((w / 2)) $((h * 3 / 4)) $((w / 2)) $((h / 4)) 400; sleep 1
}
swipe_to() { for i in 1 2 3 4 5 6 7 8; do has_text "$1" && return 0; swipe_up; done; has_text "$1"; }
relaunch() { adb shell am force-stop "$PKG"; sleep 2; launch; wait_for "Chats" 20; sleep 2; }
long_press() { local xy; dump; xy=$(_find contains "$1"); [ -n "$xy" ] && adb shell input swipe $xy $xy ${2:-900} && echo "long-pressed '$1' at $xy"; }
svc_running() { adb shell dumpsys activity services "$PKG" | grep -q "MeshService"; }

# --- Profile and your QR code -----------------------------------------------------------------
relaunch
tap_text "Settings"; sleep 2
expect "Ava Test" 10 "profile name shows in Settings"
expect "Fingerprint" 5 "profile shows the key fingerprint"
tap_text "Contacts"; sleep 2
expect "No contacts yet" 10 "contacts start empty"
tap_text "My QR code"; sleep 3
expect "Your QR code" 10 "QR code screen opens"
if has_text "QR code for Ava Test"; then pass "QR code image is shown"; else fail "QR code image missing"; fi
shot e2e-qr
back

# --- Nearby tab: searching, no crash ------------------------------------------------------------
tap_text "Nearby"; sleep 4
expect "Looking for people nearby" 15 "Nearby tab is searching for phones"
expect "Nobody yet" 5 "Nearby tab lists people in range (none on the emulator)"
expect_not "MISSING_PERMISSION" 1 "Nearby Connections started without a permission error"
shot e2e-nearby
alive || fail "app died on the Nearby tab"

# --- Nearby room: public label and a message ------------------------------------------------------
tap_text "Nearby room"; sleep 3
expect "Public room" 10 "Nearby room is labelled public"
tap_class EditText 0; type_text "Hello everyone"
tap_text "Send"; sleep 3
hide_keyboard
expect "Hello everyone" 10 "message shows in the Nearby room"
expect "Today" 5 "messages are grouped under a Today divider"
shot e2e-room
back; sleep 1
has_text "Nearby room" || back

# --- 1.1: replies, reactions, edit/delete and info in the Nearby room --------------------------------
adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
long_press "Hello everyone"; sleep 2
expect "React 👍" 5 "long-press opens the reaction row"
expect "Reply" 3 "long-press offers Reply"
tap_text "Reply"; sleep 2
expect "Replying to yourself" 5 "reply bar shows the quoted message"
tap_class EditText 0; type_text "Me too"
tap_text "Send"; sleep 3
hide_keyboard
expect "Me too" 10 "reply is posted"
expect "Ava Test: Hello everyone" 5 "reply shows the quoted preview"
long_press "Me too"; sleep 2
tap_text "React 👍"; sleep 2
expect "👍 1" 5 "reaction shows under the message"
shot e2e-reply-react
long_press "Hello everyone"; sleep 2
tap_text "Info"; sleep 2
expect "Message info" 5 "message info opens"
expect "Hops" 3 "message info shows hops"
shot e2e-info
tap_text "OK"; sleep 1
long_press "Me too"; sleep 2
tap_text "Edit"; sleep 2
expect "Editing message" 5 "edit mode opens with the message"
tap_text "Cancel reply"; sleep 1
hide_keyboard
long_press "Me too"; sleep 2
tap_text "Delete for everyone"; sleep 3
expect "Message deleted" 5 "delete for everyone replaces the message"
# Location sheet options (in the public room it warns that the location is public)
tap_text "Attach"; sleep 1
tap_text "Location"; sleep 2
expect "Send current location" 5 "location sheet offers a one-off share"
expect "Share live for 15 min" 3 "location sheet offers 15 min live sharing"
expect "Share live for 1 hour" 3 "location sheet offers 1 hour live sharing"
expect "everyone in range will see" 3 "location sheet warns the room is public"
shot e2e-location-sheet
tap_text "Cancel"; sleep 1
alive || fail "app died in the Nearby room"

# --- 1.1: SOS hold, cancel, send and rate limit ---------------------------------------------------------
relaunch
tap_text "SOS"; sleep 3
expect "Hold for 3 seconds" 10 "SOS screen asks for a 3-second hold"
shot e2e-sos
tap_text "Cancel"; sleep 2
expect "No chats yet" 5 "Cancel leaves the SOS screen without sending"
tap_text "SOS"; sleep 3
dump; XY=$(_find contains "Hold for 3 seconds to send SOS")
[ -n "$XY" ] && adb shell input swipe $XY $XY 3600
expect "SOS sent" 40 "holding 3 seconds sends the SOS"
shot e2e-sos-sent
tap_text "Done"; sleep 2
tap_text "SOS"; sleep 3
expect "You sent an SOS recently" 5 "SOS is limited to one per minute"
tap_text "Cancel"; sleep 2
adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "Your SOS" 10 "the SOS shows in the Nearby room"
shot e2e-sos-room

# --- 1.1: Network screen and battery saver ----------------------------------------------------------------
relaunch
tap_text "Nearby"; sleep 3
tap_text "Network"; sleep 3
expect "Relayed today" 5 "Network screen shows relayed counts"
expect "Waiting for a path" 3 "Network screen shows waiting messages"
expect "In direct range" 3 "Network screen shows phones in range"
shot e2e-network
tap_text "Battery saver"; sleep 2
expect "searching 20 s every 2 min" 5 "battery saver turns on"
tap_text "Battery saver"; sleep 2
expect "searching all the time" 5 "battery saver turns off"
back

# --- 1.1: read receipts toggle ------------------------------------------------------------------------------
relaunch
tap_text "Settings"; sleep 2
swipe_to "Read receipts"; sleep 2
tap_text "Read receipts"; sleep 2
expect "you neither send nor see" 5 "read receipts can be turned off"
tap_text "Read receipts"; sleep 2
expect "you send and see" 5 "read receipts turn back on"

# --- Group validation ---------------------------------------------------------------------------
relaunch
tap_text "Contacts"; sleep 2
tap_text "New group"; sleep 3
tap_text "Create group"; sleep 2
expect "Give the group a name" 5 "group needs a name"
tap_class EditText 0; type_text "Trip"
hide_keyboard
tap_text "Create group"; sleep 2
expect "Pick at least one contact" 5 "group with no members is refused"
shot e2e-group
back

# --- Settings items -------------------------------------------------------------------------------
relaunch
tap_text "Settings"; sleep 2
expect "Stay reachable" 5 "Settings has Stay reachable"
expect "App lock" 5 "Settings has App lock"
shot e2e-settings
if swipe_to "Quick Settings tile"; then pass "Settings explains the Quick Settings tile"; else fail "no Quick access section"; fi
if swipe_to "Check for updates"; then pass "Settings has the updater"; else fail "no updates section"; fi
if swipe_to "GPS and compass"; then pass "Settings states the honest limits (GPS and compass)"; else fail "no honest limits"; fi
shot e2e-settings-bottom

# --- Stay reachable: foreground service ---------------------------------------------------------
if svc_running; then pass "Stay reachable runs the foreground service"; else fail "MeshService is not running"; fi
adb shell dumpsys activity services "$PKG" | grep -E "MeshService|isForeground" | head -5
relaunch
tap_text "Settings"; sleep 2
tap_text "Stay reachable"; sleep 3
if svc_running; then fail "service still running after turning Stay reachable off"; else pass "turning Stay reachable off stops the service"; fi
tap_text "Stay reachable"; sleep 3
if svc_running; then pass "turning Stay reachable on starts the service"; else fail "service did not restart"; fi

# --- App lock needs a screen lock (the emulator has none) ------------------------------------------
tap_text "App lock"; sleep 2
expect "Set a screen lock first" 5 "App lock explains it needs a screen lock"
tap_text "OK"; sleep 1

# --- Quick Settings tile -----------------------------------------------------------------------------
TILE="$PKG/$PKG.core.ReachableTileService"
adb shell cmd statusbar add-tile "$TILE"; sleep 2
adb shell cmd statusbar click-tile "$TILE"; sleep 3
adb shell cmd statusbar collapse; sleep 1
if svc_running; then fail "tile did not turn reachability off"; else pass "tile turns reachability off"; fi
adb shell cmd statusbar click-tile "$TILE"; sleep 3
adb shell cmd statusbar collapse; sleep 1
if svc_running; then pass "tile turns reachability back on"; else fail "tile did not turn reachability on"; fi

# --- Launcher shortcuts and deep links -------------------------------------------------------------
SC=$(adb shell dumpsys shortcut | grep -A60 "Package: $PKG")
for id in new_chat scan_qr nearby_room sos; do
  if echo "$SC" | grep -q "id=$id"; then pass "launcher shortcut $id is registered"; else fail "launcher shortcut $id missing"; fi
done
adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "Public room" 10 "Nearby room shortcut opens the room"
adb shell am start -a android.intent.action.VIEW -d nearchat://newchat -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "New chat" 10 "New chat shortcut opens the contact picker"

# --- 1.2: backup to a file, then restore on a "new phone" (app data cleared) ------------------------
# Saves a password-protected backup through Android's Save screen, wipes the app's data, restores it
# from the setup screen (wrong password first), and checks the same identity and messages came back.
# Escape would close the password dialog; Back only while the keyboard is up just hides it.
ime_hide() { adb shell dumpsys input_method | grep -q "mInputShown=true" && adb shell input keyevent 4; sleep 1; }
tap_any() { tap_text "$1" || tap_text "$(echo "$1" | tr '[:lower:]' '[:upper:]')"; }
# Scroll until the text shows, then a little more so it is clear of the bottom tab bar.
reach() { swipe_to "$1" >/dev/null; adb shell input swipe 540 1400 540 1000 300; sleep 1; }
fingerprint() { dump; grep -o 'Fingerprint [0-9A-Za-z :-]*' /tmp/ui.xml | head -1; }
open_backup_file() {
  if ! has_text "$1"; then tap_text "Show roots"; sleep 2; tap_text "Downloads" || tap_text "Download"; sleep 4; fi
  tap_text "$1"; sleep 5
}
adb shell "find /sdcard/Download -name 'nearchat-backup-*' -delete" >/dev/null 2>&1
relaunch
tap_text "Settings"; sleep 2
FP_BEFORE=$(fingerprint)
echo "fingerprint before: $FP_BEFORE"
reach "Back up to a file"
tap_text "Back up to a file"; sleep 5
shot e2e-backup-save-screen
tap_any "Save"; sleep 3
expect "Protect this backup" 10 "backup asks for a password"
tap_class EditText 0; type_text "short"; tap_class EditText 1; type_text "short"; ime_hide
tap_text "Save backup"; sleep 2
expect "at least 8 characters" 5 "a short password is refused"
tap_class EditText 0; adb shell input keyevent KEYCODE_MOVE_END; for i in 1 2 3 4 5 6; do adb shell input keyevent KEYCODE_DEL; done
type_text "secret123"
tap_class EditText 1; adb shell input keyevent KEYCODE_MOVE_END; for i in 1 2 3 4 5 6; do adb shell input keyevent KEYCODE_DEL; done
type_text "secret123"; ime_hide
tap_text "Save backup"; sleep 3
expect "are in the file" 40 "backup saved through Android's Save screen"
shot e2e-backup-saved
tap_text "OK"; sleep 1
BACKUP=$(adb shell "find /sdcard/Download -name 'nearchat-backup-*.zip'" 2>/dev/null | tr -d '\r' | head -1)
if [ -n "$BACKUP" ]; then pass "backup file written ($BACKUP)"; else fail "backup file written to Downloads"; fi
adb exec-out cat "$BACKUP" > "$OUT/backup.zip" 2>/dev/null
python3 - "$OUT/backup.zip" <<'PY' && pass "backup is a sealed zip with nothing readable" || fail "backup is a sealed zip with nothing readable"
import sys, zipfile, json
z = zipfile.ZipFile(sys.argv[1]); names = z.namelist(); print(names)
assert names[:2] == ['backup.json', 'data.enc'], names
h = json.loads(z.read('backup.json')); assert h['encrypted'] is True and h['salt'] and h['check'], h
raw = open(sys.argv[1], 'rb').read()
assert b'Hello everyone' not in raw and b'Ava Test' not in raw
PY

# A "new phone": wipe all app data, then restore from the profile setup screen.
adb shell pm clear "$PKG" >/dev/null; sleep 2
launch; wait_for "Skip" 20; tap_text "Skip"; sleep 2
expect "Display name" 15 "a cleared phone starts at profile setup"
reach "Restore from a backup"
tap_text "Restore from a backup"; sleep 5
shot e2e-restore-picker
NAME=$(basename "${BACKUP:-nearchat-backup.zip}")
open_backup_file "$NAME"
expect "Backup password" 15 "the backup asks for its password"
tap_class EditText 0; type_text "wrongpass1"; ime_hide
tap_text "Open backup"; sleep 5
expect "That password is not right" 20 "a wrong password is refused"
tap_class EditText 0; adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 12); do adb shell input keyevent KEYCODE_DEL; done
type_text "secret123"; ime_hide
tap_text "Open backup"; sleep 5
expect "Restore this backup?" 20 "the right password opens the backup"
expect "becomes Ava Test again" 3 "a fresh phone takes over the backed-up identity"
shot e2e-restore-confirm
tap_text "Restore"; sleep 3
expect "Restore finished" 30 "restore reports what it brought back"
expect "this phone is you again" 3 "restore says the identity is back"
shot e2e-restore-done
tap_text "OK"; sleep 3
has_text "Not now" && tap_text "Not now" && sleep 2
wait_for "Chats" 20
tap_text "Settings"; sleep 2
expect "Ava Test" 10 "the profile is restored"
FP_AFTER=$(fingerprint)
echo "fingerprint after: $FP_AFTER"
if [ -n "$FP_BEFORE" ] && [ "$FP_BEFORE" = "$FP_AFTER" ]; then pass "the same keys (fingerprint) are back"; else fail "fingerprint changed: '$FP_BEFORE' -> '$FP_AFTER'"; fi
adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "Hello everyone" 15 "restored messages are back in the Nearby room"
shot e2e-restored-room
alive || fail "app died after the restore"

# Restoring the same file again adds nothing.
relaunch
tap_text "Settings"; sleep 2
reach "Restore from a backup"
tap_text "Restore from a backup"; sleep 5
open_backup_file "$NAME"
tap_class EditText 0; type_text "secret123"; ime_hide
tap_text "Open backup"; sleep 5
expect "0 not on this phone yet" 20 "a second restore finds nothing new"
tap_text "Restore"; sleep 3
expect "0 messages added" 30 "restoring the same backup twice adds no duplicates"
tap_text "OK"; sleep 2

# --- Persistence after relaunch -----------------------------------------------------------------------
relaunch
tap_text "Settings"; sleep 2
expect "Ava Test" 10 "profile persists after relaunch"
tap_text "Chats"; sleep 2
shot e2e-chats
alive || fail "app is not running at the end"

# --- 1.3: Appearance: draft preview, Apply, persistence after restart, reset ----------------------
read -r NW NH <<<"$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')"; NW=${NW:-1080}; NH=${NH:-1920}
up() { adb shell input swipe $((NW/2)) $((NH*70/100)) $((NW/2)) $((NH*35/100)) 400; sleep 1; }
to_top() { for i in 1 2 3 4 5 6 7 8; do adb shell input swipe $((NW/2)) $((NH*30/100)) $((NW/2)) $((NH*80/100)) 200; done; sleep 1; }
# Scroll until an exact label sits in the upper part of the screen, then tap it (or where it rests at the end).
reach_tap() {
  local last=""
  for i in $(seq 1 12); do
    dump; xy=$(_find exact "$1")
    if [ -n "$xy" ] && { [ "${xy#* }" -lt $((NH*65/100)) ] || [ "$xy" = "$last" ]; }; then adb shell input tap $xy; echo "tapped '$1' at $xy"; sleep 1; return 0; fi
    last="$xy"; up
  done
  echo "could not reach '$1'"; return 1
}
is_selected() { dump; python3 - "$1" <<'PY'
import re, sys, html
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', xml):
    n = m.group(0)
    vals = [html.unescape(v) for v in re.findall(r' (?:text|content-desc)="([^"]*)"', n)]
    if any(v == sys.argv[1] for v in vals):
        sys.exit(0 if ('selected="true"' in n or 'checked="true"' in n) else 1)
sys.exit(1)
PY
}
find_selected() { for i in $(seq 1 10); do dump; [ -n "$(_find exact "$1")" ] && break; up; done; is_selected "$1"; }
adb shell am force-stop "$PKG"; sleep 2
launch; sleep 6; dismiss_anr
tap_text "Settings"; sleep 2
reach_tap "Appearance"; sleep 3
expect "Nearchat, your way" 10 "Appearance screen opens with a live preview"
shot e2e-appearance
reach_tap "Violet accent"
reach_tap "Manrope font"
reach_tap "Cool background"
reach_tap "Glass"
reach_tap "Floating"
shot e2e-appearance-draft
expect "Apply" 5 "changes wait for Apply"
tap_text "Apply"; sleep 2
expect_not "Discard" 2 "Apply saves the draft"
back
shot e2e-appearance-applied
adb shell am force-stop "$PKG"; sleep 2
launch; sleep 6; dismiss_anr
shot e2e-appearance-after-restart
tap_text "Settings"; sleep 2
reach_tap "Appearance"; sleep 3
if find_selected "Violet accent"; then pass "accent choice survives a restart"; else fail "accent choice survives a restart"; fi
if find_selected "Manrope font"; then pass "font choice survives a restart"; else fail "font choice survives a restart"; fi
if find_selected "Floating"; then pass "navigation choice survives a restart"; else fail "navigation choice survives a restart"; fi
reach_tap "Reset to default"
tap_text "Apply"; sleep 2
to_top
if find_selected "Nearchat accent"; then pass "Reset to default returns to the app colour"; else fail "Reset to default returns to the app colour"; fi
back

# --- 1.5.1: the status bar icons follow the app's theme, not the phone's ----------------------------
# Android lists LIGHT_STATUS_BARS on a window that asks for dark icons (for a light background).
dark_icons() {
  adb shell dumpsys window windows > "$OUT/windows.txt" 2>/dev/null
  awk -v app="$PKG/" '/Window #/ { mine = index($0, app) > 0 } mine && /LIGHT_STATUS_BARS/ { found = 1 } END { exit !found }' "$OUT/windows.txt"
}
adb shell cmd uimode night no >/dev/null; sleep 3
adb shell am force-stop "$PKG"; sleep 2
launch; sleep 6; dismiss_anr
if dark_icons; then pass "light theme has dark status bar icons"; else fail "light theme has dark status bar icons"; fi
tap_text "Settings"; sleep 2
reach_tap "Appearance"; sleep 3
tap_text "Dark"; sleep 2
shot e2e-dark-preview
if dark_icons; then fail "previewing Dark on a light phone switches to light icons"; else pass "previewing Dark on a light phone switches to light icons"; fi
back; expect "Discard" 5 "leaving an unapplied theme asks first"; tap_text "Discard"; sleep 2
if dark_icons; then pass "discarding the preview puts dark icons back"; else fail "discarding the preview puts dark icons back"; fi
reach_tap "Appearance"; sleep 3
tap_text "Dark"; sleep 1; tap_text "Apply"; sleep 2
adb shell am force-stop "$PKG"; sleep 2
launch; sleep 6; dismiss_anr
shot e2e-dark-on-light-phone
if dark_icons; then fail "Dark theme on a light phone has light icons after a restart"; else pass "Dark theme on a light phone has light icons after a restart"; fi
tap_text "Settings"; sleep 2
reach_tap "Appearance"; sleep 3
tap_text "System"; sleep 1; tap_text "Apply"; sleep 2
if dark_icons; then pass "going back to System restores dark icons"; else fail "going back to System restores dark icons"; fi
back

# --- 1.4: Updates: version and size, a real Check button, and a download that survives sleep ---------
adb shell am force-stop "$PKG"; sleep 2
launch; sleep 6; dismiss_anr
tap_text "Settings"; sleep 2
swipe_to "Check for updates" >/dev/null
dump
if grep -qE 'text="Version [0-9.]+ · [0-9.]+ MB"' /tmp/ui.xml; then pass "updates row shows the version and app size"; else fail "updates row shows the version and app size"; fi
if [ -n "$(_find exact "Check")" ]; then pass "updates row has a Check button"; else fail "updates row has a Check button"; fi
if has_text "Release notes" || has_text "checks each time"; then fail "updates section has no developer details"; else pass "updates section has no developer details"; fi
shot e2e-updates-row

# Treat the latest release as new (adb-only hook), start the download, then leave and let the phone sleep.
# GitHub's API sometimes rate-limits the shared CI address ("Update problem"); wait and try again.
for attempt in 1 2 3; do
  adb shell am force-stop "$PKG"; sleep 2
  adb shell am start -n "$PKG/dev.basalt.nearchat.MainActivity" --es basalt.update_test 1 >/dev/null 2>&1; sleep 8
  tap_text "Settings"; sleep 2
  swipe_to "Update" >/dev/null
  wait_contains "is available" 10 && break
  echo "update not offered yet (attempt $attempt); waiting before trying again"; sleep 40
done
# Only GitHub's own rate limit on the shared CI address skips these steps; any other update problem still fails.
if ! wait_contains "is available" 20 && wait_contains "Too many update checks right now" 2; then
  shot e2e-update-rate-limited
  echo "::warning title=Update test skipped::GitHub rate-limited this runner, so the update download was not tested in this run."
  echo "E2E SKIP: update download (GitHub rate-limited this runner)"
else
  expect "is available" 20 "the latest release is offered (test mode)"
  shot e2e-update-available
  tap_text "Update"; sleep 1
  shot e2e-update-downloading
  if has_text "continues in the background" || has_text "ready to install"; then pass "download starts and says it continues in the background"; else fail "download starts and says it continues in the background"; fi
  adb shell input keyevent KEYCODE_HOME; sleep 1
  adb shell input keyevent 223; sleep 20
  adb shell input keyevent 224; sleep 2
  adb shell input keyevent 82; sleep 1
  adb shell dumpsys notification --noredact > "$OUT/notifications-update.txt" 2>/dev/null
  launch; sleep 5; dismiss_anr
  tap_text "Settings"; sleep 2
  swipe_to "Install update" >/dev/null
  expect "Install update" 30 "after leaving the app and sleeping, the update is ready to install"
  expect_not "Update problem" 1 "no error after the phone slept"
  shot e2e-update-ready
  grep -q "Update ready" "$OUT/notifications-update.txt" && pass "Update ready notification was posted" || echo "note: no Update ready notification (notifications may be off on the emulator)"
fi

# --- Upgrade from the released 1.0.0 keeps data (Room migration 1 -> 2) ----------------------------------
OLD=$(ls old/*-x86_64.apk 2>/dev/null | head -1)
if [ -n "$OLD" ]; then
  NEW=$(ls dist/*-x86_64.apk | head -1)
  adb uninstall "$PKG" >/dev/null
  if adb install -g "$OLD" >/dev/null; then
    launch; wait_for "Skip" 20; tap_text "Skip"; sleep 2
    source scripts/after-intro.sh
    wait_for "Chats" 20
    adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
    tap_class EditText 0; type_text "From version one"; tap_text "Send"; sleep 3; hide_keyboard
    expect "From version one" 10 "1.0.0 posts a message before the upgrade"
    adb shell am force-stop "$PKG"
    if adb install -r -g "$NEW"; then
      launch; wait_for "Chats" 20
      adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
      expect "From version one" 10 "upgrade from 1.0.0 keeps messages (database migration)"
      shot e2e-upgraded
      relaunch
      tap_text "Settings"; sleep 2
      expect "Ava Test" 10 "upgrade from 1.0.0 keeps the profile and keys"
    else
      fail "could not install the new APK over 1.0.0 (signing key mismatch?)"
    fi
  else
    echo "could not install 1.0.0; skipping the upgrade test"
  fi
else
  echo "no 1.0.0 APK downloaded; skipping the upgrade test"
fi
