# Changelog

## 1.6.0

- **Claude Bridge can show Claude the screen and let it tap and type, if you switch that on.** It is off until you turn on "Claude Bridge screen access" in the phone's Accessibility settings and choose the apps Claude may use.
- In each session Claude must ask once before it can look, and once more before it can tap, swipe, type, press back or home, or open an allowed app. Both end with the session.
- It works only while an allowed app is in front. It never works in Settings, permission prompts, app installs, the Play Store or Claude Bridge itself, and it never types into a password box. Android blacks out protected screens such as banking apps.
- Not tried on a real phone yet.
- **Fix: "Not found in this phone's paired Bluetooth devices".** Wearables Hub now also finds the ring or band when another app is connected to it, or at the address it last connected at, so it no longer depends on the phone's paired list.

## 1.5.1

- **Fix: the band's battery level was wrong.** The app showed 90% from the standard Bluetooth battery service while the band was really at 76%. It now shows the level the band reports to FitPro, which arrives when FitPro syncs, and shows no level until then.

## 1.5.0

- **New look.** Three pages you swipe between: Today, History and Devices. One typeface (Barlow) and one colour system throughout: blue always means the band and amber always means the ring.
- **Today** opens on a 24-hour dial: heart rate drawn around the clock, sleep along the rim, a marker at the present time and your latest heart rate in the middle, beating in time while it is live. Below it are steps, sleep, blood oxygen, stress, HRV and breathing, each with the time and device it came from and a small line of the day so far.
- **Motion that shows what changed:** numbers count to their new value, charts draw themselves in, and the page marker follows your finger.
- **More data from the ring.** The app now asks the ring for what it saved by itself: steps for the last week, heart rate through the day, stress, HRV, blood oxygen and sleep, and it listens for the ring's own battery and step updates. It reads again every 10 minutes while connected. These requests are untested on the R04 until the first run on a real ring; one the ring doesn't know is only noted in the log.
- **The safety gate is wider, and still closed to everything else.** The ring could be sent four requests before. It can now also be sent the requests above, which only ask for readings. Settings, the clock, resets and firmware updates are still refused, and the tests try them.
- **Three more band readings:** fatigue and the daily vitality index, both matched against FitPro on 23 Dec, and mood, which fits but is still marked unconfirmed.
- **More data from the band without FitPro.** The band's live readings are saved once a minute, so history builds while the app is connected.
- History keeps the ring's and the band's sleep and daily ranges apart. Readings saved by 1.4.0 are kept.

## 1.4.0

- Saved history, kept privately on the phone
- Day, week and month charts, with ring and band steps side by side
- Export everything to a CSV file, or delete it

## 1.3.0

- Band readings: heart rate, blood oxygen, steps, distance, sleep, stress, HRV and breathing
- Day charts for the band, for the days FitPro has just synced
- The band starts listening as soon as it connects, so there's no Start capture button

## 1.2.1

- Every build now uses the same signing key, so updates install over each other from this version on

## 1.2.0

- Claude Bridge is now its own app, and Wearables Hub has no internet access again

## 1.1.0

- Claude bridge: approved, encrypted, time-limited sessions with no computer needed
- Ring and band connections keep going while the app is in the background during a session
- Status bar icons are now readable

## 1.0

- First test build: ring battery, steps and heart rate; band battery and capture
