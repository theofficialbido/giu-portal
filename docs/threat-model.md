# Threat model

**System:** an unofficial Android app that signs in to `portal.giu-uni.de` and `cms.giu-uni.de` (IIS, Windows
Authentication / NTLM) directly from the phone, scrapes the pages, and keeps the results offline. Separately, it checks
the project's GitHub Releases for new versions and, on request, installs them (section 8).

**Assets, most valuable first:**

1. The university password, or its NT hash, which is password-equivalent for NTLM.
2. Grades, transcript, financial records, attendance.
3. Schedule, exams, course material.
4. Session cookies (`ASP.NET_SessionId`), kept in memory only.

**Trust boundaries:** the app's sandbox ↔ other apps; the device ↔ the network; the app ↔ GIU's servers (whose
HTML is treated as hostile); the app ↔ GitHub (release metadata treated as hostile; APKs trusted only by signature);
the build ↔ third-party dependencies.

**Out of scope, deliberately:** an attacker who controls GIU's servers *and* wants your GIU data (they already have
it); a fully compromised OS or kernel; nation-state hardware attacks on the TEE.

## Threats (STRIDE) and controls

Status: ✅ implemented and tested · 🔧 implemented, not yet verified on a device · 📅 planned · ⚖️ accepted risk

### 1. Lost or stolen phone

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| I | Thief opens the app and reads grades | App lock: the vault key needs biometric/credential per use (CryptoObject); auto re-lock after the grace period | 🔧 |
| I | Thief reads files off the phone | Vault: AES-256-GCM under a Keystore key (StrongBox/TEE). DB: SQLCipher with a random key from the vault. Settings: AES-GCM DataStore | ✅ format and tamper tests (`VaultStoreTest`); 🔧 on device |
| I | Password recovered from storage | Only the NT hash is stored; the password is a `CharArray` zeroed right after hashing | ✅ (`NtlmCrypto.ntHash`, `AuthRepository.login`) |
| I | Lock-screen notification leaks a grade | Private notifications, text "New grade posted" without the value | 📅 planned |
| I | Recents thumbnail shows grades | `setRecentsScreenshotEnabled(false)` (API 33+), FLAG_SECURE on Grades/Transcript/Financials | 🔧 |
| I | Widget snapshot and reminder plan are readable while the app is locked | Both hold schedule-level data only (class names, rooms, times; the plan also exam halls and seats, two weeks ahead), each under its own Keystore key without user auth. Written only while the widget or reminders are on, deleted (file and key) when turned off and on wipe. Reminder notifications are private; the lock screen shows only "Class reminder" / "Exam reminder" | ⚖️ off by default, explained in Settings |

### 2. Other apps or malware on the device (no root)

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| I/T | Another app calls an exported component | Only the launcher activity is exported. AndroidX's exported diagnostics/profile receivers are removed | 🔧 `adb shell dumpsys package` |
| I | Screen capture or overlay reads grades | FLAG_SECURE on sensitive screens | 🔧 |
| I | Clipboard sniffing | Password field is `SecureTextField` (no copy); the app never copies secrets | 🔧 |
| E | PendingIntent hijack | All PendingIntents immutable (first one arrives with notifications) | 📅 planned |
| I/T | Another app triggers or spoofs a reminder | `ReminderReceiver` is not exported; it gets its own explicit, immutable alarm intent plus `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED`, which only the system sends. It only reads the encrypted plan and posts what is due | 🔧 |
| I | Backup or device-to-device transfer copies data | `allowBackup=false`, `fullBackupContent=false`, `dataExtractionRules` excluding every domain (Android 12 D2D ignores `allowBackup`) | 🔧 `adb backup` |

### 3. Rooted device or physical attacker with tools

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| E | Frida hooks the lock callback to skip it | With the lock on, decryption itself needs the authenticated Keystore cipher; skipping the callback yields nothing | 🔧, pentest planned |
| I | Root reads app memory while unlocked | Out of scope beyond Keystore guarantees. Secrets are zeroed on lock, cookies kept in memory only | ⚖️ |
| I | Root uses the device-protected key (lock off, or background sync on) | Documented tradeoff, shown in Settings; background sync off by default | ⚖️ |
| — | Root detection | Heuristic, **non-blocking** warning only. Without Play Integrity (needs a server) detection is bypassable; blocking would be theater | ✅ honest by design |

