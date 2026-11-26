<p align="center"><img src="assets/logo.png" width="112" alt="Nearchat logo"></p>

<h1 align="center">Nearchat</h1>

<p align="center">Chat, share and call with people nearby: no internet, no SIM balance, no Wi-Fi router.<br>
Phone to phone over Bluetooth and Wi-Fi Direct, with mesh relaying through other Nearchat phones.<br>
Part of the <b>Basalt</b> suite of offline Android apps.</p>

---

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
| Address | `keyHash` = first 16 bytes of SHA-256(X25519 public ‖ Ed25519 public) |
| 1:1 messages | Fresh ephemeral X25519 key per message → HKDF-SHA256 → AES-256-GCM, header as associated data |
| Groups | Random 256-bit group key, sent to each member inside a 1:1 encrypted message; AES-256-GCM |
| Signatures | Ed25519 over the header and ciphertext (everything except the TTL, which relays decrement) |
| Verification | QR code holds name, both public keys and a fingerprint; scanning marks the contact Verified |
| Calls | 16 kHz PCM over a Nearby stream, encrypted with AES-CTR under a per-call key sent in the encrypted offer |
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
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Google Nearby Connections refuses to scan without location access (on every Android version). Nearchat never reads or stores your location |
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
