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
shot e2e-room
back; sleep 1
has_text "Nearby room" || back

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
if swipe_to "Honest limits" || has_text "Nearby only"; then pass "Settings states the honest limits"; else fail "no honest limits"; fi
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
for id in new_chat scan_qr nearby_room; do
  if echo "$SC" | grep -q "id=$id"; then pass "launcher shortcut $id is registered"; else fail "launcher shortcut $id missing"; fi
done
adb shell am start -a android.intent.action.VIEW -d nearchat://room -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "Public room" 10 "Nearby room shortcut opens the room"
adb shell am start -a android.intent.action.VIEW -d nearchat://newchat -n "$PKG/.MainActivity" >/dev/null; sleep 4
expect "New chat" 10 "New chat shortcut opens the contact picker"

# --- Persistence after relaunch -----------------------------------------------------------------------
relaunch
tap_text "Settings"; sleep 2
expect "Ava Test" 10 "profile persists after relaunch"
tap_text "Chats"; sleep 2
shot e2e-chats
alive || fail "app is not running at the end"
