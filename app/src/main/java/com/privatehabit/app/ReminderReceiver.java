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

import java.util.Calendar;

/**
 * Shows the daily reminder of one habit, handles the notification actions
 * (오늘 완료 / +10분 / +30분) and posts the optional evening summary.
 *
 * The habit is looked up by its uid ("habitUid"). Alarms created by older versions only carried a
 * plain array index ("habitId"); that fallback is still accepted when no uid is present.
 */
public class ReminderReceiver extends BroadcastReceiver {

    public static final String CHANNEL_ID = "habit_reminders";
    public static final String CHANNEL_EVENING = "habit_evening";
    public static final String ACTION_DONE = HabitStore.ACTION_DONE;

    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null) return;
        String action = i.getAction();
        if (HabitStore.ACTION_EVENING.equals(action)) {
            showEveningSummary(c);
            return;
        }

        JSONArray all = HabitStore.load(c);
        JSONObject h = find(all, i);
        if (h == null) return;
        int uid = HabitStore.uidOf(h);

        if (ACTION_DONE.equals(action)) {
            HabitStore.markDone(h, HabitStore.today(), true);
            HabitStore.save(c, all);
            HabitWidget.refresh(c);
            cancel(c, HabitStore.NOTIFICATION_BASE + uid);
            return;
        }

        if (HabitStore.ACTION_SNOOZE.equals(action)) {
            int minutes = i.getIntExtra("minutes", 10);
            // 알림을 당장 닫고, 지정한 시간 뒤에 같은 습관 알림을 한 번 더 띄운다.
            cancel(c, HabitStore.NOTIFICATION_BASE + uid);
            HabitStore.snooze(c, h, minutes);
            return;
        }

        if (!h.optBoolean("reminder", false)) return;
        if (HabitStore.archived(h)) return;
        // 반복 요일에 해당하지 않는 날이나 이미 완료/면제한 날에는 울리지 않는다.
        Calendar now = Calendar.getInstance();
        if (!HabitStore.scheduled(h, now)) return;
        String today = HabitStore.today();
        if (HabitStore.done(h, today) || HabitStore.skipped(h, today)) return;

        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "습관 알림",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("습관 실천 시간을 알려 드려요.");
            nm.createNotificationChannel(ch);
        }

        String goal = HabitStore.goalLabel(h);
        String text = goal.length() == 0 ? "오늘의 습관을 실천할 시간이에요."
                : "오늘의 목표 " + goal + " · " + progressText(h, today);
        if (i.getBooleanExtra("snoozed", false)) {
            text = "(미룬 알림) " + text;
        }

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("habitUid", uid);
        PendingIntent content = PendingIntent.getActivity(c, HabitStore.ALARM_REQUEST_BASE + uid, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent done = actionIntent(c, uid, ACTION_DONE, 7000, 0);
        PendingIntent snooze10 = actionIntent(c, uid, HabitStore.ACTION_SNOOZE, 7100, 10);
        PendingIntent snooze30 = actionIntent(c, uid, HabitStore.ACTION_SNOOZE, 7200, 30);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL_ID)
                : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("HabitBloom · " + h.optString("name"))
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(content)
                .addAction(0, "오늘 완료", done)
                .addAction(0, "+10분", snooze10)
                .addAction(0, "+30분", snooze30);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT);

        try {
            nm.notify(HabitStore.NOTIFICATION_BASE + uid, b.build());
        } catch (Exception ignored) {
        }
    }

    static String progressText(JSONObject h, String day) {
        if (HabitStore.isCount(h)) return HabitStore.progress(h, day) + "/" + HabitStore.targetOf(h) + "회";
        if (HabitStore.isTimer(h)) {
            int sec = HabitStore.progress(h, day);
            return (sec / 60) + "/" + HabitStore.timerMinutes(h) + "분";
        }
        return "";
    }

    static PendingIntent actionIntent(Context c, int uid, String action, int base, int minutes) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(action);
        i.putExtra("habitUid", uid);
        if (minutes > 0) i.putExtra("minutes", minutes);
        return PendingIntent.getBroadcast(c, base + uid, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancel(Context c, int notificationId) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            nm.cancel(notificationId);
        } catch (Exception ignored) {
        }
    }

    /** 21:00(설정값)에 오늘 아직 남은 습관을 한 번만 알려 준다. */
    static void showEveningSummary(Context c) {
        if (!HabitStore.eveningEnabled(c)) return;
        JSONArray all = HabitStore.load(c);
        int remaining = HabitStore.remainingToday(all, Calendar.getInstance());
        if (remaining <= 0) {
            cancel(c, HabitStore.EVENING_NOTIFICATION);
            return;
        }
        int planned = 0;
        Calendar now = Calendar.getInstance();
        String today = HabitStore.today();
        for (int i = 0; i < all.length(); i++) {
            JSONObject h = all.optJSONObject(i);
            if (HabitStore.activeScheduled(h, now) && !HabitStore.skipped(h, today)) planned++;
        }
        int donePlanned = Math.max(0, planned - remaining);

        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_EVENING, "저녁 마감 리마인더",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("오늘 남은 습관을 저녁에 한 번 알려 드려요.");
            nm.createNotificationChannel(ch);
        }

        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(c, HabitStore.EVENING_REQUEST, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL_EVENING)
                : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("오늘 마무리할 습관 " + remaining + "개")
                .setContentText("오늘 " + donePlanned + "/" + planned + " 완료 · 지금 채워 볼까요?")
                .setAutoCancel(true)
                .setContentIntent(content);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT);
        try {
            nm.notify(HabitStore.EVENING_NOTIFICATION, b.build());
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
