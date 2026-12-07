# GIU Portal

**Your German International University timetable, grades, attendance and course files in one fast, private Android app.**

![Platform](https://img.shields.io/badge/platform-Android-3DDC84) ![Min Android](https://img.shields.io/badge/Android-10%2B-blue) ![Version](https://img.shields.io/badge/version-1.0.0-orange) ![Privacy](https://img.shields.io/badge/servers-none-success)

> **Disclaimer:** GIU Portal is an independent, unofficial app. It is not affiliated with, endorsed by, or sponsored by the German International University.

## Overview

GIU Portal is a native client for the student portal and the CMS. It answers the question students ask most often,
"where do I need to be next, and has anything changed?", without opening a browser, finding the right menu or signing
in again.

There is no middleman server. The app signs in from your phone straight to the university's portal and CMS, keeps what
it downloads in encrypted storage on the device, and talks to no one else.

## Key features

**Your day at a glance**
- A Home screen with your next class, what is free until then and what has changed since you last looked.
- A weekly timetable you can adjust: add a class, change a room, add a note, hide a class or alternate weeks. Edits stay on the phone and can be reset to the portal's version.
- Share the week as a picture, and add a home-screen widget that shows the next slot.

**Everything from the portal**
- Grades per course, transcript and GPA, exam dates with hall and seat, attendance with warning levels, financial requests, course evaluation and portal notifications.
- Notifications with local marks: swipe to mark read or hide, or select several at once.

**Courses (CMS)**
- Your courses by semester, with unread badges for new content.
- Secure downloads, a built-in PDF viewer and video playback, with no third-party viewer apps involved.

**Reminders and alerts (optional)**
- Class reminders (choose lectures, tutorials, labs and how many minutes ahead) and exam reminders with time, hall and seat.
- Optional alerts for new grades, exams, financial changes, announcements, attendance and new course content, from opt-in background sync.

**Made to be yours**
- Light and dark modes, eight colour presets, a custom accent, or colours taken from your wallpaper (Android 12+).
- Editable slot timings, for example for Ramadan.
- Optional app lock with fingerprint, face or device PIN.

## Screenshots

Screenshots are not published yet.

## Download and install

1. Open the [latest release](../../releases/latest) and download the `.apk` file.
2. Open the file on your phone and allow installs from your browser or file manager when Android asks (this is a sideloaded app; it is not on the Play Store).
3. Requires **Android 10 (API 29) or newer**.

## Getting started

1. Open GIU Portal and sign in with your GIU portal username and password. A bare username is signed in to the `GIUAS` domain, as on the portal.
2. Wait for the first sync. Your schedule, grades, exams and courses appear as they arrive.
3. Optional: in Settings turn on the app lock, class and exam reminders, the widget, or background sync.
4. Optional: pick a colour theme in Settings, Appearance.

## Privacy and security

- **No server, no analytics.** The app contacts only `portal.giu-uni.de` and `cms.giu-uni.de` (and opens webmail in a Custom Tab if you use that shortcut). It has no analytics, crash-reporting or advertising SDKs, and no remote code updates. Anything else is refused by a host allowlist.
- **On-device NTLMv2 sign-in.** Your password is turned into an NT hash on the phone (the password array is wiped straight after) and used only for the NTLMv2 handshake with the university's servers. Only the hash is stored, never the password.
- **Encrypted at rest.** Credentials are encrypted with AES-256-GCM under a non-exportable Android Keystore key (StrongBox where the device has it). The local database uses SQLCipher with a random key held in that vault, and settings are encrypted. Backup and device-to-device transfer are disabled.
- **App lock.** With the lock on, the vault key requires biometric or device credentials each time it is used.
- **Hardened networking.** TLS 1.2+, system certificate authorities only, certificate pinning, no automatic redirects to other hosts, cookies kept in memory only.
- **Untrusted pages parsed safely.** Portal and CMS HTML is parsed with Jsoup and shown natively; there is no WebView.
- **Honest limits.** On a rooted device the protections are weaker (the app warns you). Background sync is off by default because it needs a key that does not require your fingerprint. The NT hash is password-equivalent for NTLM. See the [threat model](docs/threat-model.md).

| Permission | Why it is needed |
|---|---|
| `INTERNET` | Reach the university portal and CMS. |
| `USE_BIOMETRIC` | Optional app lock. |
| `POST_NOTIFICATIONS` | Class and exam reminders and change alerts; asked only when you turn them on. |
| `RECEIVE_BOOT_COMPLETED` | Re-arm reminders after a reboot. |
| `ACCESS_NETWORK_STATE`, `WAKE_LOCK` | Added by WorkManager so opt-in background sync can run when there is a connection. |

## Roadmap

- More languages, including Arabic and right-to-left polish.
- Home-screen widgets for exams and attendance.
- Export of the timetable to the system calendar.
- Offline search across downloaded course files.
- Per-course grade targets and what-if GPA planning.
- In-app check for new releases (opt-in).

## Build from source

Prerequisites: JDK 17 and the Android SDK (platform 37).

```bash
./gradlew test                  # JVM and Robolectric tests, fuzz regression
./gradlew lint detekt ktlintCheck
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug/
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/
```

The release build is signed with your own key when these environment variables (or Gradle properties) are all set;
otherwise it falls back to the debug key so anyone can build and install it:

```
RELEASE_STORE_FILE  RELEASE_STORE_PASSWORD  RELEASE_KEY_ALIAS  RELEASE_KEY_PASSWORD
```

Dependencies are pinned in `gradle/verification-metadata.xml` (SHA-256 and PGP). After a dependency change run
`./gradlew --write-verification-metadata pgp,sha256 --export-keys build` and review the diff.

## Tech stack

Kotlin, Jetpack Compose and Material 3, Hilt, Room with SQLCipher, WorkManager, Glance (widget), OkHttp with a custom NTLMv2 implementation, Jsoup, Media3. Modules: `app`, `core` (model, network, security, data, ui), `parser`, `feature` (home, portal, cms, settings), `widget`.

## Support

Found a bug, or a portal page that does not read correctly? Open a GitHub issue. Please never include your password or personal data in an issue.

## Legal

GIU Portal is an independent, unofficial app. It is not affiliated with, endorsed by, or sponsored by the German International University. All university names and marks belong to their owners.
