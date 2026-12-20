# Changelog

## Unreleased

- Midterm results have moved to the Exams tab, as one row per course with its percentage. The portal shows its
  "Mid-Term Results" table on every course's grade page, so each course in Grades used to list every midterm.
- A new or changed midterm result triggers a new-grade alert for that course only.

## 1.1.0

- Automatic updates from GitHub Releases: a daily check (on by default, Settings, Updates), a "Check now" button, a
  notification and an in-app prompt with the release notes (Update, Later, Skip this version). Downloads are size-checked
  and installed only if signed with the same key as the installed app, through Android's installer.
- The updater uses its own HTTP client limited to GitHub's release hosts; the portal client's allowlist, pinning and
  redirect rules are unchanged.
- "Explore the demo" on the sign-in screen: the whole app with a made-up student's data, offline and in memory only,
  labelled Demo on every screen, with "Exit demo" to return to sign-in.

## 1.0.0

First public release.

- Home, weekly timetable with local edits, attendance and course content in one app.
- Grades, transcript, exams with hall and seat, financial requests, course evaluation and portal notifications.
- Courses with unread badges, secure downloads, PDF viewer and video playback.
- Class and exam reminders, change alerts from opt-in background sync, and a next-slot widget.
- Colour themes, custom accent and wallpaper colours.
- On-device NTLMv2 sign-in with credentials encrypted under the Android Keystore; optional app lock; no analytics.
