# Project state

Updated 23 Dec 2026.

## Where it came from

The 1.0 source is on the home laptop (`~/Documents/Wearables Hub`), which was offline. This repository was rebuilt from the 1.0 APK, so names match but comments and tests are new. A half-built Tailscale bridge on the laptop is replaced by this one: compare before merging anything from there.

## State

| Part | State |
|---|---|
| Ring: battery, steps, heart rate | Worked on the real ring in 1.0 |
| Band capture | Worked on the real band in 1.0 |
| Band protocol | Mostly decoded (`docs/BAND-PROTOCOL.md`), not yet in the app |
| Bridge | Its own app since 1.2.0. Unit tested; relay live on a temporary cloud Supabase project. Not yet tried on a phone |

## Next

1. Try the bridge on the POCO X7.
2. Show the band's heart rate, steps, blood oxygen, sleep, stress, HRV and breathing in the app.
3. In January: move the relay to the home server (the owner wants all databases there), let `Relay.parse` accept its address, then delete the cloud project.
4. Saved history, charts and CSV export.
