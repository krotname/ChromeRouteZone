# RouteZone for Android

**English** · [Русский](README.ru.md) · [Download APK](https://github.com/krotname/ChromeRouteZone/releases/latest/download/RouteZone-1.1.0.apk) · [Release notes](https://github.com/krotname/ChromeRouteZone/releases/latest)

RouteZone gives selected Chrome tabs the time zone of your home proxy exit. The Android clock and other domains keep the device time zone. It runs on the phone and needs no USB connection or desktop companion.

![Two tabs at the same instant, one using Android time and one using the exit time](docs/routezone.svg)

**Check status** shows the last exit zone, Android time zone and scan counts. It never starts a background refresh. Use **Appearance** and **Language** to override the system defaults for this app. The domain field keeps unfinished edits when you rotate or resize the window. Only confirmed settings affect the worker.

## Before installing

You need **Magisk**, the primary Android user, stable Google Chrome, an available local Chrome debugging socket and an IPv4 home network on `wlan0`. The APK targets Android 14 and later. Hardware testing covered a Pixel 6 Pro on Android 17. Standard unrooted phones are unsupported.

Your router must already send the listed domains and the exit checks through the same exit. RouteZone does not configure a VPN, route traffic, change WebRTC or modify Android's time settings. One exit is supported at a time.

## Get started

1. Download the signed APK from [GitHub Releases](https://github.com/krotname/ChromeRouteZone/releases/latest). Check the published SHA-256 before installing.
2. Connect to your trusted home Wi-Fi. Open RouteZone and enter your proxied hostnames, one per line. For example, `example.org` also includes `www.example.org`.
3. Tap **Use this Wi-Fi**. Read the prompt and authorize the Magisk action. It saves the gateway fingerprint and starts the worker.
4. Open Chrome. Allow time for the initial IP check. Refresh a page if it read the time zone before verification finished. Use **Check status** in RouteZone to see why it is paused. Opening RouteZone backgrounds Chrome.

| Phone state | What happens |
| --- | --- |
| Home network, Chrome in front | Checks Chrome tabs and refreshes the exit approximately every 90 seconds after success |
| Chrome in the background or closed | Drops tab connections and stops polling |
| Another gateway or mobile data | Removes overrides and waits for a network event |
| Back at home | Resumes automatically when Chrome is in front |

## What stays on the phone

The worker reads tab URLs locally to match hostnames. It checks the public exit through cleanip.io, ipinfo.io and ipwho.is. These services see the exit address. RouteZone sends them no tab URLs. See [privacy, limitations and removal](docs/operation.md) before granting access.

[Build and test](CONTRIBUTING.md) · [Report a bug](https://github.com/krotname/ChromeRouteZone/issues/new) · [Security](SECURITY.md) · [MIT license](LICENSE)