### 4. Network attacker (Wi-Fi, captive portal, malicious proxy)

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| S/I | MITM with a user-installed CA | NSC trusts system CAs only, no debug overrides; SPKI pins (intermediate + root) in both NSC and OkHttp | ✅ `pin mismatch fails the connection`; 📅 mitmproxy test planned |
| S | Pin rotation bricks the app | Backup pin; pin-set expiry 2027-10-01 falls back to CA validation | ✅ `expired pin set falls back…` |
| I | Credentials leak via redirect to another host | `followRedirects=false`; `SafeRedirectInterceptor` refuses off-allowlist targets and drops `Authorization` on every hop; the authenticator answers challenges only from allowlisted HTTPS URLs | ✅ `redirect to another host…`, `…never carries the previous Authorization header` |
| I | HTTPS → HTTP downgrade | Refused by the redirect guard and the allowlist; NSC has no cleartext | ✅ `HTTPS to HTTP downgrade is refused` |
| I | URL-embedded credentials (`https://user:pass@host`) | Refused by `HostPolicy`; never constructed; stripped from parsed links | ✅ |
| S | NTLM relay to IIS | Channel binding (EPA, RFC 5929 tls-server-end-point) and SPN target name in every Type 3; MIC when the server sends a timestamp | ✅ `full handshake with channel binding and MIC` |
| T | Downgrade to NTLMv1 / LM | Refuse challenges without TargetInfo or NetBIOS names; LM response is always zeros | ✅ `server offering only NTLMv1 is refused` |
| I | Requests to unexpected hosts (tracking, exfiltration by a bad dependency using OkHttp) | Host allowlist interceptor (application + network level) | ✅ `host not on the allowlist is blocked…` |
| D | Weak TLS | TLS 1.2+ only, OkHttp modern cipher suites | ✅ by configuration |

### 5. Hostile or compromised portal HTML

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| T/E | Script injection via course content | No WebView for portal/CMS content. Jsoup parsing and native Compose rendering; no JavaScript, no `addJavascriptInterface`, no `file://` | ✅ by design; lint `SetJavaScriptEnabled` as error |
| S | Bidi or zero-width spoofing (`fdp.exe` shown as `exe.pdf`) | Category allowlist strips Cf/Cc/Co/Cn | ✅ `UntrustedTest`, `hostile ids are dropped and bidi overrides stripped` |
| D | Huge or deeply nested pages | 4 MiB response cap before parsing; per-list caps (weeks, items, courses) | ✅ `oversized page is rejected` |
| D | Parser crash on malformed HTML | Parsers return a value or throw `ParseException` only; Jazzer fuzz targets | ✅ regression mode in CI; 📅 long fuzz runs |
| E | `javascript:`/`intent:`/`file:` links | Only https (http upgraded for GIU hosts); others dropped | ✅ |
| I | Off-site links (phishing) | Opened only in Custom Tabs after confirmation | 📅 planned |
| E | Postback form that posts elsewhere | `AspNetForm.parse` refuses forms whose action leaves the page's host | ✅ |
| T | Path traversal via a downloaded file name | Generated file names; display name only in UI; size cap, MIME and magic-byte checks; app-private `noBackupFilesDir`; `FileProvider` with temporary grants | 📅 planned (stream size cap ✅) |

### 6. Supply chain

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| T | Malicious dependency version | Versions pinned in the catalog; Gradle dependency verification (checksums + PGP); Renovate PRs reviewed | 🔧 see CI |
| T | Tampered Gradle wrapper | Wrapper validation in CI; distribution SHA-256 pinned | 🔧 CI |
| T | Known-vulnerable dependency | OSV-Scanner over `verification-metadata.xml` in CI | 🔧 CI |
| T | Remote code updates (OTA) | No dynamic code loading (lint `UnsafeDynamicallyLoadedCode` as error). App updates are whole APKs installed by Android's PackageInstaller after the user confirms, and only if signed with the installed app's key (section 8) | ✅ |
| T | Signing key theft | Key outside the repo (Gradle property / env var); sideload only | 🔧 |
| T | Build non-reproducible, so the APK can't be compared with the source | Reproducible-build check in CI (two clean builds, same hash) | 🔧 CI |

### 7. The developer's own mistakes

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| I | Secrets in logs | No logging in release: R8 removes `android.util.Log` and `println`; Timber only writes in debug builds (a release plants no tree); `toString()` of credential classes redacted | ✅ by configuration; 📅 logcat sweep |
| I | Crash reports with data | No crash SDK, no analytics, no telemetry | ✅ |
| I | Leftovers after logout | `WipeManager`: work, hooks, session, vault + all Keystore keys, DB, settings, files, caches; process restart | 🔧 instrumented test |

