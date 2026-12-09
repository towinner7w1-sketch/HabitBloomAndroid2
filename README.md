# HabitBloom 2.0 Android project

## Features
- Habit create, edit, delete and daily completion, with a per-habit repeat schedule (월~일, default 매일)
- Every habit carries its own stable `uid`, so editing or deleting a habit never makes an old reminder fire for another one
- Completion history stored locally; current streak, best streak and total completed count (rest days are skipped)
- Monthly calendar heatmap; tap a date to see (and fix) that day's completed / incomplete habits
- Statistics overview with 오늘 달성률, 누적 완료, 현재 연속 and 최장 연속
- Per-habit daily reminder time (Android notification with a "오늘 완료" action)
- Reminders are re-registered automatically after a reboot or an app update
- Home-screen widget with up to five tappable habit rows, today's progress bar and one-tap app launch
- JSON backup export/import through Android document picker (imports validate and migrate old files, then restore reminders)
- No INTERNET permission, account, cloud, or backend

## Build
Open this directory in Android Studio. Use JDK 17, Android SDK 35 and Android Gradle Plugin 8.7.3. Sync Gradle, then Build > Build APK(s).
Minimum Android 6.0 (API 23). On Android 13+, grant notification permission when prompted.

## Widget
After installing, long-press the Android home screen > Widgets > HabitBloom. Tap a habit row in the widget to toggle today's completion. Widget shows up to five habits; tap the header (title / progress) or the footer to open the app. When no habit exists yet, the widget shows an "앱을 열어 첫 습관을 추가하세요" hint that opens the app.

## Notes
Data is stored in app-private SharedPreferences. Export JSON regularly before uninstalling or clearing app data.
Reminders are scheduled as inexact daily alarms (requestCode `2000 + uid`); the receiver skips days that are not in the habit's repeat schedule and days that are already completed.
Deleting a habit cancels its alarm and any visible notification exactly, so no orphan alarm remains.
Alarms are restored on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` and whenever the app opens (`rescheduleAll`), so they survive a device restart without any manual step.
Habit JSON fields: `uid` (int), `name`, `days` ("1111111" = 월~일), `reminder` (bool), `hour`, `minute`, `history` (array of `yyyy-MM-dd`). Backups without `uid` or with missing fields are migrated on load and on import.
