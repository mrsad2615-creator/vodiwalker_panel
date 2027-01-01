# Ad and tracker blocking inside the tunnel: options and recommendation (draft)

Status: **analysis and design draft. Nothing is implemented, built, or device-tested.** The user has not yet chosen the scope; see §6.

## 1. What "no ads, no trackers" can and cannot mean

A DNS or hostname filter decides per **hostname**. It cannot remove an element inside a page, and it cannot separate an ad from content served by the same host.

| Request type | Stopped by DNS/hostname blocking? | Source |
| --- | --- | --- |
| Ad or tracker on a separate known domain | Yes, at lookup, before the connection | AdGuard DNS, Blokada, Pi-hole model |
| Ad served from the same domain as the content (for example YouTube video ads) | No, not selectively | AdGuard DNS docs; Casper's Cloak blog |
| In-page ad markup delivered with the HTML | No (nothing was requested separately) | AdGuard DNS docs |
| Lookups through Android Private DNS, browser DoH, or a hard-coded resolver | No, unless those paths are blocked | UniFi and Purple DNS guides |
| Traffic after a cached DNS answer (TTL) | Not until the cache expires | UniFi guide |
| Ads inside a browser page | Only with a browser content blocker or an HTTPS-inspecting proxy | Not offered here; inspection is out of scope |

**Conclusion:** the honest product claim is "blocks known ad and tracker domains for all apps, and blocks the usual bypasses for them", not "no ad ever appears". This wording must be used in the UI and in the Play/store description.

## 2. Sources and their licenses

- **HaGeZi DNS blocklists** (tiers Light, Normal, Pro, Pro++, Ultimate; threat-intelligence lists separate). Test results reported by third parties (igprod.net, 3 Dec 2026): Light blocked 119 of 131 ad test domains with 10 of 264 often-allowed domains blocked; Pro blocked 127 with 19; Pro++ blocked 130 with 23. Source: https://igprod.net/pihole-blocklists . Entry counts (HaGeZi page, Nov 2026): Light about 80k, Normal about 180k, Pro about 236k, Pro++ about 264k. Source: https://arstech.net/best-pi-hole-blocklists/ . **License: not verified in this session. Check before bundling or downloading.**
- **OISD Big** (about 213k entries). One tester measured 122 of 131 ad domains blocked and only 2 of 264 often-allowed domains blocked, the lowest breakage. Source: https://igprod.net/pihole-blocklists . The OISD site says it prioritises functionality over blocking. **License: not verified.**
- **StevenBlack unified hosts** (about 80k). Blocked 89 of 131 in the same test, so it is weaker than HaGeZi Light. **License: not verified.**
- **EasyList / EasyPrivacy**: dual-licensed GPL-3.0-or-later **or** CC BY-SA 3.0, with attribution to "The EasyList authors". Source (read on 2026-12-02): https://easylist.to/pages/licence.html . Filter syntax is ABP-style, so a parser for it is needed.
- **Blokada 5** (open source Android app, on-device VPN DNS filtering, no root). Proves that the same architecture works on Android. Source: https://blokada.org/blokada-5/ . Its license was not checked here, so it is a reference only.
- **Android VpnService** is the platform mechanism. Source: https://developer.android.com/reference/android/net/VpnService

**Licensing rule for this app:** do not copy list contents into the repository or the APK until each list's license has been read and recorded in `docs/FILTER_LISTS_LICENSES.md` (the repository already has a similar pattern for other lists). Runtime download by the user is a separate decision and must also be checked.

## 3. What the repository already does (relevant parts)

- **Routing rules with mode `BLOCK`** exist (`RoutingMode.BLOCK`, `RoutingEngine`). Domain patterns support `domain:`, `full:`, `keyword:`, `regexp:`, and suffix matching.
- **Matching is a linear scan** over all compiled rules for every decision (`RoutingEngine.matchDomainRules`). This is fine for a few hundred rules and too slow for 80k to 260k. Each DNS query and SNI check would scan the whole list.
- **DNS sinkhole already exists in the bridge engine.** `SocksTunBridge` answers a blocked name with NXDOMAIN (`buildDnsNXResponse`) before forwarding anything. The bridge is used only when split enforcement is needed (`AetherVpnService`, effective engine `SOCKS_TUN_BRIDGE`).
- **Default whole-device mode uses the `HEV_TUN2SOCKS` engine.** There the DNS server is `HevTun2SocksConfig.MAP_DNS_ADDRESS`, and BLOCK rules are enforced by the **native core** through its routing file (`writeRoutingFile`, which writes `BLOCK` lines). The core binary is not in this repository, so **whether the core enforces those lines is not verified.** This is also a likely cause of the earlier report that routing policies do not work in whole-device mode.
- **The routing file is written once per core.** The session core and up to three probe cores each write the full list. With a 200k-entry list this is a real connect-time and disk cost.
- **Private DNS and DoH bypass are not handled.** The app sets its own DNS, but an app or browser that uses DoT on port 853 or DoH on 443 to another provider bypasses it.

## 4. Options

### Option A: DNS sinkhole in the bridge engine (in-app, strongest control)
- Answer NXDOMAIN locally for blocked names, before any upstream query.
- Replace the linear matcher with a **hashed suffix set**: for each query, check each label suffix (`a.b.c.com`, `b.c.com`, `c.com`) with one hash lookup. Store 64-bit fingerprints of the suffixes (about 8 bytes each, so about 2 MB for 240k entries). Collision risk at 64 bits is negligible for this list size; measure to confirm.
- Requires the bridge engine, which costs more CPU and battery than HEV. Must be measured on device.

### Option B: DNS blocking in the HEV/native path
- Keep HEV for speed. Enforce blocking in the core's routing file.
- Only viable if the core is verified to enforce `BLOCK` lines for DNS and for flows. Not verified. The core source is outside this repository.

