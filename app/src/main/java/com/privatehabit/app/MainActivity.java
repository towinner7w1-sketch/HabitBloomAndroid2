package com.privatehabit.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * HabitBloom home screen: today's habits, calendar heatmap, statistics and backup settings.
 *
 * Everything is drawn with the plain Android SDK (no AndroidX/Material) so the project keeps
 * building with a single dependency free module on minSdk 23.
 */
public class MainActivity extends Activity {

    static final int REQ_EXPORT = 41;
    static final int REQ_IMPORT = 42;
    static final int REQ_NOTIFICATIONS = 9;

    static final int M = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int W = ViewGroup.LayoutParams.WRAP_CONTENT;

    final int GREEN = Color.rgb(48, 132, 94);
    final int GREEN_DARK = Color.rgb(31, 88, 62);
    final int GREEN_SOFT = Color.rgb(231, 242, 234);
    final int GREEN_LINE = Color.rgb(197, 224, 205);
    final int INK = Color.rgb(39, 55, 47);
    final int MUTED = Color.rgb(112, 127, 118);
    final int BG = Color.rgb(250, 248, 244);
    final int CARD = Color.WHITE;
    final int REST = Color.rgb(244, 242, 237);

    JSONArray habits;
    Calendar shown;
    String tab = "오늘";
    LinearLayout body;
    int focusUid = -1;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        habits = HabitStore.load(this);
        shown = Calendar.getInstance();
        // 재부팅·업데이트·앱 재실행 어느 경우에도 알림이 살아 있도록 매번 정리 후 재등록한다.
        HabitStore.rescheduleAll(this);
        styleWindow();
        readIntent(getIntent());
        askNotificationPermission();
        draw();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIntent(intent);
        tab = "오늘";
        draw();
    }

    @Override
    public void onBackPressed() {
        if (!"오늘".equals(tab)) {
            tab = "오늘";
            draw();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQ_NOTIFICATIONS) draw();
    }

    void readIntent(Intent intent) {
        if (intent == null) return;
        int uid = intent.getIntExtra("habitUid", -1);
        if (uid > 0) focusUid = uid;
    }

    void styleWindow() {
        Window w = getWindow();
        try {
            w.setBackgroundDrawable(new ColorDrawable(BG));
        } catch (Exception ignored) {
        }
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(BG);
            w.setNavigationBarColor(BG);
        }
        if (Build.VERSION.SDK_INT >= 23) {
            View decor = w.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
        }
    }

    // ------------------------------------------------------------------ small helpers

    int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    GradientDrawable round(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    GradientDrawable roundStroke(int fill, float radiusDp, int stroke, float strokeDp) {
        GradientDrawable g = round(fill, radiusDp);
        g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    TextView tx(String text, float size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    LinearLayout.LayoutParams lp(int width, int height, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.topMargin = top;
        return p;
    }

    LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(M, W);
        p.bottomMargin = dp(10);
        return p;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 18));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        return c;
    }

    Button button(String label, int fill, int textColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(textColor);
        b.setBackground(round(fill, 14));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setMinimumHeight(dp(44));
        return b;
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    void save() {
        HabitStore.save(this, habits);
        HabitWidget.refresh(this);
    }

    // ------------------------------------------------------------------ frame

    void draw() {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setBackgroundColor(BG);
        sc.setClipToPadding(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(16), dp(18), dp(28));
        sc.addView(page, new ScrollView.LayoutParams(M, W));

        page.addView(headerBlock());
        page.addView(tabBar(), lp(M, W, dp(14)));

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        page.addView(body, lp(M, W, dp(16)));

        if ("오늘".equals(tab)) todayView();
        else if ("달력".equals(tab)) calendarView();
        else if ("통계".equals(tab)) statsView();
        else settingsView();

        setContentView(sc);
    }

    LinearLayout headerBlock() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);

        TextView logo = tx("habit bloom  ✿", 12, GREEN);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setLetterSpacing(0.08f);
        head.addView(logo);

        TextView title = tx(headerTitle(), 24, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, lp(M, W, dp(8)));

        TextView sub = tx(headerSubtitle(), 12, MUTED);
        head.addView(sub, lp(M, W, dp(4)));
        return head;
    }

    String headerTitle() {
        if ("오늘".equals(tab)) return "오늘, 나를 위한 작은 습관";
        if ("달력".equals(tab)) return "달력으로 보는 기록";
        if ("통계".equals(tab)) return "쌓여 가는 나의 기록";
        return "설정과 백업";
    }

    String headerSubtitle() {
        String date = new SimpleDateFormat("yyyy년 M월 d일 EEEE", Locale.KOREA).format(new Date());
        if ("오늘".equals(tab)) return date;
        if ("달력".equals(tab)) return "날짜를 누르면 그날의 습관을 볼 수 있어요";
        if ("통계".equals(tab)) return "현재 연속과 최장 연속을 구분해서 보여 드려요";
        return "기록은 이 기기 안에만 저장됩니다";
    }

    LinearLayout tabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(round(GREEN_SOFT, 18));
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));

        String[] tabs = {"오늘", "달력", "통계", "설정"};
        for (final String name : tabs) {
            boolean on = name.equals(tab);
            TextView t = tx(name, 13, on ? Color.WHITE : GREEN_DARK);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            if (on) {
                t.setBackground(round(GREEN, 14));
                t.setTypeface(Typeface.DEFAULT_BOLD);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, W, 1f);
            p.setMargins(dp(2), 0, dp(2), 0);
            bar.addView(t, p);
            t.setOnClickListener(v -> {
                tab = name;
                focusUid = -1;
                draw();
            });
        }
        return bar;
    }

    TextView sectionTitle(String title, int count) {
        TextView t = tx(count > 0 ? title + "  " + count : title, 14, INK);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(14), 0, dp(8));
        return t;
    }

    TextView note(String text) {
        TextView t = tx(text, 11, MUTED);
        t.setPadding(0, dp(10), 0, dp(4));
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    void emptyCard() {
        LinearLayout c = card();
        TextView t = tx("아직 등록된 습관이 없어요", 15, INK);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(t);
        c.addView(tx("작은 습관 하나부터 시작해 보세요. 아래 버튼으로 바로 추가할 수 있어요.", 12, MUTED),
                lp(M, W, dp(6)));
        body.addView(c, cardLp());
    }

    // ------------------------------------------------------------------ 오늘 탭

    void todayView() {
        final String today = HabitStore.today();
        Calendar now = Calendar.getInstance();

        int planned = 0;
        int donePlanned = 0;
        List<JSONObject> todayHabits = new ArrayList<JSONObject>();
        List<JSONObject> restHabits = new ArrayList<JSONObject>();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null) continue;
            if (HabitStore.scheduled(h, now)) {
                planned++;
                todayHabits.add(h);
                if (HabitStore.done(h, today)) donePlanned++;
            } else {
                restHabits.add(h);
            }
        }
        int pct = planned == 0 ? 0 : Math.round(donePlanned * 100f / planned);

        LinearLayout progressCard = card();
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(tx("오늘의 달성률", 11, MUTED));
        TextView big = tx(pct + "%", 30, GREEN);
        big.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(big);
        top.addView(left, new LinearLayout.LayoutParams(0, W, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView ratio = tx(donePlanned + " / " + planned, 16, INK);
        ratio.setTypeface(Typeface.DEFAULT_BOLD);
        right.addView(ratio);
        right.addView(tx("예정 습관 완료", 11, MUTED));
        top.addView(right);
        progressCard.addView(top);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(pct);
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.rgb(228, 236, 229)));
        progressCard.addView(bar, lp(M, dp(8), dp(12)));
        body.addView(progressCard, cardLp());

        if (habits.length() == 0) {
            emptyCard();
        } else {
            body.addView(sectionTitle("오늘 예정", todayHabits.size()));
            if (todayHabits.isEmpty()) {
                body.addView(note("오늘은 예정된 습관이 없어요. 마음 편히 쉬어 가세요."));
            }
            for (JSONObject h : todayHabits) addHabitRow(h, true);

            if (!restHabits.isEmpty()) {
                body.addView(sectionTitle("오늘은 쉬는 날", restHabits.size()));
                for (JSONObject h : restHabits) addHabitRow(h, false);
            }
        }

        Button add = button("+  습관 추가", GREEN, Color.WHITE);
        body.addView(add, lp(M, W, dp(16)));
        add.setOnClickListener(v -> habitDialog(0));

        TextView hint = note("습관 카드를 길게 누르면 수정하거나 삭제할 수 있어요. "
                + "'쉬는 날' 습관은 오늘 달성률에 포함되지 않습니다.");
        body.addView(hint);
    }

    void addHabitRow(final JSONObject h, final boolean isToday) {
        final int uid = HabitStore.uidOf(h);
        final String today = HabitStore.today();
        final boolean done = HabitStore.done(h, today);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        int fill = isToday ? (done ? GREEN_SOFT : CARD) : REST;
        if (focusUid == uid) {
            row.setBackground(roundStroke(fill, 16, GREEN, 1.4f));
        } else {
            row.setBackground(round(fill, 16));
        }

        if (isToday) {
            CheckBox cb = new CheckBox(this);
            cb.setButtonTintList(ColorStateList.valueOf(GREEN));
            cb.setChecked(done);
            cb.setOnClickListener(v -> toggleToday(uid));
            row.addView(cb, new LinearLayout.LayoutParams(W, W));
        } else {
            View dot = new View(this);
            dot.setBackground(round(GREEN_LINE, 5));
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
            dotLp.setMargins(dp(6), dp(4), dp(8), dp(4));
            row.addView(dot, dotLp);
        }

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(8), 0, dp(8), 0);

        TextView name = tx(h.optString("name"), 15, isToday && done ? MUTED : INK);
        if (isToday && done) name.setPaintFlags(name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        mid.addView(name);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = tx(HabitStore.daysLabel(h), 10, GREEN_DARK);
        badge.setBackground(round(isToday && done ? Color.WHITE : GREEN_SOFT, 8));
        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
        meta.addView(badge);

        TextView streak = tx("  🔥 " + HabitStore.streak(h) + "일", 11, MUTED);
        meta.addView(streak);
        mid.addView(meta, lp(M, W, dp(4)));
        row.addView(mid, new LinearLayout.LayoutParams(0, W, 1f));

        if (isToday) {
            row.setOnClickListener(v -> toggleToday(uid));
        }
        row.setOnLongClickListener(v -> {
            habitMenu(uid);
            return true;
        });
        body.addView(row, cardLp());
    }

    void toggleToday(int uid) {
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        HabitStore.toggle(h, HabitStore.today());
        save();
        focusUid = -1;
        draw();
    }

    void habitMenu(final int uid) {
        final JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        new AlertDialog.Builder(this)
                .setTitle(h.optString("name"))
                .setItems(new String[]{"수정", "삭제"}, (d, which) -> {
                    if (which == 0) habitDialog(uid);
                    else confirmDelete(uid);
                })
                .show();
    }

    void confirmDelete(final int uid) {
        final JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        new AlertDialog.Builder(this)
                .setTitle("습관 삭제")
                .setMessage("'" + h.optString("name") + "' 습관과 그 기록을 삭제할까요?")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제", (d, w) -> {
                    // 삭제되는 습관의 알람과 알림을 먼저 정확히 취소한다.
                    HabitStore.cancelReminder(MainActivity.this, uid);
                    JSONArray next = new JSONArray();
                    for (int i = 0; i < habits.length(); i++) {
                        JSONObject cur = habits.optJSONObject(i);
                        if (cur != null && HabitStore.uidOf(cur) == uid) continue;
                        next.put(cur);
                    }
                    habits = next;
                    save();
                    toast("습관을 삭제했어요.");
                    draw();
                })
                .show();
    }

    // ------------------------------------------------------------------ 습관 추가/수정

    void habitDialog(int uid) {
        final boolean isNew = uid <= 0;
        final int editUid = uid;
        JSONObject found = isNew ? new JSONObject() : HabitStore.findByUid(habits, uid);
        if (found == null) return;
        final JSONObject old = found;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), dp(0));

        box.addView(tx("습관 이름", 11, MUTED));
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("예) 물 2L 마시기");
        name.setText(old.optString("name", ""));
        name.setTextSize(16);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(name);

        box.addView(tx("반복 요일", 11, MUTED), lp(M, W, dp(12)));

        final char[] days = HabitStore.normalizeDays(old.optString("days", HabitStore.DEFAULT_DAYS)).toCharArray();
        final TextView[] chips = new TextView[7];
        LinearLayout daysRow = new LinearLayout(this);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        daysRow.setPadding(0, dp(6), 0, 0);

        final Runnable paint = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < chips.length; i++) {
                    boolean on = days[i] == '1';
                    TextView t = chips[i];
                    if (t == null) continue;
                    t.setBackground(round(on ? GREEN : Color.rgb(240, 243, 239), 10));
                    t.setTextColor(on ? Color.WHITE : MUTED);
                    t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
        };

        for (int i = 0; i < 7; i++) {
            final int k = i;
            TextView t = tx(HabitStore.DAY_NAMES[i], 13, MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            t.setOnClickListener(v -> {
                days[k] = days[k] == '1' ? '0' : '1';
                paint.run();
            });
            chips[i] = t;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, W, 1f);
            p.setMargins(dp(2), 0, dp(2), 0);
            daysRow.addView(t, p);
        }
        box.addView(daysRow);

        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setPadding(0, dp(8), 0, 0);
        final String[] presetLabels = {"매일", "평일", "주말"};
        final String[] presetDays = {"1111111", "1111100", "0000011"};
        for (int i = 0; i < presetLabels.length; i++) {
            final String value = presetDays[i];
            TextView t = tx(presetLabels[i], 11, GREEN_DARK);
            t.setGravity(Gravity.CENTER);
            t.setBackground(round(GREEN_SOFT, 10));
            t.setPadding(dp(10), dp(5), dp(10), dp(5));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(W, W);
            p.setMargins(0, 0, dp(6), 0);
            t.setOnClickListener(v -> {
                for (int j = 0; j < 7; j++) days[j] = value.charAt(j);
                paint.run();
            });
            presets.addView(t, p);
        }
        box.addView(presets);
        paint.run();

        final CheckBox reminder = new CheckBox(this);
        reminder.setText("이 습관 알림 받기");
        reminder.setTextSize(14);
        reminder.setTextColor(INK);
        reminder.setButtonTintList(ColorStateList.valueOf(GREEN));
        reminder.setChecked(old.optBoolean("reminder", false));
        box.addView(reminder, lp(M, W, dp(10)));

        final int[] hhmm = {old.optInt("hour", 9), old.optInt("minute", 0)};
        final Button time = button(String.format(Locale.KOREA, "알림 시간  %02d:%02d", hhmm[0], hhmm[1]),
                GREEN_SOFT, GREEN_DARK);
        box.addView(time, lp(M, W, dp(6)));
        time.setOnClickListener(v -> new TimePickerDialog(this, (view, hh, mm) -> {
            hhmm[0] = hh;
            hhmm[1] = mm;
            time.setText(String.format(Locale.KOREA, "알림 시간  %02d:%02d", hh, mm));
        }, hhmm[0], hhmm[1], true).show());

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(isNew ? "새 습관" : "습관 수정");
        builder.setView(scroll);
        builder.setNegativeButton("취소", null);
        builder.setPositiveButton("저장", null);
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = name.getText().toString().trim();
            if (title.length() == 0) {
                name.setError("습관 이름을 입력하세요");
                name.requestFocus();
                return;
            }
            String daysText = new String(days);
            if (daysText.indexOf('1') < 0) {
                toast("요일을 하나 이상 선택하세요.");
                return;
            }
            try {
                boolean created = false;
                JSONObject target = isNew ? null : HabitStore.findByUid(habits, editUid);
                if (target == null) {
                    target = new JSONObject();
                    target.put("uid", HabitStore.nextUid(habits));
                    target.put("history", new JSONArray());
                    habits.put(target);
                    created = true;
                }
                target.put("name", title);
                target.put("days", daysText);
                target.put("reminder", reminder.isChecked());
                target.put("hour", hhmm[0]);
                target.put("minute", hhmm[1]);
                save();
                HabitStore.scheduleReminder(this, target);
                dialog.dismiss();
                focusUid = HabitStore.uidOf(target);
                draw();
                toast(created ? "습관을 추가했어요." : "습관을 저장했어요.");
            } catch (Exception e) {
                toast("저장하지 못했어요: " + e.getMessage());
            }
        }));
        dialog.show();
    }

    // ------------------------------------------------------------------ 달력 탭

    void calendarView() {
        final String today = HabitStore.today();

        LinearLayout head = card();
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), dp(6), dp(6), dp(6));

        TextView prev = navButton("‹");
        final TextView month = tx(new SimpleDateFormat("yyyy년 M월", Locale.KOREA).format(shown.getTime()), 17, INK);
        month.setTypeface(Typeface.DEFAULT_BOLD);
        month.setGravity(Gravity.CENTER);
        TextView next = navButton("›");

        head.addView(prev);
        head.addView(month, new LinearLayout.LayoutParams(0, W, 1f));
        head.addView(next);
        body.addView(head, cardLp());
        prev.setOnClickListener(v -> {
            shown.add(Calendar.MONTH, -1);
            draw();
        });
        next.setOnClickListener(v -> {
            shown.add(Calendar.MONTH, 1);
            draw();
        });
        month.setOnClickListener(v -> {
            shown = Calendar.getInstance();
            draw();
        });

        // 요일 헤더도 날짜 셀과 같은 7등분 가중치로 맞춰 정확히 정렬한다.
        LinearLayout week = new LinearLayout(this);
        week.setOrientation(LinearLayout.HORIZONTAL);
        week.setPadding(0, dp(8), 0, dp(2));
        for (int i = 0; i < 7; i++) {
            int color = MUTED;
            if (i == 5) color = Color.rgb(70, 110, 150);
            else if (i == 6) color = Color.rgb(184, 96, 86);
            TextView t = tx(HabitStore.DAY_NAMES[i], 12, color);
            t.setGravity(Gravity.CENTER);
            week.addView(t, new LinearLayout.LayoutParams(0, W, 1f));
        }
        body.addView(week);

        Calendar first = (Calendar) shown.clone();
        first.set(Calendar.DAY_OF_MONTH, 1);
        int offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        int maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH);

        for (int r = 0; r < 6; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final int dayNum = r * 7 + col - offset + 1;
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, dp(46), 1f);
                cellLp.setMargins(dp(2), dp(2), dp(2), dp(2));

                if (dayNum >= 1 && dayNum <= maxDay) {
                    Calendar d = (Calendar) first.clone();
                    d.set(Calendar.DAY_OF_MONTH, dayNum);
                    final String day = HabitStore.dayString(d);
                    int planned = HabitStore.scheduledCount(habits, d);
                    int doneCount = HabitStore.doneCount(habits, day);
                    boolean isToday = day.equals(today);
                    boolean future = day.compareTo(today) > 0;
                    boolean full = planned > 0 && doneCount >= planned;

                    int fill = 0;
                    if (doneCount > 0) fill = full ? Color.rgb(168, 214, 186) : Color.rgb(228, 241, 231);
                    if (isToday) {
                        cell.setBackground(roundStroke(fill != 0 ? fill : GREEN_SOFT, 12, GREEN, 1.3f));
                    } else if (fill != 0) {
                        cell.setBackground(round(fill, 12));
                    } else if (!future) {
                        cell.setBackground(round(Color.rgb(246, 245, 241), 12));
                    }

                    TextView num = tx(Integer.toString(dayNum), 13, future && doneCount == 0 ? Color.rgb(178, 186, 180) : INK);
                    if (isToday) num.setTypeface(Typeface.DEFAULT_BOLD);
                    cell.addView(num);

                    if (planned > 0) {
                        TextView meta = tx(doneCount + "/" + planned, 8, doneCount > 0 ? GREEN_DARK : MUTED);
                        cell.addView(meta);
                    }
                    cell.setOnClickListener(v -> dayDialog(day));
                }
                line.addView(cell, cellLp);
            }
            body.addView(line);
        }

        body.addView(note("색이 진할수록 그날 예정된 습관을 모두 완료한 날이에요. 날짜를 누르면 그날의 완료/미완료 습관을 확인하고 고칠 수 있습니다."));
    }

    TextView navButton(String label) {
        TextView t = tx(label, 22, GREEN_DARK);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(2), dp(10), dp(2));
        return t;
    }

    void dayDialog(final String day) {
        final Calendar cal = HabitStore.calendarOf(day);
        if (cal == null) return;
        final String today = HabitStore.today();
        final boolean future = day.compareTo(today) > 0;

        int planned = 0;
        int completed = 0;
        final List<JSONObject> items = new ArrayList<JSONObject>();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null) continue;
            boolean isPlanned = HabitStore.scheduled(h, cal);
            boolean isDone = HabitStore.done(h, day);
            if (isPlanned) planned++;
            if (isDone) completed++;
            if (isPlanned || isDone) items.add(h);
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(0));

        TextView summary = tx(planned + "개 예정 · " + completed + "개 완료", 13, GREEN_DARK);
        summary.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(summary);

        if (items.isEmpty()) {
            box.addView(tx("이 날은 예정된 습관도, 기록도 없어요.", 13, MUTED), lp(M, W, dp(10)));
        }

        final AlertDialog[] holder = new AlertDialog[1];
        for (final JSONObject h : items) {
            final boolean isDone = HabitStore.done(h, day);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(10), dp(10), dp(10));
            row.setBackground(round(isDone ? GREEN_SOFT : Color.rgb(246, 245, 241), 12));

            TextView mark = tx(isDone ? "✓" : "○", 15, isDone ? GREEN : MUTED);
            row.addView(mark, new LinearLayout.LayoutParams(dp(22), W));

            TextView name = tx(h.optString("name"), 14, isDone ? GREEN_DARK : INK);
            if (isDone) name.setPaintFlags(name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            row.addView(name, new LinearLayout.LayoutParams(0, W, 1f));

            row.addView(tx(HabitStore.daysLabel(h), 10, MUTED));

            if (!future) {
                row.setOnClickListener(v -> {
                    HabitStore.toggle(h, day);
                    HabitStore.save(this, habits);
                    HabitWidget.refresh(this);
                    if (holder[0] != null) holder[0].dismiss();
                    draw();
                    dayDialog(day);
                });
            }
            box.addView(row, lp(M, W, dp(6)));
        }

        box.addView(note(future ? "아직 오지 않은 날이에요." : "습관을 누르면 그날의 완료를 바꿀 수 있어요."));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(new SimpleDateFormat("M월 d일 (E)", Locale.KOREA).format(cal.getTime()));
        builder.setView(scroll);
        builder.setPositiveButton("닫기", null);
        AlertDialog dialog = builder.create();
        holder[0] = dialog;
        dialog.show();
    }

    // ------------------------------------------------------------------ 통계 탭

    void statsView() {
        final String today = HabitStore.today();
        Calendar now = Calendar.getInstance();
        int planned = 0;
        int donePlanned = 0;
        int records = 0;
        int best = 0;
        String bestName = "";
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null) continue;
            records += HabitStore.count(h);
            if (HabitStore.scheduled(h, now)) {
                planned++;
                if (HabitStore.done(h, today)) donePlanned++;
            }
            int b = HabitStore.bestStreak(h);
            if (b > best) {
                best = b;
                bestName = h.optString("name");
            }
        }
        int pct = planned == 0 ? 0 : Math.round(donePlanned * 100f / planned);

        body.addView(statPair(
                statTile("오늘 달성률", pct + "%"),
                statTile("오늘 완료", donePlanned + " / " + planned)));
        body.addView(statPair(
                statTile("누적 완료 기록", records + "회"),
                statTile("최장 연속 (전체)", best + "일")));

        if (best > 0 && bestName.length() > 0) {
            body.addView(note("가장 길게 이어진 기록은 '" + bestName + "' 습관의 " + best + "일이에요."));
        }

        body.addView(sectionTitle("습관별 기록", habits.length()));
        if (habits.length() == 0) {
            emptyCard();
            return;
        }

        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null) continue;
            LinearLayout c = card();

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = tx(h.optString("name"), 15, INK);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(name, new LinearLayout.LayoutParams(0, W, 1f));
            TextView badge = tx(HabitStore.daysLabel(h), 10, GREEN_DARK);
            badge.setBackground(round(GREEN_SOFT, 8));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            top.addView(badge);
            c.addView(top);

            LinearLayout nums = new LinearLayout(this);
            nums.setOrientation(LinearLayout.HORIZONTAL);
            nums.setPadding(0, dp(10), 0, 0);
            nums.addView(statMini("완료", HabitStore.count(h) + "회"), new LinearLayout.LayoutParams(0, W, 1f));
            nums.addView(statMini("현재 연속", HabitStore.streak(h) + "일"), new LinearLayout.LayoutParams(0, W, 1f));
            nums.addView(statMini("최장 연속", HabitStore.bestStreak(h) + "일"), new LinearLayout.LayoutParams(0, W, 1f));
            c.addView(nums);

            int rate = HabitStore.recentRate(h, 30);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(rate);
            bar.setProgressTintList(ColorStateList.valueOf(GREEN));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.rgb(232, 238, 233)));
            c.addView(bar, lp(M, dp(6), dp(12)));
            c.addView(tx("최근 30일 예정일 달성률 " + rate + "%", 10, MUTED), lp(M, W, dp(5)));

            body.addView(c, cardLp());
        }
    }

    LinearLayout statTile(String label, String value) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 16));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(tx(label, 10, MUTED));
        TextView v = tx(value, 20, GREEN_DARK);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(v, lp(M, W, dp(4)));
        return c;
    }

    LinearLayout statPair(LinearLayout a, LinearLayout b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, W, 1f);
        p1.setMargins(0, 0, dp(5), dp(10));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, W, 1f);
        p2.setMargins(dp(5), 0, 0, dp(10));
        row.addView(a, p1);
        row.addView(b, p2);
        return row;
    }

    LinearLayout statMini(String label, String value) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        TextView v = tx(value, 15, INK);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(v);
        c.addView(tx(label, 10, MUTED));
        return c;
    }

    // ------------------------------------------------------------------ 설정 탭

    void settingsView() {
        LinearLayout privacy = card();
        TextView pTitle = tx("내 기록은 이 기기 안에만 저장돼요", 14, INK);
        pTitle.setTypeface(Typeface.DEFAULT_BOLD);
        privacy.addView(pTitle);
        privacy.addView(tx("계정도, 서버도, 인터넷 권한도 쓰지 않습니다. 앱을 지우면 기록도 함께 사라지니 가끔 백업해 주세요.",
                11, MUTED), lp(M, W, dp(6)));
        body.addView(privacy, cardLp());

        body.addView(sectionTitle("알림", 0));
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            LinearLayout c = card();
            TextView t = tx("알림 권한이 꺼져 있어요", 14, INK);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            c.addView(t);
            c.addView(tx("설정한 시간에 습관 알림을 받으려면 알림 권한을 허용해 주세요.", 11, MUTED), lp(M, W, dp(6)));
            Button grant = button("알림 권한 허용", GREEN, Color.WHITE);
            c.addView(grant, lp(M, W, dp(10)));
            grant.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
                }
            });
            body.addView(c, cardLp());
        } else {
            body.addView(note("알림은 습관별로 정한 시간에 하루 한 번 울리고, 이미 완료한 날이나 예정이 아닌 요일에는 울리지 않아요. 기기를 재부팅해도 자동으로 다시 등록됩니다."));
        }

        body.addView(sectionTitle("백업", habits.length()));
        Button export = button("백업 파일 내보내기 (JSON)", GREEN, Color.WHITE);
        body.addView(export, lp(M, W, dp(8)));
        export.setOnClickListener(v -> exportBackup());

        Button importButton = button("백업 파일 가져오기", GREEN_SOFT, GREEN_DARK);
        body.addView(importButton, lp(M, W, dp(8)));
        importButton.setOnClickListener(v -> importBackup());

        body.addView(note("가져오기는 지금 기록을 백업 파일 내용으로 바꿉니다. 습관 알림도 함께 복원되고, 예전 형식(uid 없는) 파일도 자동으로 보정합니다."));

        body.addView(sectionTitle("정보", 0));
        LinearLayout info = card();
        TextView iTitle = tx("HabitBloom 2.0", 14, INK);
        iTitle.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(iTitle);
        info.addView(tx("Android 6.0(API 23) 이상 · 외부 라이브러리 없이 기본 SDK만 사용", 11, MUTED),
                lp(M, W, dp(6)));
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (version != null && version.length() > 0) info.addView(tx("버전 " + version, 11, MUTED));
        } catch (Exception ignored) {
        }
        body.addView(info, cardLp());
    }

    // ------------------------------------------------------------------ 백업

    void exportBackup() {
        try {
            HabitStore.save(this, habits);
            String fileName = "HabitBloom-backup-"
                    + new SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(new Date()) + ".json";
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(i, REQ_EXPORT);
        } catch (ActivityNotFoundException e) {
            toast("파일 저장 화면을 열 수 없어요.");
        } catch (Exception e) {
            toast("내보내기를 시작하지 못했어요: " + e.getMessage());
        }
    }

    void importBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            // 일부 파일 선택기는 .json을 octet-stream으로 알려 주므로 */*로 열고 MIME을 함께 알려 준다.
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(i, REQ_IMPORT);
        } catch (ActivityNotFoundException e) {
            toast("파일 선택 화면을 열 수 없어요.");
        } catch (Exception e) {
            toast("가져오기를 시작하지 못했어요: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == REQ_EXPORT) doExport(uri);
        else if (request == REQ_IMPORT) doImport(uri);
    }

    void doExport(Uri uri) {
        OutputStream out = null;
        try {
            out = getContentResolver().openOutputStream(uri, "wt");
            if (out == null) throw new IllegalStateException("파일을 열 수 없습니다");
            out.write(habits.toString(2).getBytes("UTF-8"));
            out.flush();
            toast("백업 파일을 저장했어요.");
        } catch (Exception e) {
            toast("저장하지 못했어요: " + e.getMessage());
        } finally {
            closeQuietly(out);
        }
    }

    void doImport(Uri uri) {
        String text;
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new IllegalStateException("파일을 열 수 없습니다");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) > 0) buffer.write(chunk, 0, read);
            text = new String(buffer.toByteArray(), "UTF-8");
        } catch (Exception e) {
            toast("파일을 읽지 못했어요: " + e.getMessage());
            return;
        } finally {
            closeQuietly(in);
        }

        JSONArray raw = parseBackup(text);
        if (raw == null) {
            toast("백업 형식이 아니에요. HabitBloom JSON 파일을 선택해 주세요.");
            return;
        }
        final JSONArray imported = HabitStore.sanitizeImport(raw);
        if (imported.length() == 0) {
            toast("가져올 습관이 없어요. (이름이 있는 습관만 가져옵니다)");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("백업 가져오기")
                .setMessage("습관 " + imported.length() + "개를 가져옵니다.\n지금 기록(" + habits.length()
                        + "개)은 이 내용으로 바뀝니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("가져오기", (d, w) -> applyImport(imported))
                .show();
    }

    JSONArray parseBackup(String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.length() > 0 && trimmed.charAt(0) == '\ufeff') trimmed = trimmed.substring(1).trim();
        if (trimmed.length() == 0) return null;
        try {
            return new JSONArray(trimmed);
        } catch (Exception ignored) {
        }
        try {
            JSONObject wrapper = new JSONObject(trimmed);
            JSONArray array = wrapper.optJSONArray("items");
            if (array == null) array = wrapper.optJSONArray("habits");
            return array;
        } catch (Exception ignored) {
            return null;
        }
    }

    void applyImport(JSONArray imported) {
        try {
            for (int i = 0; i < habits.length(); i++) {
                HabitStore.cancelReminder(this, HabitStore.uidOf(habits.optJSONObject(i)));
            }
            habits = imported;
            save();
            HabitStore.rescheduleAll(this);
            focusUid = -1;
            tab = "오늘";
            draw();
            toast(imported.length() + "개의 습관을 복원했어요.");
        } catch (Exception e) {
            toast("가져오지 못했어요: " + e.getMessage());
        }
    }

    void closeQuietly(Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Exception ignored) {
        }
    }
}
