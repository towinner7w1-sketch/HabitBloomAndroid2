package com.privatehabit.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Shows the daily reminder of one habit.
 *
 * The habit is looked up by its uid ("habitUid"). Alarms created by older versions only carried a
 * plain array index ("habitId"); that fallback is still accepted when no uid is present.
 */
public class ReminderReceiver extends BroadcastReceiver {

    public static final String CHANNEL_ID = "habit_reminders";
    public static final String ACTION_DONE = "com.privatehabit.app.MARK_DONE";

    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null) return;
        JSONArray all = HabitStore.load(c);
        JSONObject h = find(all, i);
        if (h == null) return;
        int uid = HabitStore.uidOf(h);

        if (ACTION_DONE.equals(i.getAction())) {
            HabitStore.setDone(h, HabitStore.today(), true);
            HabitStore.save(c, all);
            HabitWidget.refresh(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(HabitStore.NOTIFICATION_BASE + uid);
            return;
        }

        if (!h.optBoolean("reminder", false)) return;
        // 반복 요일에 해당하지 않는 날이나 이미 완료한 날에는 울리지 않는다.
        if (!HabitStore.scheduled(h, java.util.Calendar.getInstance())) return;
        if (HabitStore.done(h, HabitStore.today())) return;

        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "습관 알림",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("습관 실천 시간을 알려 드려요.");
            nm.createNotificationChannel(ch);
        }

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("habitUid", uid);
        PendingIntent content = PendingIntent.getActivity(c, HabitStore.ALARM_REQUEST_BASE + uid, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent doneIntent = new Intent(c, ReminderReceiver.class);
        doneIntent.setAction(ACTION_DONE);
        doneIntent.putExtra("habitUid", uid);
        PendingIntent done = PendingIntent.getBroadcast(c, HabitStore.ALARM_REQUEST_BASE + 500 + uid,
                doneIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL_ID)
                : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("HabitBloom · " + h.optString("name"))
                .setContentText("오늘의 습관을 실천할 시간이에요.")
                .setAutoCancel(true)
                .setContentIntent(content)
                .addAction(0, "오늘 완료", done);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT);

        try {
            nm.notify(HabitStore.NOTIFICATION_BASE + uid, b.build());
        } catch (Exception ignored) {
        }
    }

    static JSONObject find(JSONArray all, Intent i) {
        int uid = i.getIntExtra("habitUid", -1);
        if (uid > 0) {
            JSONObject h = HabitStore.findByUid(all, uid);
            if (h != null) return h;
        }
        // 하위 호환: 예전 알람은 배열 인덱스를 habitId로 보냈다.
        int idx = i.getIntExtra("habitId", -1);
        if (idx >= 0 && idx < all.length()) return all.optJSONObject(idx);
        return null;
    }
}
