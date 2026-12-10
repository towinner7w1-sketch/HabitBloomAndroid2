package com.privatehabit.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * HabitBloom home screen: today's habits, calendar heatmap, statistics and backup settings.
 *
 * Everything is drawn with the plain Android SDK (no AndroidX/Material) so the project keeps
 * building with a single dependency free module on minSdk 23. Colours come from res/values and
 * res/values-night, so the whole screen follows the system dark mode.
 */
public class MainActivity extends Activity {

    static final int REQ_EXPORT = 41;
    static final int REQ_IMPORT = 42;
    static final int REQ_NOTIFICATIONS = 9;

    static final int M = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int W = ViewGroup.LayoutParams.WRAP_CONTENT;

    // Theme colours, resolved from resources so values-night can swap them for dark mode.
    int BG;
    int CARD;
    int REST;
    int INK;
    int MUTED;
    int GREEN;
    int GREEN_DARK;
    int GREEN_SOFT;
    int GREEN_LINE;
    int BAR_BG;
    int CHIP_BG;
    int TRACK;
    int HEAT_FULL;
    int HEAT_PART;
    int SAT;
    int SUN;
    int FUTURE_TEXT;
    int ON_ACCENT;
    final int[] ACCENTS = new int[HabitStore.ACCENT_COUNT];

    JSONArray habits;
    Calendar shown;
    String tab = "오늘";
    String todayFilter = "전체";
    LinearLayout body;
    int focusUid = -1;

