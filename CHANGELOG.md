# Changelog

## 1.9.0

- **A picture of a real heart** replaces the love-heart symbol, in the dial, on the heart rate button and in History. It still beats in time with a live reading.
- **A background picture about heart health and exercise:** a heart, a heartbeat trace and people exercising, kept faint behind every page. Pictures are from Health Icons (public domain, CC0).

## 1.8.0

- **Measure blood oxygen with the ring on request,** beside heart rate on the Today page. It stops at the first reading and saves it. Untested on the R04 until its first run; the request comes from published notes on sister rings.
- The ring can now be sent two more requests, to start and stop that measurement. Everything else is still refused.

## 1.7.1

- The small lines on the tiles and the heart rate on the dial are evened out (20 and 10 minute averages), so readings saved every minute no longer draw as a jagged block. The saved readings are unchanged.
- Claude Bridge waits a moment after you approve screen access, so its own approval notice isn't in the first picture.

## 1.7.0

- **A richer look in both apps.** Icons throughout (Lucide, ISC licence), panels lit from above with a fine edge, and a colour for each kind of reading. Blue and amber still mean band and ring in the charts.
- **Today:** goal rings for steps and sleep, a glow on the heart rate dial with lowest, average and highest beneath it, and tiles that show the day so far and where the latest reading sits between the day's lowest and highest.
- **A daily step goal,** set on the Devices page (7,000 to begin with).
- **Calories from the ring,** shown with its steps.
- **Fix: the steps tile mixed devices.** Distance and calories now come from the same device as the step count.
- **Fix: a night and a later nap were joined into one long sleep.** The band's sleep is now split where you were awake for an hour or more.
- **Claude Bridge** has the same look, and keeps the phone listening during a session so it answers when it is in the background.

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
