# HabitBloom 2.1 Android project

## Features
- Habit create, edit, delete and daily completion, with a per-habit repeat schedule (월~일, default 매일)
- Every habit carries its own stable `uid`, so editing or deleting a habit never makes an old reminder fire for another one
- **Three goal modes**: 체크(단순 완료) · 횟수(예: 물 8잔, 카드에서 −/+ 로 기록) · 타이머(예: 명상 10분, 시작/일시정지 카운트다운이 목표에 닿으면 자동 완료)
- **메모 & 건너뛰기(면제)**: 날짜별 짧은 메모를 남기고, 휴식한 날을 '면제'로 표시하면 연속 일수가 끊기지 않습니다(오늘 화면·달력 상세·통계에 모두 반영)
- **시간대·분류 묶음과 순서 편집**: 습관마다 아침/오후/저녁/언제나 시간대와 분류 태그를 지정하고, 오늘 화면에서 필터·묶음으로 보고, 길게 눌러 위/아래로 순서를 바꿉니다
- **보관함(아카이브)**: 끝난 습관을 보관하면 오늘 화면·위젯·알림에서 숨겨지고, 기록은 그대로 남아 언제든 설정 탭에서 복원할 수 있습니다
- **다크 모드 & 습관별 색상**: `values-night` 팔레트로 시스템 다크 테마를 따르고, 습관마다 8가지 프리셋 색상 중 하나를 골라 카드·체크·진행 바에 적용합니다
- **알림 미루기 & 저녁 마감 리마인더**: 알림의 `+10분 / +30분` 버튼으로 미루고, 원하는 시간(기본 21:00)에 오늘 남은 습관을 한 번만 알려 주는 리마인더를 켜고 끌 수 있습니다
- **주간 리포트 & 달성 뱃지**: 최근 7일 완료율, 이번 주 최고 습관, 가장 약한 요일을 보여 주고, 7일/30일/100일 연속·누적 완료·완벽한 한 주 등 뱃지의 달성 여부를 표시합니다
- Completion history stored locally; current streak, best streak and total completed count (rest days and 면제 days are skipped)
- Monthly calendar heatmap; tap a date to see (and fix) that day's completed / incomplete / skipped habits, long-press a habit there to mark 면제 or write a memo
- Statistics overview with 오늘 달성률, 누적 완료, 현재 연속, 최장 연속, 주간 리포트 and 달성 뱃지
- Per-habit daily reminder time (Android notification with `오늘 완료`, `+10분`, `+30분` actions)
- Reminders are re-registered automatically after a reboot or an app update (evening summary included)
- Home-screen widget with tappable habit rows, bigger text, today's progress bar and one-tap app launch; the row count follows the widget's height
- Status bar / navigation bar insets are applied explicitly, so the header never hides the clock on Android 10–15 (including the edge-to-edge Android 15 behaviour of `targetSdk 35`)
- JSON backup export/import through Android document picker (imports validate and migrate old files, then restore reminders)
- No INTERNET permission, account, cloud, or backend

## Build
Open this directory in Android Studio. Use JDK 17, Android SDK 35 and Android Gradle Plugin 8.7.3. Sync Gradle, then Build > Build APK(s).
Minimum Android 6.0 (API 23). On Android 13+, grant notification permission when prompted.

## Widget
After installing, long-press the Android home screen > Widgets > HabitBloom. Tap a habit row in the widget to toggle today's completion. Count/timer habits show their progress in the row. The number of rows follows the widget height (up to five); tap the header (title / progress) or the footer to open the app. When no habit exists, the widget shows an "앱을 열어 첫 습관을 추가하세요" hint; when every habit is archived it says so.

## Notes
Data is stored in app-private SharedPreferences. Export JSON regularly before uninstalling or clearing app data.
Reminders are scheduled as inexact daily alarms (requestCode `2000 + uid`); the receiver skips days that are not in the habit's repeat schedule and days that are already completed or marked 면제. Snoozed reminders use a separate one-shot alarm (`4000 + uid`), so they never disturb the daily repeating alarm. The evening summary uses requestCode `9000`.
Deleting a habit cancels its alarm and any visible notification exactly, so no orphan alarm remains. Archiving a habit also cancels its alarm and brings it back when restored.
Alarms are restored on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` and whenever the app opens (`rescheduleAll`), so they survive a device restart without any manual step.
Habit JSON fields: `uid` (int), `name`, `days` ("1111111" = 월~일), `reminder` (bool), `hour`, `minute`, `history` (array of `yyyy-MM-dd`), `mode` (`check`/`count`/`timer`), `target` (count goal), `timerMin` (timer goal in minutes), `progress` (`{"yyyy-MM-dd": int}` — count value or timer seconds), `skips` (array of exempt days), `memos` (`{"yyyy-MM-dd": "note"}`), `slot` (`아침`/`오후`/`저녁`/`언제나`), `category`, `color` (0–7 accent index), `archived` (bool). Backups without `uid` or without any of the newer fields are migrated on load and on import; `history` keeps its original `yyyy-MM-dd` format, so files from older versions import unchanged.
Dark mode follows the system setting (`values` / `values-night` colour resources and theme); no AndroidX/AppCompat dependency is added.
