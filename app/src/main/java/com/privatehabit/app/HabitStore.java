package com.privatehabit.app;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Local storage and reminder plumbing for HabitBloom.
 *
 * Every habit is identified by a stable, unique positive integer "uid" instead of its position in
 * the stored array, so deleting or reordering habits can never make an old alarm fire for another
 * habit. Existing data written by older versions (no "uid" field) is migrated on load by
 * {@link #ensureIds(JSONArray)}.
 */
public class HabitStore {

    public static final String ACTION_REMINDER = "com.privatehabit.app.REMINDER";
    public static final int ALARM_REQUEST_BASE = 2000;
    public static final int NOTIFICATION_BASE = 1000;

    static final String PREF = "habits";
    static final String KEY_ITEMS = "items";
    static final String KEY_ALARMS = "alarm_uids";
    static final String DEFAULT_DAYS = "1111111";
    static final String[] DAY_NAMES = {"월", "화", "수", "목", "금", "토", "일"};

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- dates

    public static String today() {
        return dayString(Calendar.getInstance());
    }

    public static String dayString(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(c.getTime());
    }

    public static Calendar calendarOf(String day) {
        if (!isDate(day)) return null;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).parse(day);
            if (d == null) return null;
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            c.set(Calendar.HOUR_OF_DAY, 12);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isDate(String s) {
        if (s == null || s.length() != 10) return false;
        if (s.charAt(4) != '-' || s.charAt(7) != '-') return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (i == 4 || i == 7) continue;
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- load / save

    /** Reads the stored habits, repairing ids and missing fields. Never returns null. */
    public static JSONArray load(Context c) {
        JSONArray a;
        try {
            a = new JSONArray(p(c).getString(KEY_ITEMS, "[]"));
        } catch (Exception e) {
            a = new JSONArray();
        }
        boolean changed = ensureIds(a);
        changed |= normalize(a);
        if (changed) save(c, a);
        return a;
    }

    /** Saves the habits after making sure every entry has a uid and the expected fields. */
    public static void save(Context c, JSONArray a) {
        if (a == null) a = new JSONArray();
        ensureIds(a);
        normalize(a);
        p(c).edit().putString(KEY_ITEMS, a.toString()).apply();
    }

    /**
     * Gives every habit a unique positive integer uid. Habits migrated from older versions get a
     * fresh uid; duplicated uids (possible after a merge import) are re-numbered as well.
     *
     * @return true when something was changed and the array needs to be written back
     */
    public static boolean ensureIds(JSONArray a) {
        if (a == null) return false;
        boolean changed = false;
        int max = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h == null) continue;
            int uid = h.optInt("uid", -1);
            if (uid > max) max = uid;
        }
        Set<Integer> seen = new HashSet<Integer>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h == null) continue;
            int uid = h.optInt("uid", -1);
            if (uid <= 0 || seen.contains(Integer.valueOf(uid))) {
                uid = ++max;
                put(h, "uid", uid);
                changed = true;
            }
            seen.add(Integer.valueOf(uid));
        }
        return changed;
    }

    /** Fills in fields that older data or a hand edited backup may be missing. */
    static boolean normalize(JSONArray a) {
        if (a == null) return false;
        boolean changed = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h == null) continue;
            if (!h.has("name")) {
                put(h, "name", "");
                changed = true;
            }
            String days = normalizeDays(h.optString("days", DEFAULT_DAYS));
            if (!days.equals(h.optString("days", ""))) {
                put(h, "days", days);
                changed = true;
            }
            if (!h.has("reminder")) {
                put(h, "reminder", false);
                changed = true;
            }
            if (!h.has("hour")) {
                put(h, "hour", 9);
                changed = true;
            }
            if (!h.has("minute")) {
                put(h, "minute", 0);
                changed = true;
            }
            JSONArray old = h.optJSONArray("history");
            JSONArray clean = sanitizeHistory(old);
            if (old == null || !sameDays(old, clean)) {
                put(h, "history", clean);
                changed = true;
            }
        }
        return changed;
    }

    static boolean sameDays(JSONArray a, JSONArray b) {
        if (a.length() != b.length()) return false;
        for (int i = 0; i < a.length(); i++) {
            if (!a.optString(i).equals(b.optString(i))) return false;
        }
        return true;
    }

    /** Keeps only valid, unique, chronologically sorted date strings. */
    public static JSONArray sanitizeHistory(JSONArray raw) {
        Set<String> set = new TreeSet<String>();
        if (raw != null) {
            for (int i = 0; i < raw.length(); i++) {
                String d = raw.optString(i);
                if (isDate(d)) set.add(d);
            }
        }
        JSONArray out = new JSONArray();
        for (String d : set) out.put(d);
        return out;
    }

    // ---------------------------------------------------------------- habit fields

    public static int uidOf(JSONObject h) {
        return h == null ? -1 : h.optInt("uid", -1);
    }

    public static int nextUid(JSONArray a) {
        int max = 0;
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject h = a.optJSONObject(i);
                if (h == null) continue;
                int uid = h.optInt("uid", -1);
                if (uid > max) max = uid;
            }
        }
        return max + 1;
    }

    public static int indexOfUid(JSONArray a, int uid) {
        if (a == null) return -1;
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null && h.optInt("uid", -1) == uid) return i;
        }
        return -1;
    }

    /** Finds a habit by uid. */
    public static JSONObject findByUid(JSONArray a, int uid) {
        int idx = indexOfUid(a, uid);
        return idx < 0 ? null : a.optJSONObject(idx);
    }

    /** "1111111" 이면 매일, "1111100" 이면 평일처럼 사람이 읽는 요일 표기를 돌려준다. */
    public static String daysLabel(JSONObject h) {
        String days = normalizeDays(h == null ? DEFAULT_DAYS : h.optString("days", DEFAULT_DAYS));
        if (DEFAULT_DAYS.equals(days)) return "매일";
        if ("1111100".equals(days)) return "평일";
        if ("0000011".equals(days)) return "주말";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if (days.charAt(i) == '1') {
                if (sb.length() > 0) sb.append("·");
                sb.append(DAY_NAMES[i]);
            }
        }
        return sb.length() == 0 ? "요일 없음" : sb.toString();
    }

    /** Always returns a 7 character string of '0'/'1', Monday first. */
    public static String normalizeDays(String days) {
        if (days == null) return DEFAULT_DAYS;
        boolean sawBit = false;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            char ch = i < days.length() ? days.charAt(i) : '0';
            if (i < days.length() && (ch == '1' || ch == '0')) sawBit = true;
            sb.append(ch == '1' ? '1' : '0');
        }
        // ""나 "null"처럼 요일 마스크가 아닌 값이 저장돼 있으면 기본값(매일)으로 되살린다.
        return sawBit ? sb.toString() : DEFAULT_DAYS;
    }

    // ---------------------------------------------------------------- completion

    public static boolean done(JSONObject h, String day) {
        if (h == null || day == null) return false;
        JSONArray a = h.optJSONArray("history");
        if (a == null) return false;
        for (int i = 0; i < a.length(); i++) {
            if (day.equals(a.optString(i))) return true;
        }
        return false;
    }

    public static void setDone(JSONObject h, String day, boolean value) {
        if (h == null || !isDate(day)) return;
        Set<String> set = new TreeSet<String>();
        JSONArray old = h.optJSONArray("history");
        if (old != null) {
            for (int i = 0; i < old.length(); i++) {
                String d = old.optString(i);
                if (isDate(d)) set.add(d);
            }
        }
        if (value) set.add(day);
        else set.remove(day);
        JSONArray n = new JSONArray();
        for (String d : set) n.put(d);
        put(h, "history", n);
    }

    public static void toggle(JSONObject h, String day) {
        setDone(h, day, !done(h, day));
    }

    public static int count(JSONObject h) {
        JSONArray a = h == null ? null : h.optJSONArray("history");
        return a == null ? 0 : a.length();
    }

    /**
     * 오늘부터 거슬러 올라가며 "예정된 날"만 세는 현재 연속 일수.
     * 예정이 아닌 날은 건너뛰고, 예정인데 하지 않은 날을 만나면 멈춘다(오늘은 아직 남은 날로 본다).
     */
    public static int streak(JSONObject h) {
        if (h == null) return 0;
        int s = 0;
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < 730; i++) {
            String d = dayString(c);
            if (done(h, d)) {
                s++;
            } else if (scheduled(h, c)) {
                if (i > 0) break;
            }
            c.add(Calendar.DATE, -1);
        }
        return s;
    }

    /** 기록 전체에서 가장 길게 이어진 연속 일수(예정된 날 기준). */
    public static int bestStreak(JSONObject h) {
        if (h == null) return 0;
        JSONArray a = h.optJSONArray("history");
        if (a == null || a.length() == 0) return 0;
        String min = null, max = null;
        for (int i = 0; i < a.length(); i++) {
            String d = a.optString(i);
            if (!isDate(d)) continue;
            if (min == null || d.compareTo(min) < 0) min = d;
            if (max == null || d.compareTo(max) > 0) max = d;
        }
        if (min == null) return 0;
        Calendar c = calendarOf(min);
        Calendar end = calendarOf(max);
        if (c == null || end == null) return 0;
        int best = 0, run = 0, guard = 0;
        while (!c.after(end) && guard++ < 20000) {
            String d = dayString(c);
            if (done(h, d)) {
                run++;
            } else if (scheduled(h, c)) {
                if (run > best) best = run;
                run = 0;
            }
            c.add(Calendar.DATE, 1);
        }
        if (run > best) best = run;
        int current = streak(h);
        return current > best ? current : best;
    }

    /** 최근 window일 중 예정일 대비 완료 비율(0~100). */
    public static int recentRate(JSONObject h, int window) {
        if (h == null) return 0;
        Calendar c = Calendar.getInstance();
        int planned = 0, doneCount = 0;
        for (int i = 0; i < window; i++) {
            if (scheduled(h, c)) {
                planned++;
                if (done(h, dayString(c))) doneCount++;
            }
            c.add(Calendar.DATE, -1);
        }
        return planned == 0 ? 0 : Math.round(doneCount * 100f / planned);
    }

    /** 월~일(7자리) 포맷의 요일 문자열과 Calendar로 오늘 예정 여부를 판단한다. */
    public static boolean scheduled(JSONObject h, Calendar c) {
        if (h == null || c == null) return false;
        String days = normalizeDays(h.optString("days", DEFAULT_DAYS));
        int idx = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        return idx >= 0 && idx < days.length() && days.charAt(idx) == '1';
    }

    public static int scheduledCount(JSONArray a, Calendar c) {
        int n = 0;
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                if (scheduled(a.optJSONObject(i), c)) n++;
            }
        }
        return n;
    }

    public static int doneCount(JSONArray a, String day) {
        int n = 0;
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                if (done(a.optJSONObject(i), day)) n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- reminders

    /** (Re)schedules the daily alarm for one habit and clears any earlier one with the same uid. */
    public static void scheduleReminder(Context c, JSONObject h) {
        if (c == null || h == null) return;
        int uid = uidOf(h);
        if (uid <= 0) return;
        cancelReminder(c, uid);
        if (!h.optBoolean("reminder", false)) return;

        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        PendingIntent pi = alarmIntent(c, uid, PendingIntent.FLAG_UPDATE_CURRENT);
        long at = nextTrigger(h, Calendar.getInstance());
        try {
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi);
        } catch (Exception e) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            } catch (Exception ignored) {
                return;
            }
        }
        addAlarmUid(c, uid);
    }

    /** Cancels the alarm (and any visible notification) that belongs to this habit uid. */
    public static void cancelReminder(Context c, int uid) {
        if (c == null || uid <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            PendingIntent pi = alarmIntent(c, uid, PendingIntent.FLAG_NO_CREATE);
            if (pi != null) {
                try {
                    am.cancel(pi);
                } catch (Exception ignored) {
                }
                pi.cancel();
            }
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                nm.cancel(NOTIFICATION_BASE + uid);
            } catch (Exception ignored) {
            }
        }
        removeAlarmUid(c, uid);
    }

    /**
     * Re-registers alarms for every reminder-enabled habit and drops alarms that belong to habits
     * which no longer exist. Called on boot, after a package update and when the app opens.
     */
    public static void rescheduleAll(Context c) {
        if (c == null) return;
        JSONArray a = load(c);
        Set<Integer> live = new HashSet<Integer>();
        List<Integer> stale = new ArrayList<Integer>();
        Set<Integer> previous = alarmUids(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h == null) continue;
            int uid = uidOf(h);
            if (uid > 0) live.add(Integer.valueOf(uid));
        }
        for (Integer uid : previous) {
            if (!live.contains(uid)) stale.add(uid);
        }
        for (Integer uid : stale) cancelReminder(c, uid.intValue());
        for (int i = 0; i < a.length(); i++) {
            HabitStore.scheduleReminder(c, a.optJSONObject(i));
        }
    }

    static PendingIntent alarmIntent(Context c, int uid, int flags) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_REMINDER);
        i.putExtra("habitUid", uid);
        return PendingIntent.getBroadcast(c, ALARM_REQUEST_BASE + uid, i, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    static long nextTrigger(JSONObject h, Calendar now) {
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.HOUR_OF_DAY, clamp(h.optInt("hour", 9), 0, 23));
        c.set(Calendar.MINUTE, clamp(h.optInt("minute", 0), 0, 59));
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now.getTimeInMillis()) c.add(Calendar.DATE, 1);
        return c.getTimeInMillis();
    }

    // ---------------------------------------------------------------- alarm bookkeeping

    static Set<Integer> alarmUids(Context c) {
        Set<Integer> set = new HashSet<Integer>();
        String raw = p(c).getString(KEY_ALARMS, "");
        if (raw == null || raw.length() == 0) return set;
        String[] parts = raw.split(",");
        for (String part : parts) {
            try {
                int v = Integer.parseInt(part.trim());
                if (v > 0) set.add(Integer.valueOf(v));
            } catch (Exception ignored) {
            }
        }
        return set;
    }

    static void writeAlarmUids(Context c, Set<Integer> set) {
        StringBuilder sb = new StringBuilder();
        for (Integer v : set) {
            if (sb.length() > 0) sb.append(",");
            sb.append(v.intValue());
        }
        p(c).edit().putString(KEY_ALARMS, sb.toString()).apply();
    }

    static void addAlarmUid(Context c, int uid) {
        Set<Integer> set = alarmUids(c);
        if (set.add(Integer.valueOf(uid))) writeAlarmUids(c, set);
    }

    static void removeAlarmUid(Context c, int uid) {
        Set<Integer> set = alarmUids(c);
        if (set.remove(Integer.valueOf(uid))) writeAlarmUids(c, set);
    }

    // ---------------------------------------------------------------- backup

    /** 가져온 JSON을 검증·보정해 저장 가능한 형태로 만든다. */
    public static JSONArray sanitizeImport(JSONArray raw) {
        JSONArray out = new JSONArray();
        if (raw == null) return out;
        for (int i = 0; i < raw.length(); i++) {
            JSONObject src = raw.optJSONObject(i);
            if (src == null) continue;
            String name = src.optString("name", "").trim();
            if (name.length() == 0) continue;
            JSONObject h = new JSONObject();
            put(h, "name", name);
            String days = normalizeDays(src.optString("days", DEFAULT_DAYS));
            if (days.indexOf('1') < 0) days = DEFAULT_DAYS;
            put(h, "days", days);
            put(h, "reminder", src.optBoolean("reminder", false));
            put(h, "hour", clamp(src.optInt("hour", 9), 0, 23));
            put(h, "minute", clamp(src.optInt("minute", 0), 0, 59));
            put(h, "history", sanitizeHistory(src.optJSONArray("history")));
            int uid = src.optInt("uid", -1);
            if (uid > 0) put(h, "uid", uid);
            out.put(h);
        }
        ensureIds(out);
        return out;
    }

    // ---------------------------------------------------------------- small helpers

    static void put(JSONObject o, String key, Object value) {
        try {
            o.put(key, value);
        } catch (Exception ignored) {
        }
    }

    static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }
}
