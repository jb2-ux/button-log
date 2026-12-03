# Button Log – User Manual

Version 1.1.0

1. [What it does](#1-what-it-does)
2. [Before you start](#2-before-you-start)
3. [Installing](#3-installing)
4. [First-time setup](#4-first-time-setup)
5. [Clocking in and out](#5-clocking-in-and-out)
6. [The status bar](#6-the-status-bar)
7. [Shifts, overtime and midnight](#7-shifts-overtime-and-midnight)
8. [The screens](#8-the-screens)
9. [Correcting the log](#9-correcting-the-log)
10. [Exporting](#10-exporting)
11. [Skins](#11-skins)
12. [Your data](#12-your-data)
13. [Troubleshooting](#13-troubleshooting)
14. [Building from source](#14-building-from-source)

---

## 1. What it does

Button Log turns a small Bluetooth button into a time clock. Each press is heard by your phone, stamped with the date and time, and recorded as **in** or **out**. The app keeps a running total for each day and each shift, shows the current shift time in the status bar, and lets you export the record whenever you need to check it against a rota or a payslip.

Everything happens on the phone. The button doesn't pair or connect – it simply broadcasts a short Bluetooth message when pressed, and Button Log listens for it.

## 2. Before you start

**You need**

- An Android phone running Android 12 or later.
- A Shelly BLU Button1.

**Check the button**

- **Encryption must be off.** It is off out of the box. If you have turned it on in a Shelly app, turn it off again or Button Log can't read the presses.
- **To stop the button beeping**, install *Shelly BLE Debug* from the Play Store, find the button, tap **Connect** and hold the button for about 10 seconds when asked. Apply any firmware update it offers, then tap **Mute**. If presses stop registering afterwards, re-pair the button in Button Log (SYS → RE-PAIR BUTTON).

You do **not** need a Shelly gateway, the Shelly Smart Control app, or Home Assistant.

## 3. Installing

Button Log isn't on the Play Store, so it's installed from the APK file.

1. Download the APK from the project's Releases page.
2. Open it. Android will ask you to allow installs from the app you used to open it (your browser or Files) – allow it.
3. Play Protect may say the app is unknown. Choose **More details → Install anyway**.

**Updating:** open the newer APK and install it over the top. Your log is kept. Don't uninstall first – uninstalling deletes the log (see [Your data](#12-your-data)).

## 4. First-time setup

1. Open Button Log and go to the **SYS** tab.
2. Tap **PAIR BUTTON**. Allow **Nearby devices** (Button Log does not use your location) and **Notifications**.
3. Press the Shelly button once. The phone gives a double buzz and SYS shows the button's address and battery level. Logging starts straight away.
4. Tap **ALLOW RUNNING IN BACKGROUND** and accept. Without this, Android may stop the app listening while the screen is off.
5. On Android 16, if **ALLOW TOP-BAR DISPLAY** appears, tap it and switch the option on so the timer shows in the status bar.

From now on a small permanent notification shows Button Log is listening. It restarts by itself after the phone reboots.

## 5. Clocking in and out

| Press | Records | Buzz |
|---|---|---|
| **1 click** | **In** | one short |
| **2 clicks** | **Out** – a break | two short |
| **Hold** (long press) | **Out** and **end of shift** | one long |

The buzz confirms the press registered without looking at the phone. You can turn it off in SYS.

**From the app** – the STAT tab has **IN**, **OUT** and **END SHIFT** buttons beside the status panel. Tapping them does exactly the same as a single click, double click and hold, including the buzz and the status-bar timer. They're useful if the button's battery is flat or it's out of reach. These taps are logged as `app in`, `app out` and `app end shift` so they can be told apart from button presses; they count exactly the same. The button for your current state is shown filled in.

**What repeated presses do**

- Clicking once when you're already in is logged but changes nothing – your original start time stands.
- Double-clicking when you're already out is logged but changes nothing.
- Holding when you're already out still marks the end of the shift (useful if you went on a break and never came back).
- Triple clicks and other press types are logged for reference but don't change your state.

You start **out**. Nothing counts until your first single click.

## 6. The status bar

While a shift is running, Button Log shows a timer in the status bar, in hours and minutes:

- **In** – the total time in for the current shift, breaks excluded.
- **Out (after a double click)** – how long this break has lasted. It's the length of *this* break only, not a total.
- **After a hold** – the timer disappears. Your shift is over and there's nothing to watch.

The timer ticks over exactly a minute after each change, not on the clock's minute, so 0:01 appears 60 seconds after you press.

On Android 16 the time appears as a chip next to the clock (a Live Update). On older versions, or if Live Updates are switched off for the app, it shows as an IN/OUT icon with the time in the notification.

## 7. Shifts, overtime and midnight

### Shifts

A shift runs from your first click in until you **hold** the button. Any number of breaks (double clicks) can sit inside it.

If you clock in again later the same day after ending a shift, that's a new shift – shown as **Shift 2 (overtime)** – and its status-bar timer starts from 0:00. The day total still includes everything.

### Which day time counts towards

Time always counts towards the day the session **started**. A shift that starts at 20:00 on Friday and finishes at 00:40 on Saturday is all Friday's.

### Forgetting to clock out

If you're still marked in when the clock reaches 00:00, Button Log assumes you forgot:

- It records an **auto-out (midnight)** line, stamped 23:59:59.
- The time up to midnight goes onto that day's total.
- You're set to out and the status-bar timer is removed.

**If you really were still working**, just finish as normal – double click or hold whenever you leave. As long as that's your next in/out press and it comes before the *following* midnight, Button Log undoes the auto-out: the midnight line changes to *midnight (still in)*, and all the time after midnight is added to the previous day's total.

**If you'd simply forgotten**, your next press will be a single click to start a new day. The auto-out then stands and the new day starts from that click.

## 8. The screens

The app has four tabs.

### STAT – right now

- **Status:** IN or OUT, when it started, and a live timer for the current session or break.
- **IN / OUT / END SHIFT:** on-screen versions of the button presses (see [Clocking in and out](#5-clocking-in-and-out)).
- **Today:** a 00:00–24:00 strip showing when you were in, with a marker for now.
- **Totals:** shift total, today's total, first in, last out and number of sessions.
- A notice appears here after a midnight auto-out, as a reminder that it can still be undone.

### LOG – every press

All presses, newest first, grouped by day. OUT is highlighted, the session length appears after each clock-out, manual entries are shown in a different colour, and lines the app added itself (midnight cut-offs) are dimmed. Tap an entry to edit or export it; tap a day heading to export that day. **+ ADD CLOCKING** is at the top.

### DATA – history

This week's total (Monday to Sunday), then one row per day with first in, last out, the number of sessions, the total and a bar for comparison. Tap a day to export it.

### SYS – settings

Scanner on/off, pairing, the button's battery level, Live Update and background permissions, skin, vibration, **EXPORT ALL**, crash report (only if there has been one) and **CLEAR LOG**.

A footer along the bottom of every tab shows the button battery, whether the scanner is running, and the current state with its timer.

## 9. Correcting the log

**Adding a clocking** – LOG → **+ ADD CLOCKING**, choose *Clock in*, *Clock out (break)* or *End shift*, then the date and time. Times in the future aren't allowed.

**Changing or deleting one** – tap the entry in LOG and choose **Change time** or **Delete**. Deleting asks you to confirm.

After any change Button Log **replays every clocking from the beginning**, so daily totals, shift numbers, overtime, midnight cut-offs and the status bar all come out exactly as if the presses had happened at those times. Examples:

- Forgot to clock back in after lunch? Add *Clock in* at the right time – the afternoon is counted.
- Accidentally clocked out at 01:30, which undid a midnight auto-out? Delete it – the auto-out comes back and that night's total stops at midnight.

Manual entries are labelled `manual in`, `manual out` and `manual end shift` in the log and in exports, so they can always be told apart from real presses.

Midnight auto-out lines can't be edited directly – change the clockings around them and they update.

If you edit while clocked in, the current session is recalculated too, so the status-bar time may jump.

## 10. Exporting

### What to export

| To export | Do this |
|---|---|
| One clocking | LOG → tap it → *Export this clocking* |
| One shift | LOG → tap any entry in it → *Export this shift* |
| One day | LOG → tap the day heading, or DATA → tap the day, or tap an entry → *Export this day* |
| Everything | SYS → **EXPORT ALL** |

### Formats

**Text** – for pasting into a message or email:

```
Shift – Tue 17 Nov 2026

Tue 17 Nov 2026
  08:58  In
  12:30  Out
  13:00  In
  17:02  Out (shift end)

Total in: 7h 34m
```

**Simple spreadsheet** – a CSV with `Date, Time, In/Out` columns. Dates are written as `17/11/2026` so Excel and Google Sheets read them as dates.

**Full detail** – the complete CSV for that selection, with every column (see [Your data](#12-your-data)). *Everything* in full detail sends both files.

### What's included

The text and simple formats list only real changes – **In**, **Out**, **Out (shift end)** and **Out (auto, midnight)**. Repeated presses are left out. Shift and day exports end with the total time in; *everything* doesn't, as it spans many days. A shift past midnight is exported with the day it started.

## 11. Skins

SYS → **SKIN** opens the picker – each option is drawn in its own colours. The change applies immediately.

| Skin | Look |
|---|---|
| Pip Terminal | Green phosphor CRT, scanlines and glow (default) |
| Amber Terminal | The same in vintage amber |
| Daylight | Clean white and blue, easy to read outdoors |
| Midnight | Modern dark mode in navy |
| AMOLED Black | True black, kind to OLED screens and batteries |
| Nordic | Frosty blue-greys |
| Forest | Dark moss with warm orange |
| Paper | Serif ink on cream, like a paper timesheet |
| Synthwave | Neon pink and cyan with glow |
| High Contrast | Yellow on black with thick borders |

Every skin keeps a separate colour for OUT so state is clear at a glance. The log always uses a fixed-width font so its columns line up. The app icon and status-bar display don't change with the skin.

## 12. Your data

**Where it lives** – in the app's private storage on your phone. Button Log has no internet permission and sends nothing anywhere unless you export it.

**It isn't backed up.** Android's automatic backup is turned off for the app, and **uninstalling deletes the log**. Export regularly (*Everything → Full detail*) and keep the files somewhere safe.

**button_log.csv** – one row per press:

| Column | Meaning |
|---|---|
| `timestamp` | ISO 8601 with time zone, e.g. `2026-11-17T08:58:12Z` |
| `date`, `time` | Local date and time |
| `event` | `single`, `double`, `long`, `app in`, `app out`, `app end shift`, `manual in`, `manual out`, `manual end shift`, `auto-out (midnight)`, `midnight (still in)`, … |
| `state` | `in` or `out` after this press |
| `session` | On clock-outs: length of the session just ended (h:mm:ss) |
| `tally_date` | On clock-outs: the day that session counts towards |
| `day_total` | On clock-outs: that day's running total |
| `shift` | Shift number for the day (2+ = overtime) |
| `shift_total` | On clock-outs: running total for the shift |
| `battery_pct` | Button battery when pressed |

**daily_totals.csv** – one row per day: `date`, `total_in` (h:mm:ss), `total_minutes`, `sessions`.

**CLEAR LOG** (SYS) deletes both files and sets you to out. It asks first.

## 13. Troubleshooting

**Presses aren't registering**

- Check the SYS tab: the scanner should say RUNNING and Bluetooth must be on.
- Make sure **ALLOW RUNNING IN BACKGROUND** has been accepted (the button disappears once it has).
- If SYS says the button is sending encrypted data, turn encryption off in the Shelly app and re-pair.
- After a button firmware update, re-pair (SYS → RE-PAIR BUTTON).
- Range is roughly 10 m indoors. A phone in a pocket or bag is normally fine.

**Presses are missed when the screen is off** – some phones restrict Bluetooth scanning harder than others. Check the battery setting above, and in Android's app settings set Button Log's battery usage to *Unrestricted*.

**The status-bar time doesn't show** – on Android 16, tap **ALLOW TOP-BAR DISPLAY** in SYS if it's there, or enable Live Updates for Button Log in the app's notification settings. On older Android the time is in the notification instead.

**A press registered twice, or the wrong way** – fix it in LOG: tap the entry and delete or move it.

**The app won't open** – if the screen fails to open, the next launch switches back to the default skin and says so. If anything crashes, **SEND CRASH REPORT** appears in SYS; please include it when reporting a problem.

**"App not installed" when installing an older version** – Android won't install an older version over a newer one. Only update forwards.

**Battery** – the app scans continuously but the phone's Bluetooth chip filters out everything except BTHome messages, so drain should be modest. Keep an eye on it the first day.

## 14. Building from source

Button Log builds without Gradle or Android Studio, using a single script.

**With the Android SDK**

You need `platforms;android-36` and a recent `build-tools`, plus a JDK (17 or later).

```bash
ANDROID_HOME=~/Android/Sdk ./build.sh
```

**On Debian/Ubuntu without the SDK**

```bash
sudo apt install aapt zipalign apksigner dalvik-exchange openjdk-17-jdk-headless
ANDROID_JAR=/path/to/android-36/android.jar RES_JAR=/path/to/android-34/android.jar ./build.sh
```

The packaged `aapt` is old. If it fails to link resources against the API 36 jar, point `RES_JAR` at an API 34 `android.jar` as above (that's how the release was built); the code still compiles against API 36.

**Signing**

To sign with your own key:

```bash
KEYSTORE=/path/to/your.keystore KS_PASS=… KEY_ALIAS=… ./build.sh
```

With no `KEYSTORE` set, the script creates `local.keystore` for you. Whatever key you use, **keep it**: Android will only install an update over an existing install if it's signed with the same key. Keystores and APKs are excluded from git by `.gitignore`.

The APK is written to `build/ButtonLog.apk`.

**Layout**

| Path | Contents |
|---|---|
| `src/…/ScanService.java` | Bluetooth listener, notification and status-bar display |
| `src/…/BtHome.java` | BTHome v2 decoder |
| `src/…/TallyCore.java` | The in/out, shift and midnight rules (plain Java, testable off-device) |
| `src/…/Tally.java` | Stores state and totals; replays the log after edits |
| `src/…/Export.java` | Export scopes and formats |
| `src/…/MainActivity.java` | The four screens |
| `src/…/Ui.java`, `Skin.java` | Theming and the ten skins |
| `res/`, `assets/` | Icons and bundled fonts |
