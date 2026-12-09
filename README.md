# HabitBloom 2.0 Android project

## Features
- Habit create, edit, delete and daily completion
- Completion history stored locally; current streak and total completed count
- Monthly calendar heatmap
- Statistics overview
- Per-habit daily reminder time (Android notification)
- Home-screen widget with up to five tappable habit rows
- JSON backup export/import through Android document picker
- No INTERNET permission, account, cloud, or backend

## Build
Open this directory in Android Studio. Use JDK 17, Android SDK 35 and Android Gradle Plugin 8.7.3. Sync Gradle, then Build > Build APK(s).
Minimum Android 6.0 (API 23). On Android 13+, grant notification permission when prompted.

## Widget
After installing, long-press the Android home screen > Widgets > HabitBloom. Tap a habit row in the widget to toggle today's completion. Widget shows up to five habits.

## Notes
Data is stored in app-private SharedPreferences. Export JSON regularly before uninstalling or clearing app data. Reminders are scheduled as inexact daily alarms; after reinstall or device restart, open the app and re-save reminder-enabled habits to reschedule them. If a reminder-enabled habit is deleted, its prior alarm may remain until app data is cleared (notification receiver ignores removed indices only when out of range).
