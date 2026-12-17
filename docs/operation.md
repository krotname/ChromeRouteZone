# Operation and privacy

## Scope of access

The default mode uses Android Wireless debugging. Pairing grants broad shell-level debugging privileges on the phone. Review the code before granting access. The app creates its own RSA identity. Android Keystore holds the AES key that encrypts this identity in app-private storage. The TLS client uses the decrypted identity in memory. The pairing code is used once and is never saved to preferences. The client connects only to loopback. Android itself advertises and listens for authenticated debugging connections on Wi-Fi. Enable this only on trusted networks.

The foreground service uses Android network events, reads the Wi-Fi gateway neighbour entry and watches process state changes to detect stable Chrome. Local service discovery runs for up to 20 seconds when finding the connection port. Only an address of this device is accepted. The service uses the local Android debugging transport to reach Chrome's standard socket. The app exposes no debugging listener, shell prompt or exported service.

In root mode (Magisk or KernelSU) the owner authorizes configuration and a startup script. The Java worker runs as the shell user and checks the Chrome socket peer UID. In both modes the app reads the tab list locally, matches top-level hosts and requests a time zone override. It does not request cookies, form contents or page text.

Wireless mode saves settings and rules in private app storage. Root mode stores the home gateway IPv4 address and MAC address, rules and counters under `/data/local/splittimezone`. An optional administrator-managed binary policy in Magisk mode can make local DNS-based decisions. The ordinary domain list uses no DNS for matching. Active hosts and the exit IP are kept in memory. The app includes no analytics SDK.

## Events and checks

Android process state notifications select the foreground Chrome UID. Android or kernel network events trigger local route checks. A saved gateway address and its neighbour entry must match on Wi-Fi. The fingerprint is a convenience check and can be duplicated. Do not rely on it for access control.

While active, the worker checks Chrome roughly every 900 ms. Exit discovery compares HTTPS responses from cleanip.io, ipinfo.io and ipwho.is. Ensure these hosts follow the same route as your selected domains. An initial result needs two agreeing addresses and a valid IANA zone. A short app switch at home can reuse the last verified result for the remainder of 90 seconds. After an address change a new result must be verified. Failed refreshes are retried while active. Stale results expire after five minutes.

Outside the home network or while Chrome is in the background the worker waits on events. The process and event readers remain resident. They may use CPU on state changes. There is no periodic polling in those states, scheduled alarm or wake lock.

## Limits

- A site can read the device zone during navigation before a match or the first IP check completes. Reload after verification if necessary.
- Some frozen or discarded tabs cannot accept debugging until activated. Shared Chrome renderer processes, private browsing and other debugging clients can affect individual overrides.
- Changing routers requires saving the home network again. Multi-exit rules, IPv6-only gateways and secondary user profiles are unsupported.
- If Chrome debugging or system event tools are unavailable, check device compatibility. Wireless mode needs the Android debugging port. Neither mode exposes a Chrome port on the network.

## Updating and removing

In wireless mode, tap **Stop**, then forget SplitTimeZone in Android Wireless debugging. Disable wireless debugging if you no longer need it. Uninstalling removes private settings. After reboot or package replacement start the service manually.

In root mode, the startup file pins the installed APK digest. After an update, select **Home → Resume** to authorize the new build. Use **Stop** and confirm removal of automatic startup before uninstalling. This stops the worker and removes `/data/adb/service.d/splittimezone.sh`. Saved rules remain available if you re-enable it. For permanent removal also delete only the SplitTimeZone directory described above using your device's root file manager. If the app was removed first, remove its startup file as well.
