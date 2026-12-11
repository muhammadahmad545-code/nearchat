<p align="center"><img src="assets/logo.png" width="112" alt="Nearchat logo"></p>

<h1 align="center">Nearchat</h1>

<p align="center">Chat, share and call with people nearby: no internet, no SIM balance, no Wi-Fi router.<br>
Phone to phone over Bluetooth and Wi-Fi Direct, with mesh relaying through other Nearchat phones.<br>
Part of the <b>Basalt</b> suite of offline Android apps.</p>

---

## What's new in 1.5

- **Pin and mute chats:** long-press a chat (or use the chat's menu) to pin it to the top or mute its notifications. Muted chats still receive messages and show them as unread.
- **Block and rename contacts:** long-press a contact to give them a name only you see, block them (their messages, calls and requests are ignored; SOS alerts still get through) or remove them. Blocked contacts are marked in the list.
- **Same names told apart:** two chats with the same name show a short id next to it.
- **Day dividers:** messages are grouped under Today, Yesterday or the date, so you can tell when they were sent. The chat list says "Yesterday" and shows the year for older chats.
- **Urdu reads right to left:** a message that is mostly Urdu reads correctly even when it starts with an English name.
- **Send again:** a message that failed to go out can be sent again from its menu.
- Pins, mutes, blocks and names travel with your backups.

## What's new in 1.4

- **Updates keep downloading in the background:** after you tap Update you can leave the app or let the phone sleep; Android's download manager carries on (progress shows in the notification shade) and, when notifications are allowed, a *Update ready — tap to install* notification appears. Reopening the app shows *Install update*, never an error, and a dropped connection is retried automatically.
- **Simpler Updates section:** *Check for updates* shows the installed version and its size, with a proper Check button. The update card shows short, cleaned-up notes before downloading and only the progress while downloading.

## What's new in 1.3

- **Appearance, your way:** Settings → Appearance. Theme (system, light, dark), 12 accent colours or any colour from the picker, background tone (neutral, warm, cool, tinted, pure black), font (Inter, Manrope, Space Grotesk, Lora or the system font), text size and bold text, density, corner shape, depth (flat, soft shadows or glass), navigation bar style and animations.
- **Live preview:** the whole app shows your choices while the Appearance screen is open; Apply keeps them, leaving without applying puts everything back, and Reset to default is one tap away. Custom colours are adjusted just enough to stay readable in both themes.

## What's new in 1.2

- **Backup and restore for a new phone:** Settings → *Back up to a file* saves your chats, contacts, groups, photos and files, your profile, settings and identity keys into one `.zip`, through Android's own "Save to" screen (Downloads, Drive, a USB stick…).
- **Restore keeps you you:** on a new phone, tap *Restore from a backup* on the profile screen. The phone takes over your identity, so the fingerprint stays the same and contacts keep recognising you. On a phone that already has its own chats, the chats are added and the phone keeps its own keys (the confirmation says so).
- **Password required:** the file holds private keys, so every entry is sealed with AES-256-GCM under a key derived from your password (PBKDF2-SHA256, 210,000 rounds). A wrong password and a damaged file are told apart, and both are caught before anything changes.
- **Safe to repeat:** messages, chats and contacts already on the phone are skipped, and the import runs in one database transaction.

## What's new in 1.1

- **SOS alert**: hold the red SOS button for 3 seconds. Your name, an optional note and your GPS position
  go to all your contacts (end-to-end encrypted, up to **10 hops**) and to the Nearby room. Receivers get a loud
  full-screen alert and a card with the distance and an arrow towards you. One SOS per minute.
- **Share location and Find**: in a chat, + → Location: send your position once, or share it live for 15 minutes
  or 1 hour (an update at most every 30 s). Friends open **Find**: a compass arrow, the distance and how old the
  last update is, with no map tiles or internet. "Open in maps app" hands the coordinates to an offline map app.
- **Reply, reactions and Seen**: swipe a message right (or long-press) to reply with a quote; six emoji
  reactions; blue ✓✓ when a 1:1 message was seen. Read receipts can be turned off (then you don't see others' either).
- **Edit and delete for everyone** within 15 minutes. The change travels through the mesh and is only applied
  when it is signed by the same person who sent the message.
- **Walkie-talkie**: hold "Hold to talk" in a chat to speak live to members in direct range; everyone sees who is talking.
- **Network screen** (Nearby → Network): phones in direct range, messages relayed for others (today and total),
  your messages waiting for a path, and average hops. Every message has **Info** (long-press): sent, delivered,
  seen and "via N hops".
- **Battery saver**: searches for new phones 20 s out of every 2 minutes instead of all the time.
- Upgrading from 1.0 keeps all chats (database migration, tested by installing 1.0.0 and upgrading on CI).

## What it is

Nearchat turns the phones around you into a small private network. Messages go straight to a friend's
phone when it is close, or hop through other Nearchat phones in between. It is useful at festivals,
on hikes, on campus, in a building with no signal, or when the network is down.

### Honest limits

- **Nearby only.** A phone reaches others about **30–100 m** away directly (less through walls). Further
  away works only when other Nearchat phones sit in between and relay. Someone far away with no chain of
  phones between you **cannot** be reached.
- **Store and forward, not magic.** A message waits up to **48 hours** in the mesh for a path. If nobody
  carries it to the recipient in that time, it expires. "Sent" means it left your phone; "Delivered"
  means the recipient's phone confirmed it.
- **Calls and big files need direct range.** Voice calls and files over 5 MB only work between two phones
  close to each other. Through the mesh, files are capped at 5 MB and sent in chunks.
- **GPS indoors and the compass.** GPS works offline but needs open sky; indoors a fix can take minutes or never
  come (an SOS then goes without a location after 20 s and says so). The compass arrow is thrown off by metal,
  magnets and phone cases; moving the phone in a figure 8 recalibrates it. Distances are as good as both GPS fixes.
- **Walkie-talkie and calls are direct-range only**, and an SOS still needs a chain of Nearchat phones to reach anyone.
- **The Nearby room is public.** It is not encrypted; anyone in range can read it.
- Relays see some metadata (see below). Battery use goes up while "Stay reachable" is on.

## Features

- **Profile and keys**: pick a display name, colour and emoji. Your keys are made on the phone.
- **Contacts**: add people by scanning each other's QR codes (shown as **Verified**), or send a request
  to someone in the Nearby list (accepted contacts stay **Unverified** until you scan codes).
- **Chats**: 1:1 and group chats with *sending → sent (in the mesh) → delivered (end-to-end ack)*,
  timestamps, unread counts and search across chats and messages.
- **Groups**: create a group from contacts; its key is sent to each member encrypted to them.
- **Sharing**: photos and files from the system picker, and hold-to-record voice notes.
- **Voice calls** with a contact in direct range, with mute and speaker.
- **Nearby room**: one public channel for everyone in range, with a live count of Nearchat phones nearby.
- **Stay reachable**: a foreground service keeps the mesh running with a quiet notification
  (on by default, with a Turn off action).
- **Notifications** with Reply and Mark read.
- **Privacy**: optional app lock (fingerprint, face or screen lock), disappearing messages per chat
  (off, 1 hour, 1 day, 1 week), delete chat, export a chat as text.
- **Quick access**: a Quick Settings tile "Nearchat reachable" and launcher shortcuts
  (New chat, Scan QR, Nearby room).
- Light and dark themes, in-app updates from GitHub releases.

## How the mesh works

```
  Ava ──── Bluetooth / Wi-Fi Direct ──── Ben ──── ... ──── Cleo
  (sender)                              (relay)          (recipient)

  1. Ava seals a message for Cleo and signs it            envelope, ttl 6
  2. Ava's phone sends it to every phone it is linked to  ──► Ben
  3. Ben can't open it. He forwards it with ttl 5,        ──► Cleo
     and keeps a copy for 48 h for phones he meets later
  4. Cleo opens it and sends a signed delivery ack back   ◄── ack
  5. Every phone the ack passes drops its stored copy; Ava sees "Delivered"
```

- **Transport**: Google Nearby Connections, strategy `P2P_CLUSTER`, service id `dev.basalt.nearchat`.
  Every phone advertises and discovers at the same time; Nearby picks Bluetooth, BLE or Wi-Fi
  Direct/hotspot by itself and needs no internet.
- **Flooding with dedupe**: each envelope id is handled once; a phone forwards envelopes that are not only
  for itself to all its other neighbours with `ttl - 1` (default 6 hops).
- **Store and forward**: forwarded envelopes stay in a size-capped queue (24 MB) for 48 hours and are offered
  to every phone that connects later. The queue survives restarts.
- **Acks**: a delivery ack is itself an envelope travelling back to the sender; it also clears the delivered
  message from queues on the way.
- The router is pure Kotlin and is tested with an in-memory network of phones in a line (A–B–C…):
  relaying, dedupe across a triangle, TTL limits, store and forward when the recipient appears later,
  48-hour expiry, the size cap, tampering and forged senders, groups and the public room
  (`app/src/test/.../MeshSimulationTest.kt`).

## Security design

| Piece | Choice |
|---|---|
| Identity | X25519 (key agreement) + Ed25519 (signatures), generated on the phone with Tink's primitives |
| Key storage | Private keys encrypted with an AES-256-GCM key held in the Android Keystore |
| Backup files | Only when you make one. Zip with a plain header (salt, iterations, password check) and every entry sealed with AES-256-GCM under PBKDF2-SHA256 (210,000 rounds) of a required password of 8+ characters. Android's automatic cloud backup stays off |
| Address | `keyHash` = first 16 bytes of SHA-256(X25519 public ‖ Ed25519 public) |
| 1:1 messages | Fresh ephemeral X25519 key per message → HKDF-SHA256 → AES-256-GCM, header as associated data |
| Groups | Random 256-bit group key, sent to each member inside a 1:1 encrypted message; AES-256-GCM |
| Signatures | Ed25519 over the header and ciphertext (everything except the TTL, which relays decrement) |
| Verification | QR code holds name, both public keys and a fingerprint; scanning marks the contact Verified |
| Calls | 16 kHz PCM over a Nearby stream, encrypted with AES-CTR under a per-call key sent in the encrypted offer |
| SOS | Same envelope format, sent once per contact (encrypted) and once to the public room (signed, readable by all), TTL 10 |
| Edits and deletes | Accepted only if the change is signed by the original sender and made within 15 minutes (2 min clock skew allowed) |
| Direct files | Encrypted with a random AES-GCM key sent as a Nearby FILE payload; the key travels in an encrypted offer |

**Envelope** (binary): `version · kind · id(16) · from(16) · to(16) · ttl · createdAt · body · signature(64)`.
`to` is the recipient's key hash, a group id, or zeros for the public room.

**What relays can see**: the envelope id, kind, TTL, time, size and the sender and recipient key hashes
(pseudonymous, not names), and which message an ack confirms. **What they can't see**: the content, the
sender's name, file names, or anything inside. They also can't change a message without breaking its
signature and authentication tag. Contacts added over the air (not by QR) could in theory be
impersonated by someone in the middle at the moment you add them, which is why they stay "Unverified"
until you scan each other's codes. There is no forward secrecy for the recipient's long-term key.

## Permissions — and why

| Permission | Why |
|---|---|
| Nearby devices: `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` (Android 12+) | Find, be found by and connect to Nearchat phones |
| `NEARBY_WIFI_DEVICES` (Android 13+) | Faster Wi-Fi Direct links; marked `neverForLocation` |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Nearby Connections refuses to scan without it. Since 1.1 the GPS is also **read**, but only when you send an SOS, share your location, or have a Find screen or SOS card open (to point the arrow). It is sent only to the chat you choose, never stored elsewhere |
| `FOREGROUND_SERVICE_LOCATION` | Keeps a live location share you started running while the phone is in your pocket; only during the share |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Wi-Fi Direct/hotspot upgrades made by Nearby Connections |
| `RECORD_AUDIO` | Voice notes and calls, only while recording or in a call |
| `CAMERA` | Scanning QR codes |
| `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT` | Messages, requests, incoming calls |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | "Stay reachable" in the background |
| `USE_BIOMETRIC` | Optional app lock |
| `INTERNET`, `REQUEST_INSTALL_PACKAGES` | Only for checking GitHub for updates; chatting never uses the internet |

## Stack

- Kotlin, Jetpack Compose, Material 3, Navigation Compose
- Room (KSP), Coroutines/Flow
- Google Nearby Connections (`play-services-nearby`)
- Tink (X25519, Ed25519, HKDF), Android Keystore
- CameraX + ML Kit barcode scanning (bundled model), ZXing for drawing QR codes
- `:basalt` module: the Basalt design system ported to Compose (palette, spacing, radii, Inter type scale,
  cards, grouped rows, buttons, chips, badges, empty states, docked nav bar, onboarding) and the GitHub
  release updater
- minSdk 26, target/compile SDK 35

## Building

There is nothing to configure: `./gradlew testDebugUnitTest lintDebug` runs the unit tests and lint, and
`./gradlew :app:assembleRelease` builds one APK per processor type (arm64-v8a, armeabi-v7a, x86_64) with
R8 and resource shrinking. CI (`.github/workflows/build.yml`) does both, then installs the x86_64 APK on an
emulator and runs `scripts/smoke.sh` and `scripts/e2e.sh` (onboarding, profile, QR code, Nearby tab,
public room, group validation, settings, foreground service, tile, shortcuts, persistence).
Release builds are signed with the suite key from repository secrets; without them CI builds a
debug-signed APK for verification only.

## How updates work

Nearchat checks `releases/latest` of this repository when it starts and again when it returns to the
foreground after 15 minutes (only when the phone has internet). If a newer version exists, the Chats tab
shows an update card. The app picks the APK for your processor, downloads it, checks its size and SHA-256
(from GitHub's digest or the `.sha256` file next to it), then opens Android's installer. Android also checks
that the update is signed with the same key. Settings → Updates checks by hand.
