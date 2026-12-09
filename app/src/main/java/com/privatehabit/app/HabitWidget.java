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

/**
 * Home screen widget: today's progress plus up to five tappable habits.
 *
 * Toggling looks the habit up by uid, so it stays correct even when the list changed since the
 * widget was drawn.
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
            HabitStore.setDone(habit, HabitStore.today(), !HabitStore.done(habit, HabitStore.today()));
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
        String today = HabitStore.today();
        Calendar now = Calendar.getInstance();

        int planned = 0;
        int donePlanned = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject h = all.optJSONObject(i);
            if (h == null) continue;
            if (HabitStore.scheduled(h, now)) {
                planned++;
                if (HabitStore.done(h, today)) donePlanned++;
            }
        }
        int pct = planned == 0 ? 0 : Math.round(donePlanned * 100f / planned);

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.habit_widget);
        v.setTextViewText(R.id.widget_title, "오늘의 습관 ✿");
        v.setTextViewText(R.id.widget_progress, pct + "% · " + donePlanned + "/" + planned);
        v.setProgressBar(R.id.widget_bar, 100, pct, false);

        for (int k = 0; k < ROWS.length; k++) {
            if (k < all.length()) {
                JSONObject h = all.optJSONObject(k);
                boolean done = HabitStore.done(h, today);
                boolean isPlanned = HabitStore.scheduled(h, now);
                String label = (done ? "✓ " : "○ ") + h.optString("name");
                if (!isPlanned) label = label + "  · 쉬는 날";

                v.setViewVisibility(ROWS[k], View.VISIBLE);
                v.setTextViewText(ROWS[k], label);
                v.setTextColor(ROWS[k], done ? 0xFF8A9A92 : 0xFF3E524A);
                v.setInt(ROWS[k], "setBackgroundResource",
                        done ? R.drawable.widget_row_done : R.drawable.widget_row);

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

        if (all.length() == 0) {
            // 예전 버그: w0가 GONE이 된 뒤 텍스트만 넣어 안내 문구가 보이지 않았다.
            v.setViewVisibility(R.id.w0, View.VISIBLE);
            v.setTextViewText(R.id.w0, "앱을 열어 첫 습관을 추가하세요  ✚");
            v.setTextColor(R.id.w0, 0xFF27845C);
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
}
