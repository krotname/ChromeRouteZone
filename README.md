# SplitTimeZone for Android

[Download CLI 1.1.0](https://github.com/krotname/SplitTimeZone/releases/tag/cli-v1.1.0) · [CLI usage](portable/README.md) · [Experimental clients and validation (RU)](docs/platforms.ru.md)

**English** · [Русский](README.ru.md) · [Roadmap (RU)](ROADMAP.ru.md) · [Download APK](https://github.com/krotname/SplitTimeZone/releases/download/v2.1.1/SplitTimeZone-2.1.1.apk) · [Release notes](https://github.com/krotname/SplitTimeZone/releases/latest)

SplitTimeZone gives selected Chrome tabs the time zone of your home proxy exit. The Android clock and other domains keep the device time zone. It runs on the phone and needs no USB connection or desktop companion.

**2.1.1** limits pending work when Chrome restores tabs. A retry now shows the failed operation. The current pause and the last scan appear separately. Test domain rules offline or preview your list as a v1 profile for exit A. Select and copy the preview only if you want to use it elsewhere. Updating never creates an active profile automatically. Android still verifies one exit. A page can read time before the assignment.

[Distribution and privacy checks (RU)](docs/channels.ru.md)

![Two tabs at the same instant, one using Android time and one using the exit time](docs/splittimezone.svg)

**Check status** shows the last exit zone, Android time zone and scan counts. It never starts a background refresh. Use **Appearance** and **Language** to override the system defaults for this app. The domain field keeps unfinished edits when you rotate or resize the window. Only confirmed settings affect the worker.

## Before installing

Use the primary Android user on Android 14 or later, stable Google Chrome with its local debugging socket and home Wi-Fi on `wlan0` with an IPv4 gateway. Choose **Wireless debugging** for use without root or **Root** for an existing Magisk or KernelSU installation. Both give sensitive debugging access. Only enable them on a trusted device and network.

Your router must already send the listed domains and the exit checks through the same exit. SplitTimeZone does not configure a VPN, route traffic, change WebRTC or modify Android's time settings. One exit is supported at a time.

## Get started

1. Download the signed APK from [GitHub Releases](https://github.com/krotname/SplitTimeZone/releases/latest). Check the published SHA-256 before installing.
2. Join your home Wi-Fi. In Android Developer options, enable Wireless debugging. Keep the settings page and SplitTimeZone open side by side in split screen.
3. Tap **Pair this phone** in SplitTimeZone and **Pair device with pairing code** in Settings. Enter the pairing port and the six-digit code. The main settings page shows a different port for connections. Only fill in the optional connection port if discovery fails.
4. Enter the proxied hostnames, one per line. For example, `example.org` includes `www.example.org`. Tap **Use this Wi-Fi** and allow notifications to see the stop button.
5. Open Chrome and allow time for the first exit check. Reload a page if it cached the device zone. To inspect counters, use **Check status**. Opening SplitTimeZone backgrounds Chrome.

With root, grant SplitTimeZone access in Magisk or KernelSU, then turn on **Root (Magisk / KernelSU)** and enter your domains. Skip pairing. Confirm the startup prompt. Stop the active mode before switching.

| Phone state | What happens |
| --- | --- |
| Home network, Chrome in front | Checks Chrome tabs and refreshes the exit approximately every 90 seconds after success |
| Chrome in the background or closed | Drops tab connections and stops polling |
| Another gateway or mobile data | Removes overrides and waits for a network event |
| Back at home | Resumes with Chrome in front if the service and its debugging connection are available |

Wireless mode runs a foreground service with a stop control. Android can turn off wireless debugging after a network change or reboot. If this happens, enable it again on trusted Wi-Fi and tap **Resume saved settings**. After a restart, start the service manually. You do not need a computer or Shizuku.

## What stays on the phone

The worker reads tab URLs locally to match hostnames. It checks the public exit through cleanip.io, ipinfo.io and ipwho.is. These services see the exit address. SplitTimeZone sends them no tab URLs. See [privacy, limitations and removal](docs/operation.md) before granting access.

[Build and test](CONTRIBUTING.md) · [Report a bug](https://github.com/krotname/SplitTimeZone/issues/new) · [Security](SECURITY.md) · [MIT license](LICENSE)
