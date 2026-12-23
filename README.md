# Wearables Hub

Two private Android apps:

- **Wearables Hub** (`app/`) for an R04 smart ring (QRing) and an ACTIV FIT band (FitPro). It has no internet access.
- **Claude Bridge** (`bridge/`), optional. It lets Claude help test Wearables Hub from a chat, only while you have a session open.

**Not a medical device.**

## What it does

- **Ring:** battery, today's steps and distance, live heart rate
- **Band:** battery, heart rate, blood oxygen, steps, sleep, stress, HRV and breathing, with history. It only listens, so FitPro has to sync for new readings to arrive
- **History:** day, week and month charts, CSV export, and a delete button
- **Claude bridge:** off until you start a session, and closed again within 30 minutes

## Privacy and safety

- It can send the ring only a fixed set of requests that ask for readings or start and stop a heart rate measurement (see `docs/RING-PROTOCOL.md`), and it sends the band nothing. It can't change settings, reset a device or update firmware: `RingProtocol.isAllowed` checks every message, and the tests try the forbidden ones.
- Wearables Hub has no internet permission. History is stored in the app's private storage, is never backed up, and is deleted if you uninstall the app. Readings leave the phone only if you export them, share the log or have a session open in Claude Bridge.
- The two apps talk through one door that Android opens only to apps signed with the same key.
- Bridge messages are encrypted on the phone. The relay stores only scrambled text and deletes it when the session ends.
- Adding a file or updating the app needs your approval on the phone each time. Files are never changed, overwritten or deleted.

More in [docs/BRIDGE.md](docs/BRIDGE.md) and [docs/BAND-PROTOCOL.md](docs/BAND-PROTOCOL.md). Current state: [PROJECT_STATE.md](PROJECT_STATE.md).

## Install

Download `wearables-hub.apk`, and `claude-bridge.apk` if you want it, from [Releases](../../releases). Versions before 1.2.1 used other signing keys, so uninstall those first. From 1.2.1, updates install over each other.

## Build

`./gradlew testDebugUnitTest assembleDebug` (JDK 17). GitHub Actions does the same on every push, and publishes a release when `wearhub.versionName` in `gradle.properties` changes on `main`.
