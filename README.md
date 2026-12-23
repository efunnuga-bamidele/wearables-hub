# Wearables Hub

One private Android app for an R04 smart ring (QRing) and an ACTIV FIT band (FitPro), with an optional bridge that lets Claude help test it from a chat.

**Not a medical device.**

## What it does

- **Ring:** battery, today's steps and distance, live heart rate
- **Band:** battery, and a listen-only capture of its messages
- **Claude bridge:** off until you start a session, and closed again within 30 minutes

## Privacy and safety

- It can send the ring only four fixed requests, and it sends the band nothing. It never opens either device's firmware update service.
- Readings leave the phone only if you share the log or have a bridge session open.
- Bridge messages are encrypted on the phone. The relay stores only scrambled text and deletes it when the session ends.
- Adding a file or updating the app needs your approval on the phone each time. Files are never changed, overwritten or deleted.

More in [docs/BRIDGE.md](docs/BRIDGE.md) and [docs/BAND-PROTOCOL.md](docs/BAND-PROTOCOL.md). Current state: [PROJECT_STATE.md](PROJECT_STATE.md).

## Install

Download `wearables-hub.apk` from [Releases](../../releases). Version 1.0 was signed with a different key, so uninstall it first. Later versions install over each other.

## Build

`./gradlew :app:testDebugUnitTest :app:assembleDebug` (JDK 17). GitHub Actions does the same on every push, and publishes a release when `versionName` changes on `main`.
