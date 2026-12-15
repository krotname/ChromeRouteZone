# Operation and privacy

## Scope of access

RouteZone uses Magisk for owner-initiated configuration and startup. Android starts the Java worker as the shell user. Local debugging provides powerful access to Chrome. Review the source before granting access. Nothing listens on a network port. The worker verifies the peer UID on Chrome's Android local socket. It reads the page list, matches top-level hosts and requests a time zone override for selected tabs. It does not read cookies, form contents or page text.

The UI saves the domain list in private Android preferences. The worker keeps the home gateway IPv4 address and MAC address, rules and local counters under `/data/local/routezone`. It keeps active hostnames and the observed exit IP in memory. There is no analytics SDK. The optional administrator-managed binary policy adds local DNS-based decisions. It must come from a trusted source. The ordinary domain list uses no DNS for matching.

## Events and checks

Android process state notifications select the foreground Chrome UID. Kernel network events trigger local route checks. A saved gateway address and its neighbour entry must match on Wi-Fi. The fingerprint is a convenience check and can be duplicated. Do not rely on it for access control.

While active, the worker checks Chrome roughly every 900 ms. Exit discovery compares HTTPS responses from cleanip.io, ipinfo.io and ipwho.is. Ensure these hosts follow the same route as your selected domains. An initial result needs two agreeing addresses and a valid IANA zone. A short app switch at home can reuse the last verified result for the remainder of 90 seconds. After an address change a new result must be verified. Failed refreshes are retried while active. Stale results expire after five minutes.

Outside the home network or while Chrome is in the background the worker waits on events. The process and event readers remain resident. They may use CPU on state changes. There is no periodic polling in those states, scheduled alarm or wake lock.

## Limits

- A site can read the device zone during navigation before a match or the first IP check completes. Reload after verification if necessary.
- Some frozen or discarded tabs cannot accept debugging until activated. Shared Chrome renderer processes, private browsing and other debugging clients can affect individual overrides.
- Changing routers requires saving the home network again. Multi-exit rules, IPv6-only gateways and secondary user profiles are unsupported.
- If Chrome debugging or system event tools are unavailable, check device compatibility. No remote debugging port is required.

## Updating and removing

The startup file pins the installed APK digest. After an update, select **Resume saved settings** to authorize the new build. Use **Disable and remove startup** before uninstalling. This stops the worker and removes `/data/adb/service.d/routezone.sh`. Saved rules remain available if you re-enable it. For permanent removal also delete only the RouteZone directory described above using your device's root file manager. If the app was removed first, remove its startup file as well.
