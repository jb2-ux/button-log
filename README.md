<p align="center"><img src="docs/images/icon.png" width="96" alt="Button Log icon"></p>

# Button Log

**A one-button shift clock for Android.** Press a Shelly BLU Button1 to clock in and out; your phone logs every press with the date and time, works out daily and per-shift totals, and shows how long you've been in (or on a break) in the status bar.

It was made because a workplace rota system couldn't be trusted, and a personal record of actual shift times was needed. No account, no cloud, no internet permission – the log stays on your phone until you export it.

![The ten skins](docs/images/skins.png)

## Features

- **Works anywhere.** The phone listens for the button directly over Bluetooth – no hub, gateway or Home Assistant needed.
- **One click in, two clicks out, hold to end the shift.** Breaks and overtime are tracked separately. On-screen IN / OUT / END SHIFT buttons do the same from the app.
- **Status-bar timer** showing time in for the current shift, or the length of the current break (Android 16 Live Updates).
- **Daily totals**, including shifts that run past midnight, and a sensible fix for forgetting to clock out.
- **Edit the record:** add a missed clocking, move one, or delete a mistake – everything recalculates.
- **Export** one clocking, a shift, a day or everything, as plain text for a message, a simple spreadsheet, or full-detail CSV.
- **Ten skins**, from green-phosphor terminal to high contrast.

## Requirements

- Android 12 or later (the status-bar timer chip needs Android 16; older versions show it in the notification instead).
- A [Shelly BLU Button1](https://www.shelly.com/) ([Amazon UK](https://amzn.eu/d/031oNwKR)) (or another button that sends **unencrypted BTHome v2** – untested).

## Install

1. Download the latest `ButtonLog-x.y.z.apk` from [Releases](../../releases) and open it on your phone.
2. Allow installs from your browser or file manager when asked. Play Protect may warn about an unknown app – choose **Install anyway**.
3. Open Button Log → **SYS** → **PAIR BUTTON**, allow *Nearby devices* and *Notifications*, then press your button.

Full instructions are in the **[manual](docs/MANUAL.md)**.

## Quick reference

<img src="docs/images/button.png" width="220" align="right" alt="Shelly BLU Button1 clipped to a lanyard badge holder">

| Press | Does |
|---|---|
| 1 click | **In** (one buzz) |
| 2 clicks | **Out** for a break (two buzzes) |
| Hold | **Out and end of shift** (long buzz) – removes the status-bar timer |

Clip the button to your lanyard or badge holder and it's always to hand.

<br clear="right">

## Building

No Gradle – one shell script. See [Building from source](docs/MANUAL.md#14-building-from-source).

```bash
ANDROID_HOME=~/Android/Sdk ./build.sh
```

## Made with Claude

Button Log was designed and built in conversation with [Claude](https://claude.ai), Anthropic's AI assistant – from the Bluetooth decoding and shift rules to the skins and this manual. The ideas, requirements and real-world testing are mine; Claude wrote the code.

## Licence

Code: [MIT](LICENSE). Bundled fonts (VT323, IBM Plex Mono, Orbitron): SIL Open Font License 1.1 – see [third_party/fonts](third_party/fonts).

Not affiliated with or endorsed by Shelly.
