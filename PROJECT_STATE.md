# Project state

Updated 23 Dec 2026.

## Where it came from

The 1.0 source is on the home laptop (`~/Documents/Wearables Hub`), which was offline. This repository was rebuilt from the 1.0 APK, so names match but comments and tests are new. A half-built Tailscale bridge on the laptop is replaced by this one: compare before merging anything from there.

## State

| Part | State |
|---|---|
| Ring: battery, steps, heart rate | Worked on the real ring in 1.0 |
| Band capture | Worked on the real band in 1.0 |
| Band readings | In the app since 1.3.0, listen-only. Stress, HRV, breathing and sleep still need comparing with FitPro |
| History | On-phone SQLite since 1.4.0, with charts and CSV export. Since 1.5.0 it also keeps the band's live readings once a minute and the ring's own history |
| Ring history | New in 1.5.0 from published notes on sister rings (`docs/RING-PROTOCOL.md`). Every request was answered by the real R04 on 23 Dec 2026 |
| Look | Redesigned in 1.5.0: Today dial, History and Devices pages; colours and type in `Theme.kt`. Checked from the pictures `ScreensTest` draws; installed on the POCO X7, where the owner has yet to give his view |
| Bridge | Its own app since 1.2.0. Unit tested; relay live on a temporary cloud Supabase project. The two separate 1.3.0 apps worked together on the POCO X7 on 23 Dec |

## Next

1. Compare the ring's saved times with the phone's after a time zone change.
2. Compare the band readings with FitPro, using the FitPro screens of 23 Dec; name the band's mood, fatigue and vitality scores.
3. In January: move the relay to the home server (the owner wants all databases there), let `Relay.parse` accept its address, then delete the cloud project.
4. In January: copy the history to the home server (agreed 23 Dec; on the phone until then).
5. Workouts with GPS, goals, reminders, heart rate alerts and a weight log.
