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
| History | On-phone SQLite since 1.4.0, with charts and CSV export |
| Bridge | Its own app since 1.2.0. Unit tested; relay live on a temporary cloud Supabase project. The combined 1.1.0 version worked on the POCO X7; the two separate apps have not been tried together yet |

## Next

1. Try the two separate apps together on the POCO X7.
2. Compare the band readings with FitPro.
3. In January: move the relay to the home server (the owner wants all databases there), let `Relay.parse` accept its address, then delete the cloud project.
4. In January: copy the history to the home server (agreed 23 Dec; on the phone until then).
5. Workouts with GPS, goals, reminders, heart rate alerts and a weight log.
