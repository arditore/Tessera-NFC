# Tessera NFC

An offline NFC reader, writer and copier for Android, built in Kotlin with Jetpack Compose and
Material 3. It reads tags and tells you honestly what they are, writes every common record type with
read-back verification, and copies what is technically copyable, all without ever touching the
network.

> For educational and professional use only. Tessera NFC is a tool for inspecting and working with
> NFC tags you own or are authorised to work with. The authors are not responsible for what users do
> with it. Do not use it to copy, alter or interfere with cards or tags you do not own or have no
> permission to use. You are responsible for following the laws that apply to you.

## What it does

**Read.** Hold a tag to the phone on any screen. Tessera identifies the chip, its family and the
technologies it supports (NfcA/B/F/V, ISO-DEP, NDEF, NDEF Formatable, MIFARE Ultralight, MIFARE
Classic, NFC Barcode), shows the UID, parses the NDEF message and decodes each record, and reads the
page or block memory where the technology allows it without a key. A malformed message is recovered
as far as it parses and the break is pointed out. Nothing about a tag is probed that Android has not
already offered: an ISO-DEP card such as a bank card or a passport is described, never interrogated.

**Inspect.** A deeper view: every technology's parameters, a hex view of the memory with each page or
block labelled, the raw NDEF bytes, and an ISO-DEP console that sends only the APDUs you type.

**Write.** Compose one or more records (text, URL, URI, phone, email, SMS, geo, Wi-Fi, contact, MIME,
external, Android application record, or raw payload), preview the exact size against the tag's
capacity, confirm, then hold a tag. Every write is read back and compared byte for byte; success is
reported only when the bytes on the tag match what was sent. You can also erase a tag's message or
format a blank tag, each behind an explicit confirmation.

**Copy.** Two honest kinds of copy, never a false promise of a "perfect clone":

- The NDEF message of a tag can be copied to another writable tag, with the same verification as any
  write.
- The raw data pages of a Type 2 tag (NTAG, Ultralight) can be copied to a blank tag of the same
  kind, read back and compared. Before it runs, Tessera lists what will not travel: the serial number,
  the lock and capability pages and any configuration or password pages (these belong to each physical
  tag and are never overwritten, so a copy cannot change a tag's identity or lock it), and any page it
  could not read. After it runs, it reports exactly how many pages were written and verified.

**Unlock your own protected memory.** If pages are protected by a password you set (NTAG, Ultralight
EV1) or a sector is locked with a key you own (MIFARE Classic), you can enter it in the inspector to
read that memory, and then copy it. The password or key is used once for that read and is never
stored. Tessera never guesses, brute-forces or cracks a password or key, and never rewrites a UID.

**History.** Each scan can be kept on the phone. By default only a summary is stored (time, kind of
tag, technologies, sizes, kinds of record). Identifiers and full contents are kept only if you turn
those on, and are then encrypted. Turn both on to keep everything a scan read, so you can reopen or
copy it later.

## What it cannot do, and why

A phone cannot make a "perfect copy" of every card, and Tessera does not pretend otherwise:

- A tag's UID is fixed in the chip at manufacture and is read only. Two copies hold the same data but
  keep different serial numbers.
- Secure smartcards (many access badges, transit passes, payment and identity cards, often ISO-DEP /
  Type 4 / NFC-B) keep their data behind authentication, in a chip built never to reveal its keys.
  There is nothing to copy without those keys, and recovering them is out of scope by design.

So Tessera copies the data that is readable and reproducible, and is clear about the rest.

## Privacy

- No internet permission. Android cannot open a network connection for an app that does not hold it,
  so nothing can leave the phone through Tessera.
- No account, no analytics, no advertising, no crash reporting, no telemetry. The build checks every
  dependency against a list of tracking, advertising and network SDKs and fails if one appears.
- The only permission is `android.permission.NFC`.
- Everything stored stays in the app's private storage, is excluded from backups, and history
  identifiers and contents are encrypted with a key kept in the Android Keystore.

The full detail is in [PRIVACY.md](PRIVACY.md), and the same text is shown inside the app under
Settings, Privacy. The in-app Privacy screen reads the permissions and the dependency list from the
running build, not from a fixed description.

## Build

Requirements: JDK 17 and the Android SDK (compile and target API 37, minimum API 26). The Gradle
wrapper fetches the right Gradle version.

```
# Debug APK
./gradlew assembleDebug

# Release APK, signed with the debug key so it can be installed for testing
./gradlew assembleRelease -Ptessera.signWithDebugKey
```

The APKs are written to `app/build/outputs/apk/`. Install over adb with:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build is strict: Kotlin compiles with all warnings as errors, and Android lint fails on any
warning. It also runs a dependency audit and a manifest permission check on every build; both must
pass for an APK to be produced.

## Architecture

A multi-module Kotlin project following clean architecture and MVVM.

- `core:model` pure data types, no Android dependency.
- `core:common` small shared helpers (hex, dispatchers, clock).
- `core:protocol` NDEF and tag protocol encoding and decoding, unit tested.
- `core:nfc` the Android NFC layer: reader mode, the tag reader, the writer with verification, the
  MIFARE Classic reader, device capabilities. All radio I/O runs off the main thread behind one lock.
- `core:database` the encrypted Room history. `core:datastore` the settings.
- `core:domain` repository interfaces and use cases, unit tested.
- `core:ui` the design system (theme, components, icons). `core:navigation` the type-safe routes.
- `feature:*` one module per screen (dashboard, reader, writer, inspector, history, settings).
- `app` the application, the single activity, dependency injection (Hilt) and the privacy repository.

State is exposed as `StateFlow`; tags arrive as a stream of events; nothing is written to a tag unless
the owner has armed an operation, and an armed operation is consumed by the next tag or expires.

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

Tessera NFC takes its visual cues from the Seca suite (the white background and the single tilted
gradient glyph) but is not part of it: it has its own name and its own violet palette. The Material
icon paths are from Google's Material Symbols, under Apache 2.0; see [NOTICE](NOTICE).
