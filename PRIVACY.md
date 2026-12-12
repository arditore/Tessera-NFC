# Privacy

Tessera reads and writes NFC tags. Everything it does happens on your phone. This page lists
what it handles, what it keeps, where, and how to get rid of it. The same text ships inside the
app (Settings, Privacy, Privacy policy), copied from this file when the APK is built, so the two
cannot drift apart.

## The short version

- Tessera has no internet permission. Android does not let an app without it open a network
  connection, so nothing can leave the phone through Tessera, by design or by accident.
- There is no account, no analytics, no advertising, no crash reporting and no telemetry of any
  kind. The build checks every library against a list of known tracking, advertising and network
  SDKs and fails if one appears.
- Nothing is written to a tag unless you prepared the content, confirmed it, and then held a tag
  to the phone. A write is reported as successful only after the tag has been read back and
  matched byte for byte.
- The history keeps only a summary of each scan by default. Tag identifiers and tag contents are
  kept only if you turn that on, and then they are encrypted.

## What is processed

When a tag comes near the phone while Tessera is open, Android hands it to the app. Tessera then
reads, in memory:

- the technologies the tag supports and what the chip reports about itself (type, sizes, flags);
- its identifier (UID);
- its NDEF message, if it has one, and each record in it;
- for some tag families, the memory pages or blocks that can be read without a key.

MIFARE Classic sectors are read with the three keys Android itself publishes (the factory default
key, the MAD key and the NFC Forum key), and with any key you type in yourself for your own card.
NTAG and Ultralight pages protected by a password are read only if you type that password in.
A password or key you enter is used once for that one read and is never stored. Tessera does not
guess, brute-force or crack a password or key, does not rewrite a tag's serial number, and does not
attempt to get around any authentication or access control it has not been given the secret for.

When you copy a tag's raw pages to another tag, only the readable data pages are written; the serial
number, lock, capability and configuration pages are never written, and the result tells you exactly
what was and was not copied.

The ISO-DEP console sends exactly the commands you type and shows the answers. It sends nothing
on its own.

All of this stays in memory until the next tag replaces it, or until you clear it. With private
scanning on, it is forgotten as soon as the app leaves the screen.

## What is stored, and where

Everything Tessera stores is in its private app storage, which other apps cannot read.

| What | Where | When |
| --- | --- | --- |
| Settings (theme, history choices, scanning options) | `files/datastore/settings.preferences_pb` | Always, once you change a setting |
| Scan history | `databases/history.db` | Only while history is on and private scanning is off |
| History data key, wrapped | `no_backup/history.key` | Created the first time an identifier or content is stored |
| Wrapping key | Android Keystore, alias `history-wrapping-key-v1` | Same as above; the key itself never leaves the Keystore |

Each history entry always holds: the time, whether it was a read, write, erase or format, the
technologies, the chip name, the tag family, how many records the message had and what kinds
they were (labels such as "URI" or "Text", never their contents), the message size, the capacity
and whether the tag was writable.

Two more fields are empty unless you allow them in Settings, History (Keep identifiers, Keep
tag contents):

- **Identifier.** Off by default. A tag's UID never changes, so a stored list of UIDs can show
  which badge, card or object was near the phone and when.
- **Contents.** Off by default. Tags can carry addresses, phone numbers, Wi-Fi passwords or
  contact cards.

When allowed, both are encrypted with AES-256-GCM before they reach the database, using a random
key that is itself encrypted by a key held in the Android Keystore. Turning either switch off
removes that field from every existing entry, not only from new ones.

Entries delete themselves after the retention period you choose (30 days by default). The
database uses SQLite's secure delete, so removed rows are overwritten rather than just unlinked,
and it is compacted after a clear.

Nothing is backed up. Android's cloud backup and device-to-device transfer are both disabled for
Tessera, so neither the history nor the settings follow you to another phone.

## Does anything leave the device?

No, not through Tessera. Three actions hand something to another part of the system, and each one
happens only when you tap it:

- **Copy** puts a value or a report on the clipboard. It is marked as sensitive, so Android 13 and
  later do not show it in the clipboard preview, but any app you paste into will receive it, and
  some keyboards can see the clipboard.
- **Open** passes a link, phone number or address from a record to the app you choose (a browser,
  the dialer, a map). That app may use the network; Tessera does not.
- **NFC settings** opens the system settings screen so you can switch NFC on.

Tessera writes nothing about tags to the system log.

## Permissions

| Permission | Why |
| --- | --- |
| `android.permission.NFC` | To read and write tags. A normal permission, granted at install. |
| `app.tessera.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added by the AndroidX core library and held only by Tessera itself. It keeps the app's internal broadcast receiver private on older Android versions. It grants nothing to anyone else. |

That is the complete list. Tessera does not ask for the internet, network state, location,
storage, camera, contacts or notifications. The Privacy screen in the app reads the permissions
from Android at run time rather than from a fixed list, and the build fails if the merged manifest
contains any permission not listed here.

NFC is declared as optional hardware, so the app still installs on a phone without it and simply
explains that it cannot read tags.

## Screen privacy

- **Hide identifiers** (Settings, Scanning) shows UIDs and Wi-Fi passwords as dots until you tap
  them, for screens other people can see.
- **Protect the screen** (Settings, Scanning) blocks screenshots and screen recording and blanks
  Tessera in the recent apps view.
- **Private scanning** (Settings, History) keeps nothing at all: no history entry is written, whatever the history
  settings say, and the last scan is wiped from memory when you leave the app.

## Libraries

Tessera is built only on open source libraries from Android Jetpack (AndroidX), Kotlin
(JetBrains) and Dagger/Hilt (Google). None of them performs network requests in this app, and
none collects data. The exact list compiled into the APK you are running is shown under Settings,
Privacy, Libraries; it is generated by the build from the resolved classpath, not written by
hand. See [DEPENDENCIES.md](DEPENDENCIES.md) for what each library is for.

## How to delete your data

- **One entry:** open it in History and delete it.
- **All history:** Settings, History, Clear history now. This deletes every entry, destroys the
  encryption key so no leftover page can ever be decrypted, and compacts the database.
- **Identifiers or contents only:** turn off the matching switch in Settings, History.
- **Everything:** uninstall Tessera, or clear its storage in the Android app settings. Android
  removes the database, the settings and the Keystore key with it.

## Questions

Tessera is open source. Every claim on this page can be checked against the code, starting with
`app/src/main/AndroidManifest.xml` and the build checks in `build-logic`.
