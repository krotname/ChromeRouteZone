# SplitTimeZone roadmap

**English** · [Русский](ROADMAP.ru.md) · [Related projects](#related-projects) · [Setup](README.md) · [Releases](https://github.com/krotname/SplitTimeZone/releases)

**Two tabs, one instant.** Open two calendars that use browser time. The selected site should show local time at the proxy exit. The other tab should keep Android time. When the exit changes, the first tab should follow it without a restart.

A useful regression test is the start of daylight saving time in New York on 8 March 2026. In this example the phone uses `Europe/Berlin` and the exit uses `America/New_York`.

| Instant (UTC) | Selected tab | Direct tab | Android |
| --- | --- | --- | --- |
| 06:59 | 01:59 | 07:59 | 07:59 |
| 07:00 | 03:00 | 08:00 | 08:00 |

Only the selected calendar skips an hour. Test both instants with a fresh `Intl.DateTimeFormat` and check the zone ID and the offset returned by `Date`. Keeping the winter offset would give the wrong time in the second row.

## Priorities

The milestones below are proposals, ordered by priority. See the [changelog](CHANGELOG.md) for shipped features and the [operating limits](docs/operation.md) for current behavior.

### 1. Keep open tabs correct through a change

Tie each verified zone to the current network and exit. Ignore late responses from a previous exit. Test these transitions with simulated responses, then repeat on a phone running stable Chrome.

| Change | Pass condition |
| --- | --- |
| Navigate from a selected host to a direct host and back in the same tab | Each page reports the expected zone after the rule takes effect. The other tab and Android never change. |
| Switch exits from New York to Chicago | The open tab follows the newly verified zone. A late response from the first exit cannot overwrite it. |
| Lose contact with the exit services | An unverified new address cannot inherit the old zone. If checks keep failing, clear the override within five minutes of the last successful check. |
| Restore a discarded tab | Recheck its current host on activation. Record the first page reading separately from the settled result, including any need to reload. |

### 2. Make recovery understandable

Checking status can itself send Chrome to the background. Show **why the service is paused now** alongside **the last foreground result**. Include its age and counts of matched, adjusted and pending tabs. Distinguish an empty match list from an unverified exit or an unavailable Chrome connection. Keep hostnames, addresses and tab titles out of saved diagnostics.

Test leaving home Wi-Fi, returning, closing Chrome and reopening it. Repeat after a reboot. Record automatic recovery and any manual step separately for Magisk and Android Wireless debugging (without root). Never re-enable debugging on the user's behalf.

### 3. Measure background work and battery use

- **Idle work.** After each transition settles, observe ten minutes away from home and ten minutes with Chrome in the background at home. The counts of tab scans and exit requests must stay constant. Opening status must trigger neither.
- **Battery.** Run unplugged, equal-length trials with the service on, off, off and on. Run separate series for browsing and idle. Keep brightness, workload and signal comparable within each series. Publish the device, software versions, duration, discharge rate (mAh/h) and spread across trials. If the difference is smaller than the measurement noise, report it as inconclusive.

### 4. Let people check a rule before saving

Add an offline preview using the same matcher as the service. With only `example.org` listed, both `example.org` and `calendar.example.org` should show the matching rule. `notexample.org` should show the device zone. Editing a draft must leave live tabs unchanged.

**Multiple exits remain an open question.** A hostname match says which rule applies. Observing one shared exit cannot establish how a router sends each site's traffic. Before adding multiple exits, verify each rule's exit independently and isolate failures to the affected rule.

## Related projects

Based on project documentation reviewed on 16 December 2026. The links point to the revisions reviewed. No side-by-side device tests were performed.

| Project | What it offers | Design choice here |
| --- | --- | --- |
| [TimeZone Changer][changer] | Chrome extension with per-site rules and IP detection. Automatic mode locks the zone for the tab's lifetime. | Recheck an open tab when the verified exit changes. |
| [GeoSpoof][geo] | Supports Firefox on Android. Its [site rules][locations] can assign different locations to different sites. | Show which hostname matched and keep the scope limited to time zones. |
| [Timezone Switcher][switcher] | Applying a zone in a second Chrome tab moves the override there. | Test multiple tabs together, including one that must keep device time. |
| [SpoofMyDevice][profiles] | Android profiles can assign a time zone per app. | Select sites within Chrome so two tabs can use different zones. |

## How to help

A useful [bug report](https://github.com/krotname/SplitTimeZone/issues/new) includes the app, Android and Chrome versions, operating mode, a transition from the table, and the expected and observed zones before and after reload. Use example domains. Leave out real URLs, IP addresses, network names and pairing details.

[changer]: https://github.com/thejohnd0e/TimeZoneChanger/blob/2437a59a01dcebb213886f6c9ec0f503c71cb03f/README.md#rule-priority
[geo]: https://github.com/GeoSpoof/geospoof/blob/280982c63f5b9dfe4363a5b07c15afd4edf95245/README.md#install
[locations]: https://github.com/GeoSpoof/geospoof/blob/280982c63f5b9dfe4363a5b07c15afd4edf95245/docs/USER_GUIDE.md#per-site-locations
[switcher]: https://github.com/rocktimsaikia/timezone-switcher/blob/357884fc262253e6578f57b0beb17947aa6718b9/README.md#usage
[profiles]: https://github.com/BuSung-dev/SpoofMyDevice/blob/ca78ffa6f18d44dc3d1e0fff2a48d74ad4884b19/README.md#features
