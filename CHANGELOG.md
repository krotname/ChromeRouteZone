# Changelog

## 2.2.0 · 2026-12-17

- Android now has four compact views with accessible icons. Home shows the device clock and the last known exit. Reports and the profile preview have page controls.
- Refresh root status on return and show an unavailable status when the permission check fails. Wireless debugging reports changes to the open screen without polling.
- Keep the active mode until the service is stopped. Confirm removal of root startup separately.
- The experimental browser panel (0.3.0) separates reading, import review and simulation. Browse changes in pages. No additional permissions in the distributed extension.
- Added isolated browser integration tests. See [test scope](docs/platforms.ru.md).

## 2.1.1 · 2026-12-17

- Limit the fast queue to 12 pending tasks and the background queue to three. On overload, rescan deferred tabs against their latest address.
- Clear obsolete retries when a route or page changes. Show the failing operation and a short code without recording page addresses or protocol messages.
- Add an Android stress test for a 512-tab burst, 5,120 routing decisions, stale exit data, retries and disconnects.

## 2.1.0 · 2026-12-17

- Separate the current Android service state from the last Chrome scan. Invalidate results on network changes and expiry.
- Test suffix rules offline and preview a profile for exit A without importing settings.
- Keep Android on one verified exit. Model multiple exits in the portable tools.
- CLI 1.1.0 adds the local migrate command and tests upgrades from 1.0.0.
- Diagnostic prototypes 0.2.0 include Safari packaging and decline tabs with unknown private browsing state.

## 2.0.1 · 2026-12-16

- Fix a startup crash on Samsung Galaxy Z Fold7 when Android sets up the system bars.
- Identify both Magisk and KernelSU in the root option.

## 2.0.0 · 2026-12-16

- Choose Wireless debugging for a local connection without root. Magisk remains available as a separate mode.
- Pair on the phone and save a list of domains. Stop the foreground service from the notification or the app.
- SplitTimeZone has a new Android package ID. This is a separate installation. Disable any previous worker before setting it up. Saved settings are not imported.

## 1.1.0 · 2026-12-15

- Switch language and appearance inside the app. Use the two-column layout on wide windows.
- Keep the domain draft, selection and status across window changes.
- See the device and last exit time zones, tab checks and exit checks on demand.
- Keep a single command in flight, report timeouts and verify service state after changes.

## 1.0.0 · 2026-12-15

- Apply the verified exit time zone to a list of Chrome domains and their subdomains.
- Pause tab and exit polling outside the home network or when Chrome leaves the foreground.
- Restore operation automatically at home and keep Android time unchanged.
- Configure in English or Russian, inspect status and disable startup on the phone.
