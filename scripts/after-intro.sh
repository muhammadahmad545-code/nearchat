# Sourced by scripts/smoke.sh after the introduction: create the profile (name, colour, emoji).
if wait_for "Display name" 15; then
  shot setup-profile
  tap_class EditText 0
  type_text "Ava Test"
  hide_keyboard
  tap_text "🌿"
  tap_text "Continue"
  sleep 4
fi
# All runtime permissions are granted at install (-g); if the permissions screen still shows, skip it.
has_text "Not now" && tap_text "Not now" && sleep 2
true
