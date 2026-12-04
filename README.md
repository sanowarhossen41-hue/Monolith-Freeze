# Monolith Freeze ❄️

**Freeze any Android app — completely. No root. No Shizuku. No PC. No second app.**

Monolith Freeze is a lightweight, standalone, dark-minimalist app freezer. It uses Android's own
Wireless Debugging to stop apps dead — background services, notifications, wakeups, all of it —
while keeping your app data untouched. Unfreeze any time, and the app is back exactly as you
left it.

<p>
  <img alt="Android" src="https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-1.9-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Min SDK" src="https://img.shields.io/badge/minSdk-26-38BDF8">
  <img alt="License" src="https://img.shields.io/badge/License-GPL--3.0-blue">
  <img alt="No ads" src="https://img.shields.io/badge/Ads-None-34D399">
  <img alt="No tracking" src="https://img.shields.io/badge/Tracking-None-34D399">
</p>

## Why Freeze?

Some apps never really close. They sit in the background, waking up, syncing, draining battery,
pushing notifications you never asked for. Force-stopping them from Settings works — until they
restart themselves five minutes later.

Freezing is different. A frozen app is **disabled at the system level**: Android itself refuses
to run it. No background service, no broadcast receiver, no wakeup — nothing — until you choose
to unfreeze it. Your data stays exactly where it was.

## Features

- **True complete freeze, no root, no Shizuku** — built-in Wireless Debugging (ADB over TLS)
  runs `am force-stop` + `pm disable-user --user 0`. No companion app, no PC, no second phone.
- **Zero background drain** — no background services, no wakelocks, no scheduled jobs. Frozen
  states are enforced natively by Android's `PackageManager`, so the freezer itself costs
  nothing while it works.
- **1-tap Freeze List** — pin the apps you freeze often, then freeze or unfreeze the whole
  list in one tap.
- **Unfreeze & launch** — tap a frozen app to bring it back and open it immediately.
- **Core system guardrails** — critical system packages and your active launcher are protected
  from accidental disabling.
- **Pair once, done** — pairing is saved permanently (25-year RSA keypair). Next time, just
  turn on Wireless Debugging and open the app.

## Setup (no PC required, Android 11+)

1. Enable **Developer options** and turn on **Wireless debugging** (Wi-Fi required).
2. Open **Wireless debugging** and **Monolith Freeze** side-by-side in split-screen or pop-up
   view, so the pairing code stays visible.
3. Tap **Pair** in Monolith Freeze and enter the 5-digit pairing port and 6-digit pairing code
   from **Pair device with pairing code**.
4. That's it. On future sessions, simply turn on Wireless Debugging and open the app —
   it connects automatically.

## How to use it

| Action | What happens |
| --- | --- |
| Tap the **pin** on an app | Adds it to your Freeze List |
| **Freeze** (pinned apps) | Force-stops and disables every pinned app in one tap |
| Tap a **frozen app** | Unfreezes it and opens it right away |
| **Unfreeze All** | Re-enables every frozen app in your list |

## What freezing does — and doesn't do

- ✅ Stops the app completely: no services, notifications, or wakeups
- ✅ Keeps all app data, logins, and settings intact
- ✅ Fully reversible in one tap
- ❌ Does not uninstall the app or delete any data
- ❌ Does not work on protected system packages or your active launcher (guarded on purpose)

## Build from source

Requirements: JDK 17, Android SDK 34, Gradle 8.7+

```bash
gradle assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. A GitHub Actions workflow also builds the
APK automatically on every `v*` tag.

## Download

Grab the latest APK from the
[**Releases**](https://github.com/sanowarhossen41-hue/Monolith-Freeze/releases) page.
Sideload it, pair once, and start freezing.

## Credits

- Built-in ADB protocol powered by [libadb-android](https://github.com/MuntashirAkon/libadb-android)
  and [Conscrypt](https://github.com/google/conscrypt).

## License

Licensed under the [GNU General Public License v3.0](LICENSE). Free as in freedom — use it,
study it, share it, improve it.
