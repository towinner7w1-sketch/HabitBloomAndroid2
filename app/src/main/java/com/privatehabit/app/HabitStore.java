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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Local storage and reminder plumbing for HabitBloom.
 *
 * Every habit is identified by a stable, unique positive integer "uid" instead of its position in
 * the stored array, so deleting or reordering habits can never make an old alarm fire for another
 * habit. Existing data written by older versions (no "uid" field) is migrated on load by
 * {@link #ensureIds(JSONArray)}.
 *
 * Habit JSON schema (all new fields are optional and added by {@link #normalize(JSONArray)}, so
 * old backups and old SharedPreferences data keep working):
 *
 *   uid        int     stable id
 *   name       String
 *   days       "1111111" (Mon..Sun mask)
 *   reminder   boolean
 *   hour       int 0..23   minute int 0..59
 *   history    ["yyyy-MM-dd", ...]  completed days
 *   mode       "check" | "count" | "timer"
 *   target     int    count mode goal (e.g. 8 glasses)
 *   timerMin   int    timer mode goal in minutes (e.g. 10)
 *   progress   { "yyyy-MM-dd": int }  count progress / timer elapsed seconds
 *   skips      ["yyyy-MM-dd", ...]  protected (휴식/면제) days
 *   memos      { "yyyy-MM-dd": "note" }
 *   slot       "아침" | "오후" | "저녁" | "언제나"
 *   category   String  free tag
 *   color      int 0..ACCENT_COUNT-1  index into the accent palette
 *   archived   boolean
 */
public class HabitStore {

    public static final String ACTION_REMINDER = "com.privatehabit.app.REMINDER";
    public static final String ACTION_DONE = "com.privatehabit.app.MARK_DONE";
    public static final String ACTION_SNOOZE = "com.privatehabit.app.SNOOZE";
    public static final String ACTION_EVENING = "com.privatehabit.app.EVENING_SUMMARY";
    public static final int ALARM_REQUEST_BASE = 2000;
    public static final int SNOOZE_REQUEST_BASE = 4000;
    public static final int EVENING_REQUEST = 9000;
    public static final int NOTIFICATION_BASE = 1000;
    public static final int EVENING_NOTIFICATION = 900;

    static final String PREF = "habits";
    static final String KEY_ITEMS = "items";
    static final String KEY_ALARMS = "alarm_uids";
    static final String KEY_EVENING_ON = "evening_on";
    static final String KEY_EVENING_HOUR = "evening_hour";
    static final String KEY_EVENING_MINUTE = "evening_minute";
    public static final String DEFAULT_DAYS = "1111111";
    public static final String[] DAY_NAMES = {"월", "화", "수", "목", "금", "토", "일"};
    public static final String[] FULL_DAY_NAMES = {"월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일"};

    public static final String MODE_CHECK = "check";
    public static final String MODE_COUNT = "count";
    public static final String MODE_TIMER = "timer";
    public static final String[] SLOTS = {"아침", "오후", "저녁", "언제나"};
    public static final String SLOT_ANY = "언제나";
    public static final int ACCENT_COUNT = 8;
    static final int DEFAULT_TARGET = 8;
    static final int DEFAULT_TIMER_MIN = 10;
    static final int DEFAULT_EVENING_HOUR = 21;
    static final int DEFAULT_EVENING_MINUTE = 0;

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

    /** Monday-first index (0 = 월) of the day the calendar points at. */
    public static int dayIndex(Calendar c) {
        return c == null ? 0 : (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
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

            // ---- fields added in 2.1 (count/timer, skip, memo, grouping, colour, archive)
            if (!h.has("mode")) {
                put(h, "mode", MODE_CHECK);
                changed = true;
            } else {
                String mode = modeOf(h);
                if (!mode.equals(h.optString("mode", ""))) {
                    put(h, "mode", mode);
                    changed = true;
                }
            }
            if (!h.has("target")) {
                put(h, "target", DEFAULT_TARGET);
                changed = true;
            } else if (h.optInt("target", DEFAULT_TARGET) != targetOf(h)) {
                put(h, "target", targetOf(h));
                changed = true;
            }
            if (!h.has("timerMin")) {
                put(h, "timerMin", DEFAULT_TIMER_MIN);
                changed = true;
            } else if (h.optInt("timerMin", DEFAULT_TIMER_MIN) != timerMinutes(h)) {
                put(h, "timerMin", timerMinutes(h));
                changed = true;
            }
            if (!h.has("slot")) {
                put(h, "slot", SLOT_ANY);
                changed = true;
            } else if (!slotOf(h).equals(h.optString("slot", ""))) {
                put(h, "slot", slotOf(h));
                changed = true;
            }
            if (!h.has("category")) {
                put(h, "category", "");
                changed = true;
            }
            if (!h.has("color")) {
                put(h, "color", 0);
                changed = true;
            } else if (h.optInt("color", 0) != colorOf(h)) {
                put(h, "color", colorOf(h));
                changed = true;
            }
            if (!h.has("archived")) {
                put(h, "archived", false);
                changed = true;
            }
            JSONArray oldSkips = h.optJSONArray("skips");
            JSONArray cleanSkips = sanitizeHistory(oldSkips);
            if (oldSkips == null || !sameDays(oldSkips, cleanSkips)) {
                put(h, "skips", cleanSkips);
                changed = true;
            }
            JSONObject oldMemos = h.optJSONObject("memos");
            JSONObject cleanMemos = sanitizeMemos(oldMemos);
            if (oldMemos == null || !sameJsonMap(oldMemos, cleanMemos)) {
                put(h, "memos", cleanMemos);
                changed = true;
            }
            JSONObject oldProgress = h.optJSONObject("progress");
            JSONObject cleanProgress = sanitizeProgress(oldProgress);
            if (oldProgress == null || !sameJsonMap(oldProgress, cleanProgress)) {
                put(h, "progress", cleanProgress);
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

    static boolean sameJsonMap(JSONObject a, JSONObject b) {
        if (a.length() != b.length()) return false;
        Iterator<String> keys = a.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            if (!a.optString(k).equals(b.optString(k))) return false;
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

    /** Keeps only date-keyed, non empty memos (max 500, newest dates). */
    public static JSONObject sanitizeMemos(JSONObject raw) {
        Map<String, String> keep = new HashMap<String, String>();
        if (raw != null) {
            Iterator<String> keys = raw.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String v = raw.optString(k, "").trim();
                if (isDate(k) && v.length() > 0) keep.put(k, v.length() > 200 ? v.substring(0, 200) : v);
            }
        }
        return mapOf(keep, 500);
    }

    /** Keeps only date-keyed, positive progress values (max 500, newest dates). */
    public static JSONObject sanitizeProgress(JSONObject raw) {
        Map<String, String> keep = new HashMap<String, String>();
        if (raw != null) {
            Iterator<String> keys = raw.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                int v = raw.optInt(k, 0);
                if (isDate(k) && v > 0) keep.put(k, Integer.toString(v));
            }
        }
        return mapOf(keep, 500);
    }

    static JSONObject mapOf(Map<String, String> values, int limit) {
        JSONObject out = new JSONObject();
        if (values == null || values.isEmpty()) return out;
        List<String> keys = new ArrayList<String>(values.keySet());
        java.util.Collections.sort(keys);
        int start = keys.size() > limit ? keys.size() - limit : 0;
        for (int i = start; i < keys.size(); i++) {
            String k = keys.get(i);
            String v = values.get(k);
            try {
                if (v != null && v.matches("-?\\d+")) out.put(k, Integer.parseInt(v));
                else out.put(k, v);
            } catch (Exception ignored) {
            }
        }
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

    // ---------------------------------------------------------------- mode / goal

    public static String modeOf(JSONObject h) {
        if (h == null) return MODE_CHECK;
        String m = h.optString("mode", MODE_CHECK);
        if (MODE_COUNT.equals(m) || MODE_TIMER.equals(m)) return m;
        return MODE_CHECK;
    }

    public static boolean isCount(JSONObject h) {
        return MODE_COUNT.equals(modeOf(h));
    }

    public static boolean isTimer(JSONObject h) {
        return MODE_TIMER.equals(modeOf(h));
    }

    /** Count-mode goal (e.g. 8 glasses). */
    public static int targetOf(JSONObject h) {
        return clamp(h == null ? DEFAULT_TARGET : h.optInt("target", DEFAULT_TARGET), 1, 999);
    }

    /** Timer-mode goal in minutes. */
    public static int timerMinutes(JSONObject h) {
        return clamp(h == null ? DEFAULT_TIMER_MIN : h.optInt("timerMin", DEFAULT_TIMER_MIN), 1, 600);
    }

    /** Timer-mode goal in seconds. */
    public static int timerTargetSeconds(JSONObject h) {
        return timerMinutes(h) * 60;
    }

    /** The value that counts as finished: count goal, timer goal in seconds, or 1 for check mode. */
    public static int goalOf(JSONObject h) {
        if (isCount(h)) return targetOf(h);
        if (isTimer(h)) return timerTargetSeconds(h);
        return 1;
    }

    /** Short goal text for badges: "8회", "10분", "" for a plain check habit. */
    public static String goalLabel(JSONObject h) {
        if (isCount(h)) return targetOf(h) + "회";
        if (isTimer(h)) return timerMinutes(h) + "분";
        return "";
    }

    public static String modeLabel(JSONObject h) {
        if (isCount(h)) return "횟수";
        if (isTimer(h)) return "타이머";
        return "체크";
    }

    // ---------------------------------------------------------------- progress (count / timer)

    /** Stored progress for a day: count value, or elapsed seconds for timer habits. */
    public static int progress(JSONObject h, String day) {
        if (h == null || !isDate(day)) return 0;
        JSONObject map = h.optJSONObject("progress");
        if (map == null) return 0;
        int v = map.optInt(day, 0);
        return v < 0 ? 0 : v;
    }

    /**
     * Writes the progress of a day and keeps "history" in sync: a count/timer habit is completed
     * exactly when its progress reaches the goal. Values are clamped to 0..goal.
     */
    public static void setProgress(JSONObject h, String day, int value) {
        if (h == null || !isDate(day)) return;
        int goal = goalOf(h);
        int v = clamp(value, 0, goal);
        JSONObject map = h.optJSONObject("progress");
        if (map == null) {
            map = new JSONObject();
            put(h, "progress", map);
        }
        if (v <= 0) map.remove(day);
        else put(map, day, v);
        setDone(h, day, v >= goal);
    }

    /** Adds delta (+1 / -1) to a count habit and returns the new value. */
    public static int addProgress(JSONObject h, String day, int delta) {
        if (h == null) return 0;
        int v = clamp(progress(h, day) + delta, 0, goalOf(h));
        setProgress(h, day, v);
        return v;
    }

    /**
     * Marks a day finished/unfinished for any mode, keeping progress consistent
     * (check: history only, count: goal or 0, timer: goal seconds or 0).
     */
    public static void markDone(JSONObject h, String day, boolean value) {
        if (h == null || !isDate(day)) return;
        if (MODE_CHECK.equals(modeOf(h))) {
            setDone(h, day, value);
        } else {
            setProgress(h, day, value ? goalOf(h) : 0);
        }
        if (value) setSkipped(h, day, false);
    }

    // ---------------------------------------------------------------- skip / memo

    public static boolean skipped(JSONObject h, String day) {
        if (h == null || !isDate(day)) return false;
        JSONArray a = h.optJSONArray("skips");
        if (a == null) return false;
        for (int i = 0; i < a.length(); i++) {
            if (day.equals(a.optString(i))) return true;
        }
        return false;
    }

    /** Marks a scheduled day as protected (휴식/면제): it neither breaks nor extends a streak. */
    public static void setSkipped(JSONObject h, String day, boolean value) {
        if (h == null || !isDate(day)) return;
        Set<String> set = new TreeSet<String>();
        JSONArray old = h.optJSONArray("skips");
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
        put(h, "skips", n);
        if (value) {
            // 면제한 날은 완료 기록과 진행 값을 함께 비워 이중 집계를 막는다.
            setDone(h, day, false);
            if (!MODE_CHECK.equals(modeOf(h))) {
                JSONObject map = h.optJSONObject("progress");
                if (map != null) map.remove(day);
            }
        }
    }

    public static String memo(JSONObject h, String day) {
        if (h == null || !isDate(day)) return "";
        JSONObject map = h.optJSONObject("memos");
        return map == null ? "" : map.optString(day, "");
    }

    public static void setMemo(JSONObject h, String day, String text) {
        if (h == null || !isDate(day)) return;
        JSONObject map = h.optJSONObject("memos");
        if (map == null) {
            map = new JSONObject();
            put(h, "memos", map);
        }
        String clean = text == null ? "" : text.trim();
        if (clean.length() == 0) map.remove(day);
        else put(map, day, clean.length() > 200 ? clean.substring(0, 200) : clean);
    }

    // ---------------------------------------------------------------- grouping / colour / archive

    public static String slotOf(JSONObject h) {
        String s = h == null ? "" : h.optString("slot", SLOT_ANY);
        for (String slot : SLOTS) {
            if (slot.equals(s)) return slot;
        }
        return SLOT_ANY;
    }

    public static String categoryOf(JSONObject h) {
        String c = h == null ? "" : h.optString("category", "");
        return c == null ? "" : c.trim();
    }

    public static int colorOf(JSONObject h) {
        return clamp(h == null ? 0 : h.optInt("color", 0), 0, ACCENT_COUNT - 1);
    }

    public static boolean archived(JSONObject h) {
        return h != null && h.optBoolean("archived", false);
    }

    /** Not archived: the habit shows up on Today, in the widget and in reminders. */
    public static boolean active(JSONObject h) {
        return h != null && !archived(h);
    }

    /** Every non archived habit of the array, in stored order. */
    public static List<JSONObject> activeList(JSONArray a) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null && !archived(h)) out.add(h);
        }
        return out;
    }

    public static int archivedCount(JSONArray a) {
        int n = 0;
        if (a == null) return 0;
        for (int i = 0; i < a.length(); i++) {
            if (archived(a.optJSONObject(i))) n++;
        }
        return n;
    }

    /** Moves a habit one position up (delta < 0) or down (delta > 0) in stored order. */
    public static boolean move(JSONArray a, int uid, int delta) {
        if (a == null || delta == 0) return false;
        int from = indexOfUid(a, uid);
        if (from < 0) return false;
        int to = from + delta;
        if (to < 0 || to >= a.length()) return false;
        List<JSONObject> list = new ArrayList<JSONObject>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null) list.add(h);
        }
        JSONObject moved = list.remove(from);
        list.add(to, moved);
        while (a.length() > 0) a.remove(a.length() - 1);
        for (JSONObject h : list) a.put(h);
        return true;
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
        markDone(h, day, !done(h, day));
    }

    public static int count(JSONObject h) {
        JSONArray a = h == null ? null : h.optJSONArray("history");
        return a == null ? 0 : a.length();
    }

    /**
     * 오늘부터 거슬러 올라가며 "예정된 날"만 세는 현재 연속 일수.
     * 예정이 아닌 날은 건너뛰고, 면제(건너뛰기)한 날은 연속을 끊지도 늘리지도 않으며,
     * 예정인데 하지 않은 날을 만나면 멈춘다(오늘은 아직 남은 날로 본다).
     */
    public static int streak(JSONObject h) {
        if (h == null) return 0;
        int s = 0;
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < 730; i++) {
            String d = dayString(c);
            if (done(h, d)) {
                s++;
            } else if (skipped(h, d)) {
                // 면제일: 중립
            } else if (scheduled(h, c)) {
                if (i > 0) break;
            }
            c.add(Calendar.DATE, -1);
        }
        return s;
    }

    /** 기록 전체에서 가장 길게 이어진 연속 일수(예정된 날 기준, 면제일은 중립). */
    public static int bestStreak(JSONObject h) {
        if (h == null) return 0;
        String min = null, max = null;
        JSONArray a = h.optJSONArray("history");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                String d = a.optString(i);
                if (!isDate(d)) continue;
                if (min == null || d.compareTo(min) < 0) min = d;
                if (max == null || d.compareTo(max) > 0) max = d;
            }
        }
        JSONArray sk = h.optJSONArray("skips");
        if (sk != null) {
            for (int i = 0; i < sk.length(); i++) {
                String d = sk.optString(i);
                if (!isDate(d)) continue;
                if (min == null || d.compareTo(min) < 0) min = d;
                if (max == null || d.compareTo(max) > 0) max = d;
            }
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
            } else if (skipped(h, d)) {
                // 면제일: 중립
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

    /** 최근 window일 중 예정일 대비 완료 비율(0~100). 면제일은 예정에서 제외한다. */
    public static int recentRate(JSONObject h, int window) {
        if (h == null) return 0;
        Calendar c = Calendar.getInstance();
        int planned = 0, doneCount = 0;
        for (int i = 0; i < window; i++) {
            String d = dayString(c);
            if (scheduled(h, c) && !skipped(h, d)) {
                planned++;
                if (done(h, d)) doneCount++;
            }
            c.add(Calendar.DATE, -1);
        }
        return planned == 0 ? 0 : Math.round(doneCount * 100f / planned);
    }

    /** 월~일(7자리) 포맷의 요일 문자열과 Calendar로 오늘 예정 여부를 판단한다. */
    public static boolean scheduled(JSONObject h, Calendar c) {
        if (h == null || c == null) return false;
        String days = normalizeDays(h.optString("days", DEFAULT_DAYS));
        int idx = dayIndex(c);
        return idx >= 0 && idx < days.length() && days.charAt(idx) == '1';
    }

    /** 예정이면서 보관되지 않은(오늘 화면에 실제로 뜨는) 습관인지. */
    public static boolean activeScheduled(JSONObject h, Calendar c) {
        return active(h) && scheduled(h, c);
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

    /** 오늘 예정이면서 아직 완료하지 않은(면제도 아닌) 활성 습관 수. 저녁 리마인더가 쓴다. */
    public static int remainingToday(JSONArray a, Calendar now) {
        int n = 0;
        if (a == null || now == null) return 0;
        String day = dayString(now);
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (!activeScheduled(h, now)) continue;
            if (done(h, day) || skipped(h, day)) continue;
            n++;
        }
        return n;
    }

    // ---------------------------------------------------------------- weekly report / badges

    /**
     * Last 7 days report: completion rate over scheduled days, the habit completed most often and
     * the weekday with the weakest rate. Never returns null.
     */
    public static JSONObject weeklyReport(JSONArray all) {
        JSONObject out = new JSONObject();
        List<JSONObject> list = activeList(all);
        Calendar c = Calendar.getInstance();
        int planned = 0, doneCount = 0;
        int[] dowPlanned = new int[7];
        int[] dowDone = new int[7];
        Map<Integer, Integer> perHabit = new HashMap<Integer, Integer>();
        Map<Integer, JSONObject> byUid = new HashMap<Integer, JSONObject>();
        for (int i = 0; i < 7; i++) {
            String d = dayString(c);
            int dow = dayIndex(c);
            for (JSONObject h : list) {
                if (!scheduled(h, c)) continue;
                if (skipped(h, d)) continue;
                planned++;
                dowPlanned[dow]++;
                if (done(h, d)) {
                    doneCount++;
                    dowDone[dow]++;
                    int uid = uidOf(h);
                    Integer prev = perHabit.get(Integer.valueOf(uid));
                    perHabit.put(Integer.valueOf(uid), Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
                    byUid.put(Integer.valueOf(uid), h);
                }
            }
            c.add(Calendar.DATE, -1);
        }

        String bestName = "";
        int bestCount = 0;
        for (Map.Entry<Integer, Integer> e : perHabit.entrySet()) {
            int v = e.getValue().intValue();
            if (v > bestCount) {
                bestCount = v;
                JSONObject h = byUid.get(e.getKey());
                bestName = h == null ? "" : h.optString("name");
            }
        }

        String weakestDay = "";
        int weakestRate = 101;
        int weakestPlanned = 0;
        for (int i = 0; i < 7; i++) {
            if (dowPlanned[i] == 0) continue;
            int rate = Math.round(dowDone[i] * 100f / dowPlanned[i]);
            if (rate < weakestRate || (rate == weakestRate && dowPlanned[i] > weakestPlanned)) {
                weakestRate = rate;
                weakestDay = FULL_DAY_NAMES[i];
                weakestPlanned = dowPlanned[i];
            }
        }
        if (weakestPlanned == 0) weakestRate = 0;

        put(out, "days", 7);
        put(out, "planned", planned);
        put(out, "done", doneCount);
        put(out, "rate", planned == 0 ? 0 : Math.round(doneCount * 100f / planned));
        put(out, "bestName", bestName);
        put(out, "bestCount", bestCount);
        put(out, "weakestDay", weakestDay);
        put(out, "weakestRate", weakestRate);
        return out;
    }

    /**
     * Milestone badges with unlocked state. Each badge: id, title, desc, unlocked, now, goal.
     */
    public static JSONArray badges(JSONArray all) {
        int totalDone = 0;
        int maxStreak = 0;
        if (all != null) {
            for (int i = 0; i < all.length(); i++) {
                JSONObject h = all.optJSONObject(i);
                if (h == null) continue;
                totalDone += count(h);
                int b = bestStreak(h);
                if (b > maxStreak) maxStreak = b;
            }
        }
        boolean perfect = perfectWeek(all, 120);
        JSONArray out = new JSONArray();
        out.put(badge("first", "첫 걸음", "첫 완료 기록", totalDone >= 1, totalDone, 1));
        out.put(badge("done10", "완료 10회", "누적 10회 완료", totalDone >= 10, totalDone, 10));
        out.put(badge("done50", "완료 50회", "누적 50회 완료", totalDone >= 50, totalDone, 50));
        out.put(badge("streak7", "7일 연속", "한 습관 7일 연속 달성", maxStreak >= 7, maxStreak, 7));
        out.put(badge("streak30", "30일 연속", "한 습관 30일 연속 달성", maxStreak >= 30, maxStreak, 30));
        out.put(badge("streak100", "100일 연속", "한 습관 100일 연속 달성", maxStreak >= 100, maxStreak, 100));
        out.put(badge("perfect", "완벽한 한 주", "7일 내내 예정일 100% 달성", perfect, perfect ? 1 : 0, 1));
        return out;
    }

    static JSONObject badge(String id, String title, String desc, boolean unlocked, int now, int goal) {
        JSONObject o = new JSONObject();
        put(o, "id", id);
        put(o, "title", title);
        put(o, "desc", desc);
        put(o, "unlocked", unlocked);
        put(o, "now", now);
        put(o, "goal", goal);
        return o;
    }

    static boolean perfectWeek(JSONArray all, int lookbackDays) {
        if (all == null) return false;
        Calendar end = Calendar.getInstance();
        for (int i = 0; i < lookbackDays; i++) {
            if (windowPerfect(all, end)) return true;
            end.add(Calendar.DATE, -1);
        }
        return false;
    }

    static boolean windowPerfect(JSONArray all, Calendar end) {
        if (end == null) return false;
        Calendar c = (Calendar) end.clone();
        c.add(Calendar.DATE, -6);
        int planned = 0, doneCount = 0;
        for (int k = 0; k < 7; k++) {
            String d = dayString(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject h = all.optJSONObject(i);
                if (!active(h) || !scheduled(h, c) || skipped(h, d)) continue;
                planned++;
                if (done(h, d)) doneCount++;
            }
            c.add(Calendar.DATE, 1);
        }
        return planned > 0 && doneCount >= planned;
    }

    // ---------------------------------------------------------------- reminders

    /** (Re)schedules the daily alarm for one habit and clears any earlier one with the same uid. */
    public static void scheduleReminder(Context c, JSONObject h) {
        if (c == null || h == null) return;
        int uid = uidOf(h);
        if (uid <= 0) return;
        cancelReminder(c, uid);
        if (!h.optBoolean("reminder", false)) return;
        if (archived(h)) return;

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

    /**
     * Snoozes a habit reminder by the given number of minutes: a single extra alarm on its own
     * request code, so the daily repeating alarm stays untouched.
     */
    public static void snooze(Context c, JSONObject h, int minutes) {
        if (c == null || h == null) return;
        int uid = uidOf(h);
        if (uid <= 0 || minutes <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_REMINDER);
        i.putExtra("habitUid", uid);
        i.putExtra("snoozed", true);
        PendingIntent pi = PendingIntent.getBroadcast(c, SNOOZE_REQUEST_BASE + uid, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = System.currentTimeMillis() + minutes * 60L * 1000L;
        try {
            am.set(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Exception ignored) {
        }
    }

    /** Cancels the alarm (and any visible notification) that belongs to this habit uid. */
    public static void cancelReminder(Context c, int uid) {
        if (c == null || uid <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            cancelPending(am, c, uid, ALARM_REQUEST_BASE);
            cancelPending(am, c, uid, SNOOZE_REQUEST_BASE);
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

    static void cancelPending(AlarmManager am, Context c, int uid, int base) {
        PendingIntent pi = PendingIntent.getBroadcast(c, base + uid,
                intentFor(c, uid), PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            try {
                am.cancel(pi);
            } catch (Exception ignored) {
            }
            pi.cancel();
        }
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
        scheduleEvening(c);
    }

    static Intent intentFor(Context c, int uid) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_REMINDER);
        i.putExtra("habitUid", uid);
        return i;
    }

    static PendingIntent alarmIntent(Context c, int uid, int flags) {
        return PendingIntent.getBroadcast(c, ALARM_REQUEST_BASE + uid, intentFor(c, uid),
                flags | PendingIntent.FLAG_IMMUTABLE);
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

    // ---------------------------------------------------------------- evening summary

    public static boolean eveningEnabled(Context c) {
        return c != null && p(c).getBoolean(KEY_EVENING_ON, false);
    }

    public static int eveningHour(Context c) {
        return c == null ? DEFAULT_EVENING_HOUR : clamp(p(c).getInt(KEY_EVENING_HOUR, DEFAULT_EVENING_HOUR), 0, 23);
    }

    public static int eveningMinute(Context c) {
        return c == null ? DEFAULT_EVENING_MINUTE : clamp(p(c).getInt(KEY_EVENING_MINUTE, DEFAULT_EVENING_MINUTE), 0, 59);
    }

    /** Stores the evening reminder setting and (re)schedules or cancels its daily alarm. */
    public static void setEvening(Context c, boolean enabled, int hour, int minute) {
        if (c == null) return;
        p(c).edit()
                .putBoolean(KEY_EVENING_ON, enabled)
                .putInt(KEY_EVENING_HOUR, clamp(hour, 0, 23))
                .putInt(KEY_EVENING_MINUTE, clamp(minute, 0, 59))
                .apply();
        scheduleEvening(c);
    }

    /** Registers the daily evening summary alarm (21:00 by default) when it is turned on. */
    public static void scheduleEvening(Context c) {
        if (c == null) return;
        cancelEvening(c);
        if (!eveningEnabled(c)) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_EVENING);
        PendingIntent pi = PendingIntent.getBroadcast(c, EVENING_REQUEST, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Calendar at = Calendar.getInstance();
        at.set(Calendar.HOUR_OF_DAY, eveningHour(c));
        at.set(Calendar.MINUTE, eveningMinute(c));
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        if (at.getTimeInMillis() <= System.currentTimeMillis()) at.add(Calendar.DATE, 1);
        try {
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY, pi);
        } catch (Exception e) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
            } catch (Exception ignored) {
            }
        }
    }

    public static void cancelEvening(Context c) {
        if (c == null) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_EVENING);
        PendingIntent pi = PendingIntent.getBroadcast(c, EVENING_REQUEST, i,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            try {
                am.cancel(pi);
            } catch (Exception ignored) {
            }
            pi.cancel();
        }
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
            put(h, "mode", modeOf(src));
            put(h, "target", targetOf(src));
            put(h, "timerMin", timerMinutes(src));
            put(h, "slot", slotOf(src));
            put(h, "category", categoryOf(src));
            put(h, "color", colorOf(src));
            put(h, "archived", src.optBoolean("archived", false));
            put(h, "skips", sanitizeHistory(src.optJSONArray("skips")));
            put(h, "memos", sanitizeMemos(src.optJSONObject("memos")));
            put(h, "progress", sanitizeProgress(src.optJSONObject("progress")));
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
