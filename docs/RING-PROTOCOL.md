# R04 ring protocol

Facts from [colmi_r02_client](https://github.com/tahnok/colmi_r02_client), [colmi-docs](https://github.com/Puxtril/colmi-docs) and [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), which studied sister rings. The code here is our own.

Main service `6e40fff0`: 16-byte packets, command first, checksum last (sum of the first 15 bytes).

| Request | Meaning | On the R04 |
|---|---|---|
| `03` | Battery | Works |
| `43` day `0F 00 5F 01` | Steps, calories and distance per quarter hour, `day` days ago | Works for today |
| `69 01 01`, `6A 01` | Start and stop a heart rate measurement | Works |
| `15` + local midnight (4 bytes) | Heart rate history, usually every 5 minutes | To be tested |
| `37` | Today's stress, every 30 minutes | To be tested |
| `39` + day (4 bytes) | HRV, every 30 minutes | To be tested |
| `73 0C` (sent by the ring) | Battery changed | Seen |
| `73 12` (sent by the ring) | Live steps | To be tested |

Second service `de5bf728`: longer answers, joined until the stated length arrives.

| Request | Meaning | On the R04 |
|---|---|---|
| `BC 2A 01 00 FF 00 FF` | Blood oxygen per hour, for several days | To be tested |
| `BC 27 01 00 FF 00 FF` | Sleep, with stages | To be tested |

On some sister rings the second service can also carry firmware updates. The app can only ever send it the two requests above: `RingProtocol.isAllowed` checks every message.