### Option C: Connection-level blocking (SNI and IP), added on top of A or B
- Block TLS connections whose SNI matches a blocked domain (the bridge already sniffs SNI for routing).
- Block outbound TCP 853 (DoT) and known DoH endpoints, so the sinkhole cannot be bypassed. This breaks Android Private DNS pointed at external providers. Make it explicit in the UI.
- Consider blocking UDP 443 (QUIC) so that browsers fall back to TCP, where SNI can be read. Breaks some HTTP/3 traffic.

### Option D: Browser content blocker (companion, not part of the VPN)
- Removes in-page ads and cosmetic elements. Needs an extension or a browser, so it cannot be enforced from the VPN. Mention as a recommendation only.

### Option E: HTTPS inspection
- Not recommended. It breaks certificate trust and is outside the scope of an ad blocker.

## 5. Recommendation (for discussion)

1. **Stage 1 (lowest risk):** Option A with a **HaGeZi Light or OISD Big** equivalent list, only after its license is cleared. Measure memory, DNS latency, and battery on device. Show "blocked lookups" counters.
2. **Stage 2:** Option C, starting with SNI blocking and DoT (port 853) blocking. Add DoH blocking only after a maintained list of DoH endpoints is chosen.
3. **Stage 3:** Decide on Option B once the core's BLOCK enforcement is verified on device.
4. **Always:** per-app exceptions, one-tap allowlist for a blocked domain, a visible log of blocked lookups (local only), and clear wording that same-domain ads are not blocked.

## 6. Decisions needed from the user

1. Scope: DNS blocking only (A), or DNS plus connection-level and bypass blocking (A + C)?
2. Strictness: Light, Normal, Pro, or a custom mix? Trade-off: stronger blocking means more breakage.
3. Engine: may ad blocking use the bridge engine (more battery, but app-controlled DNS), or must whole-device keep the HEV engine?
4. Extra categories: malware and phishing (threat-intelligence lists) in addition to ads and trackers?
5. Distribution: download lists at runtime from their publishers (we do not redistribute), or bundle them (license work first)?

## 7. What is not validated

- No device run, no Gradle build, no Android SDK in this sandbox.
- The third-party test numbers in §2 come from one tester (igprod.net, 3 Dec 2026). They are not independent measurements for this app.
- The core's enforcement of BLOCK lines is not verified (see §3).
- List licenses other than EasyList are not verified.
- Google Play policy for ad-blocking VPN apps was not checked. A 2020 blog says ad blocking is against Play terms, but that is old. Check the current policy before choosing Play distribution.

## 8. Decisions and status (updated)

User answers: scope "stronger, more certain, like AdGuard"; strictness and engine left to the assistant; ads and trackers only.

- **Blocking point (corrected):** there is **no DNS sinkhole**. `LocalDnsResolver` only forwards queries and never returns NXDOMAIN. Blocking happens at connection time: `RoutingEngine` returns `BLOCK` with `MatchType.AD_BLOCK` when the destination name (DNS-cache name, SNI, or HTTP Host) is on the list, and the bridge then resets the TCP flow or closes the UDP flow. A flow whose name the bridge never sees is not blocked. Blocked names still resolve.
- **Engine:** the SOCKS/TUN bridge (`SocksTunBridge`). `VpnService` picks it when ad blocking is on, even when the HEV engine is selected, because HEV does not enforce per-domain BLOCK.
- **List:** HaGeZi Multi PRO, domains-only file (`wildcard/pro-onlydomains.txt`, path from the README's "Wildcard Domains" column). It is the README's recommended default and includes tracker and pop-up-ad lists. Trade-off: more breakage than Light or Normal. Pro mini (123,540 entries) is a lower-RAM option, and Pro++ is more aggressive. Strictness tier: **Pro**, with the user allowlist (user TUNNEL rules override the list).
- **Licence path (decided):** HaGeZi is GPL-3.0 and the project `LICENSE` is proprietary. The list is **downloaded at run time** from the upstream GitHub raw URL and is **not bundled** in the APK. No code or text from the GPL list is copied, and the project licence is unchanged. This is an engineering decision, not legal advice; counsel should still review it.
- **Matcher:** `AdBlockMatcher` (suffix lookup, allow override, `*.` prefix stripped) and `AdBlockListParser` (hosts, domain-only, plain ABP `||x^`). Compiled with the Kotlin 2.4.21 compiler on JDK 25. The six `AdBlockMatcherTest` tests pass with a JUnit stand-in (`org.junit.Test` and `Assert`).
- **Wiring (done, statically checked):** `RoutingEngine` takes an ad-block matcher (default `AdBlockLists.current()`), checked after user domain rules and before the default route. Compiled and run against stubs for the Android-dependent types: BLOCK for name and SNI, user TUNNEL overrides, empty list is a no-op.
- **List lifecycle (done, compiled, not run on a device):** `AdBlockLists` loads the saved file at connect, downloads when missing or older than 7 days, rejects files under 10,000 rules or over 40 MB, and replaces the saved file only after the check. A failed download keeps the old copy. The disk-load path and staleness were run; the download itself was not (the sandbox cannot reach the download host).
- **Settings:** switch `switch_ad_block` (default off) in the Settings screen, English and Persian labels, saved as `ad_block`. Changing it requires disconnecting first, like the other non-UI settings.
- **Not built:** DoT blocking on TCP 853, QUIC (UDP 443) blocking (breaks HTTP/3, needs its own decision), the desktop copy of the engine, and the Gradle/Android build.
- **Not verified:** the Android service and Compose UI changes (no Gradle or Android SDK here), the real download, and behaviour on a device.
