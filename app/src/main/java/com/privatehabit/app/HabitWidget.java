package com.privatehabit.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;

/**
 * Home screen widget: today's progress plus tappable habit rows.
 *
 * Toggling looks the habit up by uid, so it stays correct even when the list changed since the
 * widget was drawn. Archived habits are hidden, count/timer habits show their progress, and the
 * number of rows follows the height the widget was resized to.
 */
public class HabitWidget extends AppWidgetProvider {

    public static final String ACTION_TOGGLE = "com.privatehabit.app.TOGGLE";
    static final int[] ROWS = {R.id.w0, R.id.w1, R.id.w2, R.id.w3, R.id.w4};

    public static void refresh(Context c) {
        if (c == null) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        int[] ids = manager.getAppWidgetIds(new ComponentName(c, HabitWidget.class));
        new HabitWidget().onUpdate(c, manager, ids);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        if (c == null || intent == null) return;
        if (!ACTION_TOGGLE.equals(intent.getAction())) return;

        JSONArray all = HabitStore.load(c);
        JSONObject habit = null;
        int uid = intent.getIntExtra("uid", -1);
        if (uid > 0) habit = HabitStore.findByUid(all, uid);
        if (habit == null) {
            // 예전 위젯이 남긴 클릭은 배열 인덱스를 보낸다. 최신 배열 기준으로 안전하게 찾는다.
            int index = intent.getIntExtra("index", -1);
            if (index >= 0 && index < all.length()) habit = all.optJSONObject(index);
        }
        if (habit != null) {
            HabitStore.markDone(habit, HabitStore.today(), !HabitStore.done(habit, HabitStore.today()));
            HabitStore.save(c, all);
        }
        refresh(c);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        if (c == null || manager == null || ids == null) return;
        for (int id : ids) updateWidget(c, manager, id);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle options) {
        super.onAppWidgetOptionsChanged(c, manager, id, options);
        if (c != null && manager != null) updateWidget(c, manager, id);
    }

    static void updateWidget(Context c, AppWidgetManager manager, int widgetId) {
        JSONArray all = HabitStore.load(c);
        List<JSONObject> shown = HabitStore.activeList(all);
        String today = HabitStore.today();
        Calendar now = Calendar.getInstance();

        int planned = 0;
        int donePlanned = 0;
        for (JSONObject h : shown) {
            if (!HabitStore.scheduled(h, now)) continue;
            if (HabitStore.skipped(h, today)) continue;
            planned++;
            if (HabitStore.done(h, today)) donePlanned++;
        }
        int pct = planned == 0 ? 0 : Math.round(donePlanned * 100f / planned);

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.habit_widget);
        v.setTextViewText(R.id.widget_title, "오늘의 습관 ✿");
        v.setTextViewText(R.id.widget_progress, pct + "% · " + donePlanned + "/" + planned);
        v.setProgressBar(R.id.widget_bar, 100, pct, false);

        int rows = rowsToShow(manager, widgetId);
        for (int k = 0; k < ROWS.length; k++) {
            if (k < shown.size() && k < rows) {
                JSONObject h = shown.get(k);
                boolean done = HabitStore.done(h, today);
                boolean isPlanned = HabitStore.scheduled(h, now);
                boolean skipped = HabitStore.skipped(h, today);

                String mark = skipped ? "⊘ " : (done ? "✓ " : "○ ");
                StringBuilder label = new StringBuilder(mark).append(h.optString("name"));
                if (HabitStore.isCount(h)) {
                    label.append("  ").append(HabitStore.progress(h, today))
                            .append("/").append(HabitStore.targetOf(h));
                } else if (HabitStore.isTimer(h)) {
                    label.append("  ").append(HabitStore.progress(h, today) / 60)
                            .append("/").append(HabitStore.timerMinutes(h)).append("분");
                }
                if (!isPlanned) label.append("  · 쉬는 날");
                if (skipped) label.append("  · 면제");

                v.setViewVisibility(ROWS[k], View.VISIBLE);
                v.setTextViewText(ROWS[k], label.toString());
                v.setTextColor(ROWS[k], color(c, done ? R.color.hb_widget_done_text
                        : (skipped ? R.color.hb_widget_done_text : R.color.hb_widget_text)));
                v.setInt(ROWS[k], "setBackgroundResource",
                        done || skipped ? R.drawable.widget_row_done : R.drawable.widget_row);

                Intent toggle = new Intent(c, HabitWidget.class);
                toggle.setAction(ACTION_TOGGLE);
                toggle.putExtra("uid", HabitStore.uidOf(h));
                toggle.putExtra("index", k);
                PendingIntent pi = PendingIntent.getBroadcast(c, 5000 + widgetId * 10 + k, toggle,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                v.setOnClickPendingIntent(ROWS[k], pi);
            } else {
                v.setViewVisibility(ROWS[k], View.GONE);
            }
        }

        if (shown.isEmpty()) {
            // 예전 버그: w0가 GONE이 된 뒤 텍스트만 넣어 안내 문구가 보이지 않았다.
            v.setViewVisibility(R.id.w0, View.VISIBLE);
            v.setTextViewText(R.id.w0, all.length() == 0
                    ? "앱을 열어 첫 습관을 추가하세요  ✚"
                    : "모든 습관이 보관함에 있어요  ✚");
            v.setTextColor(R.id.w0, color(c, R.color.hb_widget_progress));
            v.setInt(R.id.w0, "setBackgroundResource", R.drawable.widget_row_done);
        }

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openApp = PendingIntent.getActivity(c, widgetId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_header, openApp);
        v.setOnClickPendingIntent(R.id.widget_title, openApp);
        v.setOnClickPendingIntent(R.id.widget_progress, openApp);
        v.setOnClickPendingIntent(R.id.widget_bar, openApp);
        v.setOnClickPendingIntent(R.id.widget_footer, openApp);

        manager.updateAppWidget(widgetId, v);
    }

    /** 텍스트가 잘리지 않도록 위젯이 실제로 차지한 높이(dp)에 맞춰 표시 행 수를 정한다. */
    static int rowsToShow(AppWidgetManager manager, int widgetId) {
        int heightDp = 150;
        try {
            Bundle options = manager.getAppWidgetOptions(widgetId);
            if (options != null) {
                int h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
                if (h > 0) heightDp = h;
            }
        } catch (Exception ignored) {
        }
        // 헤더 + 진행 바 + 푸터 + 여백이 약 80dp, 한 행이 약 32dp.
        int rows = (heightDp - 80) / 32;
        if (rows < 1) rows = 1;
        if (rows > ROWS.length) rows = ROWS.length;
        return rows;
    }

    static int color(Context c, int resId) {
        try {
            return c.getResources().getColor(resId);
        } catch (Exception e) {
            return 0xFF3E524A;
        }
    }
}
