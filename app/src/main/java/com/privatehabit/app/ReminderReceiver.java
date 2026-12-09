package com.privatehabit.app;
import android.app.*;import android.content.*;import android.os.Build;import org.json.*;
public class ReminderReceiver extends BroadcastReceiver {
 public void onReceive(Context c,Intent i){
  int id=i.getIntExtra("habitId",-1);JSONArray a=HabitStore.load(c);if(id<0||id>=a.length())return;
  JSONObject h=a.optJSONObject(id);if(h==null||HabitStore.done(h,HabitStore.today()))return;
  if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel("habit_reminders","습관 알림",NotificationManager.IMPORTANCE_DEFAULT);((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(ch);}
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,"habit_reminders"):new Notification.Builder(c);
  b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("HabitBloom · "+h.optString("name")).setContentText("오늘의 습관을 실천할 시간이에요.").setAutoCancel(true);
  ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1000+id,b.build());
 }
}