### 8. The app updater (GitHub Releases)

Once a day (WorkManager, network required; on by default, can be turned off) and on "Check now", the app fetches
`https://api.github.com/repos/{owner}/{repo}/releases/latest` (`updateRepo` build property). On "Update" it downloads the
release's `.apk` asset and hands it to Android's PackageInstaller.

| STRIDE | Threat | Control | Status |
|---|---|---|---|
| T/E | Malicious or tampered APK (compromised GitHub account or release, MITM, wrong asset) | Before install: size equals the asset's declared size; `getPackageArchiveInfo(GET_SIGNING_CERTIFICATES)` must show this app's package name, a higher `versionCode`, and the same signing certificate(s) as the installed app (or a v3 rotation whose lineage includes it). Otherwise refused and deleted. Android's installer re-verifies the signature and asks the user to confirm. A stolen GitHub account without the signing key can't ship an installable update | ✅ `SignerCheckTest`; 🔧 on device |
| I | Portal credentials or cookies reach GitHub, or the updater reaches GIU | Separate OkHttp client (`UpdateHttpClient`) with its own allowlist (`HostPolicy.GitHubReleases`: `api.github.com`, `github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`), no authenticator, no cookie jar, no cache. The portal client's allowlist doesn't include GitHub | ✅ `the GitHub policy and the portal policy share no host` |
| S/T | Redirect to a hostile host or HTTP downgrade during download | Automatic redirects off; `SafeRedirectInterceptor` follows only HTTPS hops inside the GitHub allowlist (max 5), allowlist checked again at network level | ✅ `a redirect off the updater's allowlist…`, `a redirect to plain HTTP is refused` |
| S | MITM on GitHub with a user-installed CA | System CAs only (NSC base config; no user CAs, no debug overrides). GitHub is not pinned (its CAs rotate; a stale pin would silently stop updates); integrity rests on the signature check above | ⚖️ by design |
| D | Huge download or answer exhausts storage or memory | Release JSON capped at 1 MiB; APK capped at the declared size (itself at most 150 MiB), counted while streaming | ✅ `downloads over the size limit are refused…` |
| T | Malformed or hostile release JSON (spoofed text, links elsewhere) | Strict parsing; tag must carry a version number; the APK link must be HTTPS on the allowlist; notes and names stripped of control/bidi characters, capped, shown as plain text (no WebView, no links) | ✅ `GitHubReleaseParserTest` |
| D | Downgrade to an older, vulnerable version | Only a release with a higher version name is offered; the APK's `versionCode` must exceed the installed one | ✅ `AppVersionTest`; ✅ by check |
| T | APK swapped between check and install | Downloaded to app-private `cacheDir/updates` (no other app can write there), verified, then streamed into the PackageInstaller session from that file | ✅ by design |
| E | Another app spoofs install results or reaches the status receiver | `UpdateInstallReceiver` is not exported and has no intent filter; only the explicit PendingIntent given to PackageInstaller (mutable because the installer fills in the status) reaches it. The CI exported-components check is unchanged | 🔧 CI |
| I | Update checks used for tracking | Unauthenticated GET; no account, device or usage data; User-Agent is only the app name and version. GitHub sees the IP address and the time of the check, as for any download. Automatic checks can be turned off | ⚖️ documented in the README |
| — | Install permission | `REQUEST_INSTALL_PACKAGES`; Android additionally requires the user to allow "Install unknown apps" for this app, and shows its own confirmation for every install. Nothing installs silently | ✅ by platform |

The demo account ("Explore the demo") is also isolated: it opens only when no account is stored, keeps its invented
data in an in-memory database and its settings in memory, and while it is open the portal client refuses every request
(`OfflineInterceptor`) and update checks are skipped. "Exit demo" or a process restart discards it.

## Known gaps

- The NT hash is password-equivalent for NTLM (pass-the-hash). Storing it instead of the password protects only
  password reuse on other sites.
- Text the user typed can remain in the IME's memory and in Compose's edit buffer until garbage collection; Java
  Strings (`user`, `domain`) can't be zeroed.
- Background sync, when enabled, means credentials are decryptable without user presence.
- Without Play Integrity there's no attestation that the app runs unmodified.
