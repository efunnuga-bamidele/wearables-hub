# R04 ring protocol

Facts from [colmi_r02_client](https://github.com/tahnok/colmi_r02_client), [colmi-docs](https://github.com/Puxtril/colmi-docs) and [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), which studied sister rings. The code here is our own.

Main service `6e40fff0`: 16-byte packets, command first, checksum last (sum of the first 15 bytes).

| Request | Meaning | On the R04 |
|---|---|---|
| `03` | Battery | Works |
| `43` day `0F 00 5F 01` | Steps, calories and distance per quarter hour, `day` days ago | Works, for today and earlier days |
| `69 01 01`, `6A 01` | Start and stop a heart rate measurement | Works |
| `69 03 01`, `6A 03` | Start and stop a blood oxygen measurement | To be tested |
| `15` + local midnight (4 bytes) | Heart rate history, usually every 5 minutes | Works (23 Dec 2026) |
| `37` | Today's stress, every 30 minutes | Works (23 Dec 2026) |
| `39` + day (4 bytes) | HRV, every 30 minutes | Works (23 Dec 2026) |
| `73 0C` (sent by the ring) | Battery changed | Seen |
| `73 12` (sent by the ring) | Live steps | Not seen yet |

Second service `de5bf728`: longer answers, joined until the stated length arrives.

| Request | Meaning | On the R04 |
|---|---|---|
| `BC 2A 01 00 FF 00 FF` | Blood oxygen per hour, for several days | Works (23 Dec 2026) |
| `BC 27 01 00 FF 00 FF` | Sleep, with stages | Works (23 Dec 2026) |

On some sister rings the second service can also carry firmware updates. The app can only ever send it the two requests above: `RingProtocol.isAllowed` checks every message.

On the R04, heart rate is kept every 30 minutes in 5-minute slots, HRV every hour in 30-minute slots, and the first HRV packet names its day (days ago) in byte 2. The app never sets the ring's clock, so its times are whatever its own app last set.