    // One running timer at a time (kept in memory, persisted on pause/stop/complete).
    int timerUid = -1;
    long timerStartedAt = 0;
    int timerBaseSec = 0;
    TextView timerText;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            onTimerTick();
        }
    };

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        loadColors();
        habits = HabitStore.load(this);
        shown = Calendar.getInstance();
        // 재부팅·업데이트·앱 재실행 어느 경우에도 알림이 살아 있도록 매번 정리 후 재등록한다.
        HabitStore.rescheduleAll(this);
        readIntent(getIntent());
        askNotificationPermission();
        // 창 스타일은 draw() 안에서 setContentView 로 DecorView 가 만들어진 뒤에 적용한다.
        // (onCreate 초반에는 PhoneWindow.mDecor 가 null 이라 getInsetsController() 가 NPE)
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
    protected void onStop() {
        super.onStop();
        // 타이머는 앱이 화면에서 벗어나도 계속 흐르되, 진행 값을 잃지 않도록 저장해 둔다.
        persistTimer();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(timerTick);
        super.onDestroy();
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

    void loadColors() {
        BG = col(R.color.hb_bg);
        CARD = col(R.color.hb_card);
        REST = col(R.color.hb_rest);
        INK = col(R.color.hb_ink);
        MUTED = col(R.color.hb_muted);
        GREEN = col(R.color.hb_green);
        GREEN_DARK = col(R.color.hb_green_dark);
        GREEN_SOFT = col(R.color.hb_green_soft);
        GREEN_LINE = col(R.color.hb_green_line);
        BAR_BG = col(R.color.hb_bar_bg);
        CHIP_BG = col(R.color.hb_chip_bg);
        TRACK = col(R.color.hb_track);
        HEAT_FULL = col(R.color.hb_heat_full);
        HEAT_PART = col(R.color.hb_heat_part);
        SAT = col(R.color.hb_sat);
        SUN = col(R.color.hb_sun);
        FUTURE_TEXT = col(R.color.hb_future_text);
        ON_ACCENT = col(R.color.hb_on_accent);
        ACCENTS[0] = col(R.color.hb_accent0);
        ACCENTS[1] = col(R.color.hb_accent1);
        ACCENTS[2] = col(R.color.hb_accent2);
        ACCENTS[3] = col(R.color.hb_accent3);
        ACCENTS[4] = col(R.color.hb_accent4);
        ACCENTS[5] = col(R.color.hb_accent5);
        ACCENTS[6] = col(R.color.hb_accent6);
        ACCENTS[7] = col(R.color.hb_accent7);
    }

    int col(int resId) {
        return getResources().getColor(resId, getTheme());
    }

    boolean night() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    int accentOf(JSONObject h) {
        int index = HabitStore.colorOf(h);
        if (index < 0 || index >= ACCENTS.length) index = 0;
        return ACCENTS[index];
    }

    /** accent 색을 배경으로 쓸 때 쓰는 옅은 버전(알파만 낮춘다). */
    int tint(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    void readIntent(Intent intent) {
        if (intent == null) return;
        int uid = intent.getIntExtra("habitUid", -1);
        if (uid > 0) focusUid = uid;
    }

    void styleWindow() {
        Window w = getWindow();
        if (w == null) return;
        // PhoneWindow.mDecor 는 setContentView 전까지 null 이고, 그 상태에서
        // getInsetsController() 를 부르면 NPE 가 난다. 먼저 getDecorView() 로 DecorView 를
        // 확보해 두고, 확보하지 못하면 창 장식에 손대지 않고 돌아간다.
        View decor = null;
        try {
            decor = w.getDecorView();
        } catch (Exception ignored) {
        }
        try {
            w.setBackgroundDrawable(new ColorDrawable(BG));
        } catch (Exception ignored) {
        }
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(BG);
            w.setNavigationBarColor(BG);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // Android 15(targetSdk 35)는 엣지투엣지를 강제하므로 직접 인셋을 처리한다.
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController ctl = null;
            try {
                ctl = w.getInsetsController();
            } catch (Exception ignored) {
            }
            if (ctl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctl.setSystemBarsAppearance(night() ? 0 : mask, mask);
            }
        } else if (decor != null) {
            int flags = decor.getSystemUiVisibility();
            flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if (Build.VERSION.SDK_INT >= 21) flags |= View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!night()) {
                if (Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /**
     * 상단 상태바(시계·배터리)와 하단 내비게이션/제스처 영역을 피하도록 시스템 바 인셋만큼
     * 루트 뷰에 여백을 준다. Android 10 이하에서는 systemWindowInset*, 11 이상에서는
     * WindowInsets.Type.systemBars() 를 사용한다.
     */
    void applyInsets(final View root) {
        final int baseLeft = root.getPaddingLeft();
        final int baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight();
        final int baseBottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int left = 0, top = 0, right = 0, bottom = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout());
                    left = bars.left;
                    top = bars.top;
                    right = bars.right;
                    bottom = bars.bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(baseLeft + left, baseTop + top, baseRight + right, baseBottom + bottom);
                return insets;
            }
        });
        root.requestApplyInsets();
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
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        return b;
    }

    /** 알약 모양의 작은 버튼(횟수 −/+, 타이머 시작/일시정지 등). */
    TextView pill(String label, int accent, boolean filled) {
        TextView t = tx(label, 13, filled ? ON_ACCENT : accent);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(round(filled ? accent : tint(accent, 40), 12));
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        return t;
    }

    TextView chip(String label, boolean on, int accent) {
        TextView t = tx(label, 12, on ? ON_ACCENT : GREEN_DARK);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(on ? accent : CHIP_BG, 12));
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        if (on) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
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
        // 인셋만큼 준 여백 밖으로 내용이 흘러나와 상태바와 겹치지 않도록 클립한다.
        sc.setClipToPadding(true);
        sc.setPadding(dp(18), dp(10), dp(18), dp(24));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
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
        applyInsets(sc);
        // setContentView 로 DecorView 가 만들어진 뒤에야 시스템 바 모양을 안전하게 바꿀 수 있다.
        styleWindow();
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
        if ("통계".equals(tab)) return "주간 리포트와 달성 뱃지를 함께 봐요";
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
            TextView t = tx(name, 13, on ? ON_ACCENT : GREEN_DARK);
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
        List<JSONObject> active = HabitStore.activeList(habits);

        int planned = 0;
        int donePlanned = 0;
        for (JSONObject h : active) {
            if (!HabitStore.scheduled(h, now)) continue;
            // 오늘을 면제한 습관은 달성률의 분모에서도 뺀다.
            if (HabitStore.skipped(h, today)) continue;
            planned++;
            if (HabitStore.done(h, today)) donePlanned++;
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
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(BAR_BG));
        progressCard.addView(bar, lp(M, dp(8), dp(12)));
        body.addView(progressCard, cardLp());

        if (active.isEmpty()) {
            emptyCard();
        } else {
            body.addView(filterBar(active), lp(M, W, dp(4)));

            boolean anyRow = false;
            for (String slot : HabitStore.SLOTS) {
                List<JSONObject> group = new ArrayList<JSONObject>();
                for (JSONObject h : active) {
                    if (!HabitStore.scheduled(h, now)) continue;
                    if (!HabitStore.slotOf(h).equals(slot)) continue;
                    if (!matchesFilter(h)) continue;
                    group.add(h);
                }
                if (group.isEmpty()) continue;
                anyRow = true;
                body.addView(sectionTitle(slotIcon(slot) + " " + slot, group.size()));
                for (JSONObject h : group) addHabitRow(h, true);
            }

            List<JSONObject> rest = new ArrayList<JSONObject>();
            for (JSONObject h : active) {
                if (HabitStore.scheduled(h, now)) continue;
                if (!matchesFilter(h)) continue;
                rest.add(h);
            }
            if (!rest.isEmpty()) {
                body.addView(sectionTitle("오늘은 쉬는 날", rest.size()));
                for (JSONObject h : rest) addHabitRow(h, false);
            }
            if (!anyRow && rest.isEmpty()) {
                body.addView(note("이 조건에 맞는 습관이 없어요. 위의 필터를 '전체'로 바꿔 보세요."));
            }
        }

        Button add = button("+  습관 추가", GREEN, ON_ACCENT);
        body.addView(add, lp(M, W, dp(16)));
        add.setOnClickListener(v -> habitDialog(0));

        if (HabitStore.archivedCount(habits) > 0) {
            Button archive = button("보관함 보기  " + HabitStore.archivedCount(habits) + "개", GREEN_SOFT, GREEN_DARK);
            body.addView(archive, lp(M, W, dp(8)));
            archive.setOnClickListener(v -> {
                tab = "설정";
                draw();
            });
        }

        TextView hint = note("습관 카드를 길게 누르면 수정·메모·건너뛰기·순서 변경·보관·삭제를 할 수 있어요. "
                + "'쉬는 날' 습관은 오늘 달성률에 포함되지 않습니다.");
        body.addView(hint);
    }

    String slotIcon(String slot) {
        if ("아침".equals(slot)) return "🌅";
        if ("오후".equals(slot)) return "☀️";
        if ("저녁".equals(slot)) return "🌙";
        return "🕒";
    }

    boolean matchesFilter(JSONObject h) {
        String f = todayFilter;
        if (f == null || f.length() == 0 || "전체".equals(f)) return true;
        if (f.startsWith("#")) return f.substring(1).equals(HabitStore.categoryOf(h));
        return f.equals(HabitStore.slotOf(h));
    }

    View filterBar(List<JSONObject> active) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, 0);
        hs.addView(row);

        Set<String> slots = new LinkedHashSet<String>();
        Set<String> cats = new LinkedHashSet<String>();
        for (JSONObject h : active) {
            slots.add(HabitStore.slotOf(h));
            String c = HabitStore.categoryOf(h);
            if (c.length() > 0) cats.add(c);
        }

        row.addView(filterChip("전체", "전체"));
        for (String slot : HabitStore.SLOTS) {
            if (slots.contains(slot)) row.addView(filterChip(slot, slot));
        }
        for (String c : cats) row.addView(filterChip("#" + c, "#" + c));
        return hs;
    }

    View filterChip(final String label, final String value) {
        final boolean on = todayFilter.equals(value);
        TextView t = tx(label, 12, on ? ON_ACCENT : GREEN_DARK);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(on ? GREEN : CHIP_BG, 12));
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        if (on) t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(W, W);
        p.rightMargin = dp(6);
        t.setLayoutParams(p);
        t.setOnClickListener(v -> {
            todayFilter = value;
            draw();
        });
        return t;
    }

    void addHabitRow(final JSONObject h, final boolean isToday) {
        final int uid = HabitStore.uidOf(h);
        final String today = HabitStore.today();
        final boolean done = HabitStore.done(h, today);
        final boolean skipped = HabitStore.skipped(h, today);
        final int accent = accentOf(h);
        int fill = isToday ? (done ? GREEN_SOFT : (skipped ? TRACK : CARD)) : REST;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(9), dp(12), dp(9));
        box.setBackground(focusUid == uid ? roundStroke(fill, 16, accent, 1.6f) : round(fill, 16));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        View strip = new View(this);
        strip.setBackground(round(accent, 3));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(dp(4), dp(32));
        stripLp.rightMargin = dp(10);
        top.addView(strip, stripLp);

        if (isToday) {
            if (skipped) {
                TextView mark = tx("⊘", 18, MUTED);
                mark.setGravity(Gravity.CENTER);
                top.addView(mark, new LinearLayout.LayoutParams(dp(34), dp(34)));
            } else {
                CheckBox cb = new CheckBox(this);
                cb.setButtonTintList(ColorStateList.valueOf(accent));
                cb.setChecked(done);
                cb.setOnClickListener(v -> toggleToday(uid));
                top.addView(cb, new LinearLayout.LayoutParams(W, W));
            }
        } else {
            View dot = new View(this);
            dot.setBackground(round(GREEN_LINE, 5));
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
            dotLp.setMargins(dp(6), dp(4), dp(12), dp(4));
            top.addView(dot, dotLp);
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

        TextView badge = tx(HabitStore.daysLabel(h), 10, accent);
        badge.setBackground(round(tint(accent, 34), 8));
        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
        meta.addView(badge);

        String goal = HabitStore.goalLabel(h);
        if (goal.length() > 0) {
            TextView g = tx(goal, 10, MUTED);
            g.setBackground(round(CHIP_BG, 8));
            g.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(W, W);
            gp.leftMargin = dp(4);
            meta.addView(g, gp);
        }

        TextView streak = tx("  🔥 " + HabitStore.streak(h) + "일", 11, MUTED);
        meta.addView(streak);

        if (skipped) {
            TextView sk = tx("면제", 10, MUTED);
            sk.setBackground(round(CHIP_BG, 8));
            sk.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(W, W);
            sp.leftMargin = dp(6);
            meta.addView(sk, sp);
        }

        String category = HabitStore.categoryOf(h);
        if (category.length() > 0) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(W, W);
            cp.leftMargin = dp(6);
            TextView cat = tx("#" + category, 10, MUTED);
            meta.addView(cat, cp);
        }

        mid.addView(meta, lp(M, W, dp(4)));

        String memo = HabitStore.memo(h, today);
        if (memo.length() > 0) {
            TextView m = tx("📝 " + memo, 11, MUTED);
            m.setPadding(0, dp(4), 0, 0);
            m.setMaxLines(2);
            mid.addView(m);
        }

        top.addView(mid, new LinearLayout.LayoutParams(0, W, 1f));
        box.addView(top, new LinearLayout.LayoutParams(M, W));

        if (isToday && HabitStore.isCount(h)) {
            box.addView(countControls(h, uid, accent), new LinearLayout.LayoutParams(M, W));
        } else if (isToday && HabitStore.isTimer(h)) {
            box.addView(timerControls(h, uid, accent), new LinearLayout.LayoutParams(M, W));
        }

        if (isToday && HabitStore.MODE_CHECK.equals(HabitStore.modeOf(h))) {
            box.setOnClickListener(v -> toggleToday(uid));
        }
        box.setOnLongClickListener(v -> {
            habitMenu(uid);
            return true;
        });
        body.addView(box, cardLp());
    }

    LinearLayout controlsShell() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), 0, 0);
        return row;
    }

    View countControls(final JSONObject h, final int uid, int accent) {
        LinearLayout row = controlsShell();
        TextView minus = pill("−", accent, false);
        TextView value = tx(HabitStore.progress(h, HabitStore.today()) + " / " + HabitStore.targetOf(h), 14, INK);
        value.setGravity(Gravity.CENTER);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        TextView plus = pill("+", accent, false);

        minus.setOnClickListener(v -> bumpCount(uid, -1));
        plus.setOnClickListener(v -> bumpCount(uid, 1));

        row.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(34)));
        row.addView(value, new LinearLayout.LayoutParams(0, W, 1f));
        row.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(34)));
        return row;
    }

    View timerControls(final JSONObject h, final int uid, int accent) {
        LinearLayout row = controlsShell();
        final boolean running = timerUid == uid && timerStartedAt > 0;
        TextView label = tx(timerLabel(h), 15, accent);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        TextView btn = pill(running ? "일시정지" : (HabitStore.done(h, HabitStore.today()) ? "다시" : "시작"), accent, true);
        btn.setOnClickListener(v -> toggleTimer(uid));

        if (running) timerText = label;

        row.addView(label, new LinearLayout.LayoutParams(0, W, 1f));
        row.addView(btn, new LinearLayout.LayoutParams(W, W));
        return row;
    }

    int timerElapsed(JSONObject h) {
        int base = HabitStore.progress(h, HabitStore.today());
        if (timerUid == HabitStore.uidOf(h) && timerStartedAt > 0) {
            base += (int) ((SystemClock.elapsedRealtime() - timerStartedAt) / 1000L);
        }
        return base;
    }

    String timerLabel(JSONObject h) {
        int goal = HabitStore.timerTargetSeconds(h);
        int remain = goal - timerElapsed(h);
        if (remain < 0) remain = 0;
        return clock(remain) + " 남음";
    }

    String clock(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        return String.format(Locale.KOREA, "%02d:%02d", m, s);
    }

    void toggleToday(int uid) {
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        HabitStore.markDone(h, HabitStore.today(), !HabitStore.done(h, HabitStore.today()));
        save();
        focusUid = -1;
        draw();
    }

    void bumpCount(int uid, int delta) {
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null || !HabitStore.isCount(h)) return;
        int target = HabitStore.targetOf(h);
        int before = HabitStore.progress(h, HabitStore.today());
        int value = HabitStore.addProgress(h, HabitStore.today(), delta);
        save();
        focusUid = -1;
        draw();
        if (before < target && value >= target) toast("목표 " + target + "회 달성! 🎉");
    }

    void toggleTimer(int uid) {
        if (timerUid == uid && timerStartedAt > 0) {
            pauseTimer(true);
            return;
        }
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        String today = HabitStore.today();
        if (HabitStore.done(h, today)) {
            // 완료한 타이머를 다시 돌리면 진행 값을 0부터 새로 센다.
            HabitStore.setProgress(h, today, 0);
            save();
        }
        timerUid = uid;
        timerBaseSec = HabitStore.progress(h, today);
        timerStartedAt = SystemClock.elapsedRealtime();
        handler.removeCallbacks(timerTick);
        handler.postDelayed(timerTick, 500);
        draw();
    }

    /** 진행 중인 타이머의 현재 초를 저장만 하고 계속 흐르게 둔다. */
    void persistTimer() {
        if (timerUid <= 0 || timerStartedAt <= 0) return;
        JSONObject h = HabitStore.findByUid(habits, timerUid);
        if (h == null) return;
        int elapsed = timerBaseSec + (int) ((SystemClock.elapsedRealtime() - timerStartedAt) / 1000L);
        HabitStore.setProgress(h, HabitStore.today(), elapsed);
        HabitStore.save(this, habits);
    }

    void pauseTimer(boolean redraw) {
        if (timerUid <= 0 || timerStartedAt <= 0) {
            handler.removeCallbacks(timerTick);
            return;
        }
        JSONObject h = HabitStore.findByUid(habits, timerUid);
        int elapsed = timerBaseSec + (int) ((SystemClock.elapsedRealtime() - timerStartedAt) / 1000L);
        if (h != null) {
            HabitStore.setProgress(h, HabitStore.today(), elapsed);
            HabitStore.save(this, habits);
            HabitWidget.refresh(this);
        }
        timerStartedAt = 0;
        timerUid = -1;
        timerBaseSec = 0;
        timerText = null;
        handler.removeCallbacks(timerTick);
        if (redraw) draw();
    }

    void onTimerTick() {
        if (timerUid <= 0 || timerStartedAt <= 0) return;
        JSONObject h = HabitStore.findByUid(habits, timerUid);
        if (h == null) {
            timerUid = -1;
            timerStartedAt = 0;
            return;
        }
        String today = HabitStore.today();
        int goal = HabitStore.timerTargetSeconds(h);
        int elapsed = timerBaseSec + (int) ((SystemClock.elapsedRealtime() - timerStartedAt) / 1000L);
        if (timerText != null) timerText.setText(clock(Math.max(0, goal - elapsed)) + " 남음");

        if (elapsed >= goal) {
            HabitStore.setProgress(h, today, goal);
            save();
            String name = h.optString("name");
            timerUid = -1;
            timerStartedAt = 0;
            timerBaseSec = 0;
            timerText = null;
            handler.removeCallbacks(timerTick);
            toast(name + " " + HabitStore.timerMinutes(h) + "분 완료! 🎉");
            draw();
            return;
        }
        if (elapsed > 0 && elapsed % 20 == 0) {
            // 앱이 중간에 종료돼도 진행 값이 조금은 남도록 주기적으로 저장한다.
            HabitStore.setProgress(h, today, elapsed);
            HabitStore.save(this, habits);
        }
        handler.postDelayed(timerTick, 1000);
    }

    void habitMenu(final int uid) {
        final JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        final boolean skipToday = HabitStore.skipped(h, HabitStore.today());
        String[] items = {
                "수정",
                "메모 쓰기",
                skipToday ? "오늘 건너뛰기 취소" : "오늘 건너뛰기 (휴식/면제)",
                "위로 이동",
                "아래로 이동",
                HabitStore.archived(h) ? "보관함에서 복원" : "보관함으로 보내기",
                "삭제"
        };
        new AlertDialog.Builder(this)
                .setTitle(h.optString("name"))
                .setItems(items, (d, which) -> {
                    if (which == 0) habitDialog(uid);
                    else if (which == 1) memoDialog(uid, HabitStore.today());
                    else if (which == 2) setSkip(uid, HabitStore.today(), !skipToday);
                    else if (which == 3) moveHabit(uid, -1);
                    else if (which == 4) moveHabit(uid, 1);
                    else if (which == 5) setArchived(uid, !HabitStore.archived(h));
                    else if (which == 6) confirmDelete(uid);
                })
                .show();
    }

    void moveHabit(int uid, int delta) {
        if (HabitStore.move(habits, uid, delta)) {
            save();
            focusUid = uid;
            draw();
        } else {
            toast(delta < 0 ? "이미 맨 위에 있어요." : "이미 맨 아래에 있어요.");
        }
    }

    void setSkip(int uid, String day, boolean skip) {
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        HabitStore.setSkipped(h, day, skip);
        save();
        focusUid = -1;
        draw();
        toast(skip ? "이 날은 면제로 표시했어요. 연속 일수가 끊기지 않아요." : "면제를 해제했어요.");
    }

    void setArchived(int uid, boolean archive) {
        JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        try {
            h.put("archived", archive);
        } catch (Exception ignored) {
        }
        if (archive) {
            HabitStore.cancelReminder(this, uid);
        } else if (h.optBoolean("reminder", false)) {
            HabitStore.scheduleReminder(this, h);
        }
        save();
        focusUid = -1;
        draw();
        toast(archive ? "보관함으로 옮겼어요. 기록은 그대로 남습니다." : "보관함에서 다시 꺼냈어요.");
    }

    void memoDialog(final int uid, final String day) {
        final JSONObject h = HabitStore.findByUid(habits, uid);
        if (h == null) return;
        final EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setTextSize(15);
        input.setHint("예) 오후에는 컨디션이 좋지 않아 절반만 했다");
        input.setText(HabitStore.memo(h, day));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(0));
        box.addView(tx(new SimpleDateFormat("M월 d일", Locale.KOREA).format(HabitStore.calendarOf(day).getTime())
                + " · " + h.optString("name"), 12, MUTED));
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("메모")
                .setView(box)
                .setNegativeButton("취소", null)
                .setNeutralButton("지우기", (d, w) -> {
                    HabitStore.setMemo(h, day, "");
                    save();
                    draw();
                })
                .setPositiveButton("저장", (d, w) -> {
                    HabitStore.setMemo(h, day, input.getText().toString());
                    save();
                    draw();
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

        // ---- 목표 방식: 체크 / 횟수 / 타이머
        box.addView(tx("목표 방식", 11, MUTED), lp(M, W, dp(12)));
        final String[] modes = {HabitStore.MODE_CHECK, HabitStore.MODE_COUNT, HabitStore.MODE_TIMER};
        final String[] modeLabels = {"체크", "횟수", "타이머"};
        final String[] mode = {HabitStore.modeOf(old)};
        final TextView[] modeChips = new TextView[3];
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, dp(6), 0, 0);

        final EditText goal = new EditText(this);
        goal.setSingleLine(true);
        goal.setInputType(InputType.TYPE_CLASS_NUMBER);
        goal.setTextSize(15);

        final Runnable paintMode = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < modeChips.length; i++) {
                    if (modeChips[i] == null) continue;
                    boolean on = modes[i].equals(mode[0]);
                    modeChips[i].setBackground(round(on ? GREEN : CHIP_BG, 10));
                    modeChips[i].setTextColor(on ? ON_ACCENT : MUTED);
                    modeChips[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
                boolean showGoal = !HabitStore.MODE_CHECK.equals(mode[0]);
                goal.setVisibility(showGoal ? View.VISIBLE : View.GONE);
                if (HabitStore.MODE_COUNT.equals(mode[0])) {
                    goal.setHint("목표 횟수 (예: 8)");
                    if (goal.getText().length() == 0) {
                        goal.setText(Integer.toString(HabitStore.isCount(old) ? HabitStore.targetOf(old) : 8));
                    }
                } else if (HabitStore.MODE_TIMER.equals(mode[0])) {
                    goal.setHint("목표 시간(분) (예: 10)");
                    if (goal.getText().length() == 0) {
                        goal.setText(Integer.toString(HabitStore.isTimer(old) ? HabitStore.timerMinutes(old) : 10));
                    }
                }
            }
        };

        for (int i = 0; i < modes.length; i++) {
            final int k = i;
            TextView t = tx(modeLabels[i], 13, MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            t.setOnClickListener(v -> {
                mode[0] = modes[k];
                goal.setText("");
                paintMode.run();
            });
            modeChips[i] = t;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, W, 1f);
            p.setMargins(dp(2), 0, dp(2), 0);
            modeRow.addView(t, p);
        }
        box.addView(modeRow);
        box.addView(goal);
        paintMode.run();

        // ---- 반복 요일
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
                    t.setBackground(round(on ? GREEN : CHIP_BG, 10));
                    t.setTextColor(on ? ON_ACCENT : MUTED);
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

        // ---- 시간대
        box.addView(tx("시간대", 11, MUTED), lp(M, W, dp(14)));
        final String[] slot = {HabitStore.slotOf(old)};
        final TextView[] slotChips = new TextView[HabitStore.SLOTS.length];
        LinearLayout slotRow = new LinearLayout(this);
        slotRow.setOrientation(LinearLayout.HORIZONTAL);
        slotRow.setPadding(0, dp(6), 0, 0);
        final Runnable paintSlot = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < slotChips.length; i++) {
                    if (slotChips[i] == null) continue;
                    boolean on = HabitStore.SLOTS[i].equals(slot[0]);
                    slotChips[i].setBackground(round(on ? GREEN : CHIP_BG, 10));
                    slotChips[i].setTextColor(on ? ON_ACCENT : MUTED);
                    slotChips[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
        };
        for (int i = 0; i < HabitStore.SLOTS.length; i++) {
            final int k = i;
            TextView t = tx(HabitStore.SLOTS[i], 13, MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            t.setOnClickListener(v -> {
                slot[0] = HabitStore.SLOTS[k];
                paintSlot.run();
            });
            slotChips[i] = t;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, W, 1f);
            p.setMargins(dp(2), 0, dp(2), 0);
            slotRow.addView(t, p);
        }
        box.addView(slotRow);
        paintSlot.run();

        // ---- 분류 태그
        box.addView(tx("분류 (선택)", 11, MUTED), lp(M, W, dp(14)));
        final EditText category = new EditText(this);
        category.setSingleLine(true);
        category.setHint("예) 운동, 공부, 생활");
        category.setText(HabitStore.categoryOf(old));
        category.setTextSize(15);
        category.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(category);

        // ---- 습관 색상
        box.addView(tx("습관 색상", 11, MUTED), lp(M, W, dp(14)));
        final int[] colorIndex = {HabitStore.colorOf(old)};
        final View[] swatches = new View[HabitStore.ACCENT_COUNT];
        final LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, dp(8), 0, 0);
        for (int i = 0; i < HabitStore.ACCENT_COUNT; i++) {
            final int k = i;
            View v = new View(this);
            v.setBackground(round(ACCENTS[i], 15));
            v.setOnClickListener(view -> {
                colorIndex[0] = k;
                paintSwatches(swatches, colorIndex[0]);
            });
            swatches[i] = v;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(30), dp(30));
            p.setMargins(0, 0, dp(6), 0);
            colorRow.addView(v, p);
        }
        box.addView(colorRow);
        paintSwatches(swatches, colorIndex[0]);

        // ---- 알림
        final CheckBox reminder = new CheckBox(this);
        reminder.setText("이 습관 알림 받기");
        reminder.setTextSize(14);
        reminder.setTextColor(INK);
        reminder.setButtonTintList(ColorStateList.valueOf(GREEN));
        reminder.setChecked(old.optBoolean("reminder", false));
        box.addView(reminder, lp(M, W, dp(14)));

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
            int target = HabitStore.targetOf(old);
            int timerMin = HabitStore.timerMinutes(old);
            String goalText = goal.getText().toString().trim();
            int goalValue = 0;
            try {
                if (goalText.length() > 0) goalValue = Integer.parseInt(goalText);
            } catch (Exception ignored) {
            }
            if (HabitStore.MODE_COUNT.equals(mode[0])) {
                target = goalValue > 0 ? goalValue : HabitStore.targetOf(old);
                if (target < 1 || target > 999) {
                    toast("목표 횟수는 1~999 사이로 정해 주세요.");
                    return;
                }
            } else if (HabitStore.MODE_TIMER.equals(mode[0])) {
                timerMin = goalValue > 0 ? goalValue : HabitStore.timerMinutes(old);
                if (timerMin < 1 || timerMin > 600) {
                    toast("목표 시간은 1~600분 사이로 정해 주세요.");
                    return;
                }
            }
            try {
                boolean created = false;
                JSONObject target0 = isNew ? null : HabitStore.findByUid(habits, editUid);
                if (target0 == null) {
                    target0 = new JSONObject();
                    target0.put("uid", HabitStore.nextUid(habits));
                    target0.put("history", new JSONArray());
                    habits.put(target0);
                    created = true;
                }
                target0.put("name", title);
                target0.put("days", daysText);
                target0.put("reminder", reminder.isChecked());
                target0.put("hour", hhmm[0]);
                target0.put("minute", hhmm[1]);
                target0.put("mode", mode[0]);
                target0.put("target", target);
                target0.put("timerMin", timerMin);
                target0.put("slot", slot[0]);
                target0.put("category", category.getText().toString().trim());
                target0.put("color", colorIndex[0]);
                save();
                HabitStore.scheduleReminder(this, target0);
                dialog.dismiss();
                focusUid = HabitStore.uidOf(target0);
                draw();
                toast(created ? "습관을 추가했어요." : "습관을 저장했어요.");
            } catch (Exception e) {
                toast("저장하지 못했어요: " + e.getMessage());
            }
        }));
        dialog.show();
    }

    void paintSwatches(View[] swatches, int selected) {
        for (int i = 0; i < swatches.length; i++) {
            if (swatches[i] == null) continue;
            boolean on = i == selected;
            swatches[i].setBackground(on
                    ? roundStroke(ACCENTS[i], 15, INK, 2.4f)
                    : round(ACCENTS[i], 15));
            swatches[i].setScaleX(on ? 1.08f : 1f);
            swatches[i].setScaleY(on ? 1.08f : 1f);
        }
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
            if (i == 5) color = SAT;
            else if (i == 6) color = SUN;
            TextView t = tx(HabitStore.DAY_NAMES[i], 12, color);
            t.setGravity(Gravity.CENTER);
            week.addView(t, new LinearLayout.LayoutParams(0, W, 1f));
        }
        body.addView(week);

        Calendar first = (Calendar) shown.clone();
        first.set(Calendar.DAY_OF_MONTH, 1);
        int offset = HabitStore.dayIndex(first);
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
                    int planned = 0;
                    int doneCount = 0;
                    int skipCount = 0;
                    for (int i = 0; i < habits.length(); i++) {
                        JSONObject h = habits.optJSONObject(i);
                        if (h == null || HabitStore.archived(h)) continue;
                        if (HabitStore.scheduled(h, d)) planned++;
                        if (HabitStore.done(h, day)) doneCount++;
                        if (HabitStore.skipped(h, day)) skipCount++;
                    }
                    boolean isToday = day.equals(today);
                    boolean future = day.compareTo(today) > 0;
                    boolean full = planned > 0 && doneCount >= planned;

                    int fill = 0;
                    if (doneCount > 0) fill = full ? HEAT_FULL : HEAT_PART;
                    if (isToday) {
                        cell.setBackground(roundStroke(fill != 0 ? fill : GREEN_SOFT, 12, GREEN, 1.3f));
                    } else if (fill != 0) {
                        cell.setBackground(round(fill, 12));
                    } else if (!future) {
                        cell.setBackground(round(TRACK, 12));
                    }

                    TextView num = tx(Integer.toString(dayNum), 13, future && doneCount == 0 ? FUTURE_TEXT : INK);
                    if (isToday) num.setTypeface(Typeface.DEFAULT_BOLD);
                    cell.addView(num);

                    if (planned > 0) {
                        String meta = doneCount + "/" + planned;
                        if (skipCount > 0) meta = meta + " ⊘";
                        cell.addView(tx(meta, 8, doneCount > 0 ? GREEN_DARK : MUTED));
                    }
                    cell.setOnClickListener(v -> dayDialog(day));
                }
                line.addView(cell, cellLp);
            }
            body.addView(line);
        }

        body.addView(note("색이 진할수록 그날 예정된 습관을 모두 완료한 날이에요. 날짜를 누르면 그날의 완료/미완료/면제 습관을 확인하고 고칠 수 있습니다."));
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
        int skippedCount = 0;
        final List<JSONObject> items = new ArrayList<JSONObject>();
        for (int i = 0; i < habits.length(); i++) {
            JSONObject h = habits.optJSONObject(i);
            if (h == null) continue;
            boolean isPlanned = HabitStore.scheduled(h, cal);
            boolean isDone = HabitStore.done(h, day);
            boolean isSkipped = HabitStore.skipped(h, day);
            if (isPlanned) planned++;
            if (isDone) completed++;
            if (isSkipped) skippedCount++;
            if (isPlanned || isDone || isSkipped) items.add(h);
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(0));

        String summaryText = planned + "개 예정 · " + completed + "개 완료";
        if (skippedCount > 0) summaryText = summaryText + " · " + skippedCount + "개 면제";
        TextView summary = tx(summaryText, 13, GREEN_DARK);
        summary.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(summary);

        if (items.isEmpty()) {
            box.addView(tx("이 날은 예정된 습관도, 기록도 없어요.", 13, MUTED), lp(M, W, dp(10)));
        }

        final AlertDialog[] holder = new AlertDialog[1];
        for (final JSONObject h : items) {
            final boolean isDone = HabitStore.done(h, day);
            final boolean isSkipped = HabitStore.skipped(h, day);
            final int uid = HabitStore.uidOf(h);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(9), dp(10), dp(9));
            row.setBackground(round(isSkipped ? TRACK : (isDone ? GREEN_SOFT : CHIP_BG), 12));

            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);

            String markText = isSkipped ? "⊘" : (isDone ? "✓" : "○");
            TextView mark = tx(markText, 15, isSkipped ? MUTED : (isDone ? GREEN : MUTED));
            line.addView(mark, new LinearLayout.LayoutParams(dp(22), W));

            TextView nameText = tx(h.optString("name"), 14, isDone ? GREEN_DARK : INK);
            if (isDone) nameText.setPaintFlags(nameText.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            line.addView(nameText, new LinearLayout.LayoutParams(0, W, 1f));

            String goal = HabitStore.goalLabel(h);
            if (goal.length() > 0) {
                String prog = HabitStore.isCount(h)
                        ? HabitStore.progress(h, day) + "/" + HabitStore.targetOf(h)
                        : HabitStore.progress(h, day) / 60 + "/" + HabitStore.timerMinutes(h) + "분";
                line.addView(tx(prog, 11, MUTED));
            } else {
                line.addView(tx(HabitStore.daysLabel(h), 10, MUTED));
            }
            row.addView(line);

            String memo = HabitStore.memo(h, day);
            if (memo.length() > 0) {
                TextView m = tx("📝 " + memo, 11, MUTED);
                m.setPadding(dp(22), dp(4), 0, 0);
                row.addView(m);
            }

            if (!future) {
                row.setOnClickListener(v -> {
                    HabitStore.markDone(h, day, !HabitStore.done(h, day));
                    HabitStore.save(this, habits);
                    HabitWidget.refresh(this);
                    if (holder[0] != null) holder[0].dismiss();
                    draw();
                    dayDialog(day);
                });
                row.setOnLongClickListener(v -> {
                    String[] actions = {
                            isDone ? "완료 취소" : "완료로 표시",
                            isSkipped ? "면제 취소" : "이 날 건너뛰기 (면제)",
                            "메모 쓰기"
                    };
                    new AlertDialog.Builder(this)
                            .setTitle(h.optString("name"))
                            .setItems(actions, (dd, which) -> {
                                if (holder[0] != null) holder[0].dismiss();
                                if (which == 0) {
                                    HabitStore.markDone(h, day, !isDone);
                                    save();
                                    draw();
                                    dayDialog(day);
                                } else if (which == 1) {
                                    setSkip(uid, day, !isSkipped);
                                    dayDialog(day);
                                } else {
                                    memoDialog(uid, day);
                                }
                            })
                            .show();
                    return true;
                });
            }
            box.addView(row, lp(M, W, dp(6)));
        }

        box.addView(note(future ? "아직 오지 않은 날이에요."
                : "습관을 누르면 그날의 완료를 바꿀 수 있어요. 길게 누르면 면제·메모를 고를 수 있습니다."));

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
            if (HabitStore.activeScheduled(h, now) && !HabitStore.skipped(h, today)) {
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

        body.addView(weeklyCard(), cardLp());
        body.addView(badgeCard(), cardLp());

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
            View strip = new View(this);
            strip.setBackground(round(accentOf(h), 3));
            LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(dp(4), dp(20));
            stripLp.rightMargin = dp(8);
            top.addView(strip, stripLp);

            TextView name = tx(h.optString("name"), 15, INK);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(name, new LinearLayout.LayoutParams(0, W, 1f));

            if (HabitStore.archived(h)) {
                TextView arc = tx("보관", 10, MUTED);
                arc.setBackground(round(CHIP_BG, 8));
                arc.setPadding(dp(6), dp(2), dp(6), dp(2));
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(W, W);
                ap.rightMargin = dp(4);
                top.addView(arc, ap);
            }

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
            bar.setProgressTintList(ColorStateList.valueOf(accentOf(h)));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(BAR_BG));
            c.addView(bar, lp(M, dp(6), dp(12)));
            c.addView(tx("최근 30일 예정일 달성률 " + rate + "%", 10, MUTED), lp(M, W, dp(5)));

            body.addView(c, cardLp());
        }
    }

    /** 최근 7일 완료율 · 가장 잘한 습관 · 가장 약한 요일. */
    LinearLayout weeklyCard() {
        JSONObject report = HabitStore.weeklyReport(habits);
        LinearLayout c = card();
        TextView title = tx("주간 리포트 · 최근 7일", 14, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(title);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, 0);

        TextView rate = tx(report.optInt("rate", 0) + "%", 28, GREEN);
        rate.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(rate);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(14), 0, 0, 0);
        right.addView(tx(report.optInt("done", 0) + " / " + report.optInt("planned", 0) + " 완료", 12, MUTED));
        TextView weak = tx(report.optString("weakestDay", "").length() == 0
                ? "약한 요일 기록 없음"
                : "가장 약한 요일 · " + report.optString("weakestDay") + " " + report.optInt("weakestRate", 0) + "%", 11, MUTED);
        right.addView(weak, lp(M, W, dp(2)));
        row.addView(right, new LinearLayout.LayoutParams(0, W, 1f));
        c.addView(row);

        String bestName = report.optString("bestName", "");
        if (bestName.length() > 0) {
            LinearLayout bestRow = new LinearLayout(this);
            bestRow.setOrientation(LinearLayout.HORIZONTAL);
            bestRow.setBackground(round(GREEN_SOFT, 12));
            bestRow.setPadding(dp(10), dp(8), dp(10), dp(8));
            bestRow.addView(tx("이번 주 최고 습관", 11, MUTED), new LinearLayout.LayoutParams(0, W, 1f));
            TextView bn = tx(bestName + "  " + report.optInt("bestCount", 0) + "회", 12, GREEN_DARK);
            bn.setTypeface(Typeface.DEFAULT_BOLD);
            bestRow.addView(bn);
            c.addView(bestRow, lp(M, W, dp(10)));
        } else {
            c.addView(note("최근 7일 동안 완료한 습관이 없어요. 오늘 하나만 체크해 볼까요?"), lp(M, W, dp(6)));
        }

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(report.optInt("rate", 0));
        bar.setProgressTintList(ColorStateList.valueOf(GREEN));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(BAR_BG));
        c.addView(bar, lp(M, dp(6), dp(12)));
        return c;
    }

    /** 7일/30일/100일 연속, 누적 완료, 완벽한 한 주 등 달성 뱃지. */
    LinearLayout badgeCard() {
        JSONArray badges = HabitStore.badges(habits);
        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = tx("달성 뱃지", 14, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, W, 1f));

        int unlocked = 0;
        for (int i = 0; i < badges.length(); i++) {
            if (badges.optJSONObject(i) != null && badges.optJSONObject(i).optBoolean("unlocked", false)) unlocked++;
        }
        TextView count = tx(unlocked + " / " + badges.length(), 12, GREEN_DARK);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(count);
        c.addView(head);

        for (int i = 0; i < badges.length(); i++) {
            JSONObject b = badges.optJSONObject(i);
            if (b == null) continue;
            boolean on = b.optBoolean("unlocked", false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(round(on ? GREEN_SOFT : TRACK, 12));

            TextView icon = tx(on ? "🏅" : "🔒", 16, on ? GREEN_DARK : MUTED);
            row.addView(icon, new LinearLayout.LayoutParams(dp(28), W));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView t = tx(b.optString("title"), 13, on ? INK : MUTED);
            t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            texts.addView(t);
            texts.addView(tx(b.optString("desc"), 10, MUTED));
            row.addView(texts, new LinearLayout.LayoutParams(0, W, 1f));

            String tail = on ? "달성" : (b.optInt("now", 0) + "/" + b.optInt("goal", 1));
            row.addView(tx(tail, 11, on ? GREEN_DARK : MUTED));

            c.addView(row, lp(M, W, dp(6)));
        }
        return c;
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
            Button grant = button("알림 권한 허용", GREEN, ON_ACCENT);
            c.addView(grant, lp(M, W, dp(10)));
            grant.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
                }
            });
            body.addView(c, cardLp());
        } else {
            body.addView(note("알림은 습관별로 정한 시간에 하루 한 번 울리고, 이미 완료한 날이나 예정이 아닌 요일에는 울리지 않아요. "
                    + "알림의 '+10분 / +30분'을 누르면 그만큼 미뤄서 다시 알려 드립니다. 기기를 재부팅해도 자동으로 다시 등록됩니다."));
        }

        LinearLayout evening = card();
        TextView eTitle = tx("저녁 마감 리마인더", 14, INK);
        eTitle.setTypeface(Typeface.DEFAULT_BOLD);
        evening.addView(eTitle);
        evening.addView(tx("오늘 아직 남은 습관이 있을 때만, 하루 한 번 저녁에 알려 드려요.", 11, MUTED),
                lp(M, W, dp(6)));
        final CheckBox eveningOn = new CheckBox(this);
        eveningOn.setText("저녁 리마인더 받기");
        eveningOn.setTextSize(14);
        eveningOn.setTextColor(INK);
        eveningOn.setButtonTintList(ColorStateList.valueOf(GREEN));
        eveningOn.setChecked(HabitStore.eveningEnabled(this));
        evening.addView(eveningOn, lp(M, W, dp(6)));

        final Button eveningTime = button(String.format(Locale.KOREA, "알림 시간  %02d:%02d",
                HabitStore.eveningHour(this), HabitStore.eveningMinute(this)), GREEN_SOFT, GREEN_DARK);
        evening.addView(eveningTime, lp(M, W, dp(6)));
        eveningTime.setOnClickListener(v -> new TimePickerDialog(this, (view, hh, mm) -> {
            HabitStore.setEvening(this, eveningOn.isChecked(), hh, mm);
            eveningTime.setText(String.format(Locale.KOREA, "알림 시간  %02d:%02d", hh, mm));
            toast("저녁 리마인더 시간을 " + String.format(Locale.KOREA, "%02d:%02d", hh, mm) + "로 저장했어요.");
        }, HabitStore.eveningHour(this), HabitStore.eveningMinute(this), true).show());
        eveningOn.setOnCheckedChangeListener((view, checked) -> {
            HabitStore.setEvening(this, checked, HabitStore.eveningHour(this), HabitStore.eveningMinute(this));
            toast(checked ? "저녁 마감 리마인더를 켰어요." : "저녁 마감 리마인더를 껐어요.");
        });
        body.addView(evening, cardLp());

        body.addView(sectionTitle("보관함", HabitStore.archivedCount(habits)));
        int archived = HabitStore.archivedCount(habits);
        if (archived == 0) {
            body.addView(note("보관한 습관이 없어요. 습관 카드를 길게 눌러 '보관함으로 보내기'를 고르면 오늘 화면에서 숨길 수 있어요."));
        } else {
            for (int i = 0; i < habits.length(); i++) {
                final JSONObject h = habits.optJSONObject(i);
                if (!HabitStore.archived(h)) continue;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                row.setBackground(round(REST, 14));

                LinearLayout texts = new LinearLayout(this);
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView n = tx(h.optString("name"), 14, INK);
                n.setTypeface(Typeface.DEFAULT_BOLD);
                texts.addView(n);
                texts.addView(tx(HabitStore.count(h) + "회 완료 · 최장 " + HabitStore.bestStreak(h) + "일", 10, MUTED));
                row.addView(texts, new LinearLayout.LayoutParams(0, W, 1f));

                final int uid = HabitStore.uidOf(h);
                TextView restore = pill("복원", GREEN, true);
                restore.setOnClickListener(v -> setArchived(uid, false));
                row.addView(restore);
                body.addView(row, cardLp());
            }
        }

        body.addView(sectionTitle("화면", 0));
        body.addView(note("다크 모드는 기기 설정 > 디스플레이 > 다크 테마를 따릅니다. 습관마다 고른 색은 밝은/어두운 테마에 맞춰 자동으로 조정돼요."));

        body.addView(sectionTitle("백업", habits.length()));
        Button export = button("백업 파일 내보내기 (JSON)", GREEN, ON_ACCENT);
        body.addView(export, lp(M, W, dp(8)));
        export.setOnClickListener(v -> exportBackup());

        Button importButton = button("백업 파일 가져오기", GREEN_SOFT, GREEN_DARK);
        body.addView(importButton, lp(M, W, dp(8)));
        importButton.setOnClickListener(v -> importBackup());

        body.addView(note("가져오기는 지금 기록을 백업 파일 내용으로 바꿉니다. 습관 알림도 함께 복원되고, 예전 형식(uid 없는) 파일도 자동으로 보정합니다."));

        body.addView(sectionTitle("정보", 0));
        LinearLayout info = card();
        TextView iTitle = tx("HabitBloom 2.1", 14, INK);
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
