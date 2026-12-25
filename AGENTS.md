# GIU Portal

Unofficial Android client for the German International University's student portal and CMS. Kotlin, Compose, Hilt, Room
with SQLCipher. It signs in from the phone (NTLMv2), parses the HTML pages and keeps everything on the device; there is
no server. This repository is public. Users get updates from its GitHub Releases, inside the app.

Modules: `app` (activity, sign-in, lock, navigation), `core/model`, `core/network` (OkHttp, NTLM, allowlists, updater
client), `core/security` (Keystore, vault, biometrics), `core/data` (database, settings, sync, reminders, updates),
`core/ui`, `parser` (HTML to models), `feature/*` (screens), `widget`, `build-logic` (convention plugins).

## Commands

JDK 17 and the Android SDK are needed. These are what `.github/workflows/ci.yml` runs:

```bash
./gradlew test                    # JUnit, parser fixtures, fuzz regression
./gradlew lint                    # security checks are errors (config/lint/lint.xml)
./gradlew detekt ktlintCheck
./gradlew :app:assembleRelease    # R8; signed with the debug key when no release key is set
```

One module while working: `./gradlew :core:data:testDebugUnitTest --tests '*MigrationTest'`.

After a dependency change run `./gradlew --write-verification-metadata pgp,sha256 --export-keys build`, delete the
entries of versions that are gone, and review the diff of `gradle/verification-metadata.xml`. OSV-Scanner reads only
the components listed in that file; artifacts trusted through a PGP key are not listed, so check those versions too.

## Rules

- **Secrets.** The password is never stored, only its NT hash, inside the vault (AES-GCM under a Keystore key). Wipe
  password, hash and key arrays after use. Never log credentials, cookies, page content or names; log through Timber
  only, and keep `toString()` of secret classes redacted.
- **Lock.** When something can't be read or decided, stay locked. With the lock on and background sync off, the vault
  key needs a BiometricPrompt `CryptoObject`; don't replace that with a yes/no callback.
- **Network.** The portal client talks only to `HostPolicy.Giu`, the updater only to `HostPolicy.GitHubReleases`. HTTPS,
  system CAs, pinning for GIU, no cookies on disk, no WebView. Don't loosen any of these for one page.
- **Outside input.** Portal pages, CMS file names, links and release JSON are untrusted. Parsers return a value or throw
  `ParseException`; downloads have a size limit and generated file names.
- **Updates.** An APK is offered to Android only after its size, package, version code and signer are checked.
- **Amounts and grades** stay the text the portal shows. Never do arithmetic on money as `Double`.
- **Database.** Raise the version, add a `Migration`, commit the exported schema and extend `MigrationTest`. No
  destructive fallback: schedule edits exist nowhere else.
- **Files.** Write to a temporary file, then rename over the old one (`AtomicWrite`, `VaultStore`).
- **Background work** may run twice or be stopped halfway. Reminders, alerts and sync must give the same result again.
- **Tests and fixtures** use invented people, courses and ids. Never commit a page saved from a real account.
- **UI.** Label every icon button for TalkBack, keep touch targets at 48 dp, and read colours from `GiuTheme`.
- **Library APIs.** Check the documentation of the version in `gradle/libs.versions.toml`, not the latest one.

## Working style

- Work on a branch and open a pull request. One purpose per change.
- Behaviour changes come with tests, including the failure case.
- Never weaken or skip a test, lint rule, detekt baseline or verification entry to get a green run.
- In the pull request, say which checks ran and what was not verified (for example, on a real phone).
- If somebody must act, put a "Needs attention" section at the top of the pull request.
- Only the repository owner merges to `main`. Never force-push it.
