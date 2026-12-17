# Changelog

Every version of Nearchat, newest first. Signed APKs are on the [releases page](https://github.com/muhammadahmad545-code/nearchat/releases).

## 1.5.1

- **Readable status bar in every theme:** the clock and battery icons now follow the theme you pick in Nearchat. Before, choosing Dark while the phone was in light mode left dark icons on a dark background.

## 1.5

- **Pin and mute chats:** long-press a chat (or use the chat's menu) to pin it to the top or mute its notifications. Muted chats still receive messages and show them as unread.
- **Block and rename contacts:** long-press a contact to give them a name only you see, block them (their messages, calls and requests are ignored; SOS alerts still get through) or remove them. Blocked contacts are marked in the list.
- **Same names told apart:** two chats with the same name show a short id next to it.
- **Day dividers:** messages are grouped under Today, Yesterday or the date, so you can tell when they were sent. The chat list says "Yesterday" and shows the year for older chats.
- **Urdu reads right to left:** a message that is mostly Urdu reads correctly even when it starts with an English name.
- **Send again:** a message that failed to go out can be sent again from its menu.
- Pins, mutes, blocks and names travel with your backups.

## 1.4

- **Updates keep downloading in the background:** after you tap Update you can leave the app or let the phone sleep; Android's download manager carries on (progress shows in the notification shade) and, when notifications are allowed, a *Update ready — tap to install* notification appears. Reopening the app shows *Install update*, never an error, and a dropped connection is retried automatically.
- **Simpler Updates section:** *Check for updates* shows the installed version and its size, with a proper Check button. The update card shows short, cleaned-up notes before downloading and only the progress while downloading.

## 1.3

- **Appearance, your way:** Settings → Appearance. Theme (system, light, dark), 12 accent colours or any colour from the picker, background tone (neutral, warm, cool, tinted, pure black), font (Inter, Manrope, Space Grotesk, Lora or the system font), text size and bold text, density, corner shape, depth (flat, soft shadows or glass), navigation bar style and animations.
- **Live preview:** the whole app shows your choices while the Appearance screen is open; Apply keeps them, leaving without applying puts everything back, and Reset to default is one tap away. Custom colours are adjusted just enough to stay readable in both themes.

## 1.2

- **Backup and restore for a new phone:** Settings → *Back up to a file* saves your chats, contacts, groups, photos and files, your profile, settings and identity keys into one `.zip`, through Android's own "Save to" screen (Downloads, Drive, a USB stick…).
- **Restore keeps you you:** on a new phone, tap *Restore from a backup* on the profile screen. The phone takes over your identity, so the fingerprint stays the same and contacts keep recognising you. On a phone that already has its own chats, the chats are added and the phone keeps its own keys (the confirmation says so).
- **Password required:** the file holds private keys, so every entry is sealed with AES-256-GCM under a key derived from your password (PBKDF2-SHA256, 210,000 rounds). A wrong password and a damaged file are told apart, and both are caught before anything changes.
- **Safe to repeat:** messages, chats and contacts already on the phone are skipped, and the import runs in one database transaction.

## 1.1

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
