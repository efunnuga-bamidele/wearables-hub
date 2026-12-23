# ACTIV FIT band protocol

Worked out from messages the band sent to its own app (FitPro) while Wearables Hub listened. Wearables Hub has never sent the band anything.

- Service `4cdabaa0-2cea-c0c1-b38d-a0481ae60a97`: `4cdabaa1` write without response, `4cdabaa2` notify

## Packet

| Bytes | Meaning |
|---|---|
| 0 | `BA` |
| 1 | `21` sent by the band itself, `31` answer (last part), `71` answer with more parts to come |
| 2-3 | Payload length |
| 4-5 | CRC-16 of the payload: polynomial 0x1021, start 0xFFFF, not reflected |
| 6-7 | Sequence number; parts of one answer share it |
| 8... | Payload: command, `00`, key, data length (2 bytes), data |

Numbers are big-endian. Join the data of all parts with the same sequence number **before** splitting it into records, because a record can be cut in half. A date is year-2000, month, day.

## Command `0A`: health data

| Key | Data | Confidence |
|---|---|---|
| `A4` | date, h, m, s, heart rate: one record every 10 minutes | High |
| `AF` | date, h, m, s, blood oxygen % | High |
| `AC` | steps (int32), calories (float32), km (float32): today so far | High |
| `A3` | date, then running step totals per hour (int32 x 24), then day totals | High for the steps |
| `A2` | date sleep began, then stage, h, m. Stage 1 and 2 are probably light and deep, 0 is awake; `FE` ends the list | Good; which is light and which is deep needs checking |
| `C5` | date, h, m, s, HRV, breathing rate | Good |
| `BD` | date, h, m, s, stress | Good |
| `C6` | date, h, m, s, fatigue | High: 15 at 08:35 matched FitPro on 23 Dec 2026 |
| `C9` | date, h, m, s, mood; 0 while moving. Recorded at the same moments as `C5` | Probable: the range and timing fit FitPro's Mood, no exact match yet |
| `C8` | date, vitality index (PAI): one score per finished day | High: 90 matched FitPro on 23 Dec 2026 |
| `C7` | date, one score per day | Unknown |
| `AB` | Live heart rate, `00`, date, h, m, s | High |
| `B2` | Live blood oxygen, date, h, m, s | High |
| `BE` | Live breathing rate, HRV, date, h, m, s | Good |
| `BC` | Live stress, date, h, m, s | Good |
| `BF` | Live mood, date, h, m, s | Probable, as `C9` |

"Good" means the values and pattern fit, and still need comparing with the FitPro screens.

The band keeps time in the phone's time zone as FitPro last set it, so readings taken before a journey keep their old local time.

## Command `04`: the band itself

| Key | Data | Confidence |
|---|---|---|
| `41` | battery %, then one byte that was 0 | High: 76 matched FitPro on 23 Dec 2026. The standard Bluetooth battery service said 90 at the same time, so the app ignores it |
