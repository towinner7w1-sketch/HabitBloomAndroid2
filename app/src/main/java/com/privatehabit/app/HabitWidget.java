package com.privatehabit.app;
import android.appwidget.*;import android.app.*;import android.content.*;import android.view.View;import android.widget.*;import org.json.*;
public class HabitWidget extends AppWidgetProvider {
 static final int[] ROWS={R.id.w0,R.id.w1,R.id.w2,R.id.w3,R.id.w4};
 public static void refresh(Context c){AppWidgetManager m=AppWidgetManager.getInstance(c);int[] ids=m.getAppWidgetIds(new ComponentName(c,HabitWidget.class));new HabitWidget().onUpdate(c,m,ids);}
 @Override public void onReceive(Context c,Intent i){super.onReceive(c,i);if("com.privatehabit.app.TOGGLE".equals(i.getAction())){int index=i.getIntExtra("index",-1);JSONArray a=HabitStore.load(c);if(index>=0&&index<a.length()){JSONObject h=a.optJSONObject(index);HabitStore.setDone(h,HabitStore.today(),!HabitStore.done(h,HabitStore.today()));HabitStore.save(c,a);}refresh(c);}}
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){
  JSONArray a=HabitStore.load(c);int done=0;for(int i=0;i<a.length();i++)if(HabitStore.done(a.optJSONObject(i),HabitStore.today()))done++;
  for(int id:ids){RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.habit_widget);
   for(int k=0;k<ROWS.length;k++){if(k<a.length()){JSONObject h=a.optJSONObject(k);boolean d=HabitStore.done(h,HabitStore.today());v.setViewVisibility(ROWS[k],View.VISIBLE);v.setTextViewText(ROWS[k],(d?"✓ ":"○ ")+h.optString("name"));Intent t=new Intent(c,HabitWidget.class).setAction("com.privatehabit.app.TOGGLE").putExtra("index",k);PendingIntent pi=PendingIntent.getBroadcast(c,5000+id*10+k,t,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);v.setOnClickPendingIntent(ROWS[k],pi);}else v.setViewVisibility(ROWS[k],View.GONE);}
   if(a.length()==0)v.setTextViewText(R.id.w0,"앱을 열어 첫 습관을 추가하세요");
   v.setTextViewText(R.id.widget_progress,(a.length()==0?0:Math.round(done*100f/a.length()))+"% 완료 · "+done+"/"+a.length());
   Intent open=new Intent(c,MainActivity.class);PendingIntent op=PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);v.setOnClickPendingIntent(R.id.widget_title,op);m.updateAppWidget(id,v);
  }
 }
}
