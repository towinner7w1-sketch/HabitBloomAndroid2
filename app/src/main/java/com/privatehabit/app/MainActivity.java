package com.privatehabit.app;

import android.app.*;import android.os.*;import android.content.*;import android.graphics.*;import android.net.Uri;import android.provider.OpenableColumns;import android.view.*;import android.widget.*;import org.json.*;
import java.io.*;import java.text.*;import java.util.*;

public class MainActivity extends Activity {
 int green=Color.rgb(48,132,94),ink=Color.rgb(39,55,47); LinearLayout page,body; JSONArray habits; Calendar shown=Calendar.getInstance(); String tab="오늘";
 static final int EXPORT=41,IMPORT=42;
 @Override public void onCreate(Bundle b){super.onCreate(b);habits=HabitStore.load(this);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);draw();}
 void save(){HabitStore.save(this,habits);HabitWidget.refresh(this);}
 TextView tx(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
 LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 void draw(){
  ScrollView sc=new ScrollView(this);page=vertical();page.setPadding(20,28,20,24);page.setBackgroundColor(Color.rgb(250,248,244));sc.addView(page);setContentView(sc);
  TextView logo=tx("habit bloom  ✿",16,green);logo.setTypeface(null,1);page.addView(logo);
  TextView title=tx(tab.equals("오늘")?"오늘, 나를 위한 작은 습관":tab,25,ink);title.setTypeface(null,1);LinearLayout.LayoutParams tpar=new LinearLayout.LayoutParams(-1,-2);tpar.topMargin=17;page.addView(title,tpar);
  LinearLayout nav=new LinearLayout(this);nav.setPadding(0,12,0,12);page.addView(nav);for(String x:new String[]{"오늘","달력","통계","설정"}){Button b=new Button(this);b.setText(x);b.setTextSize(12);b.setAllCaps(false);b.setTextColor(x.equals(tab)?Color.WHITE:green);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(x.equals(tab)?green:Color.rgb(232,241,234)));nav.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{tab=x;draw();});}
  body=vertical();page.addView(body);if(tab.equals("오늘"))todayView();else if(tab.equals("달력"))calendarView();else if(tab.equals("통계"))statsView();else settingsView();
 }
 void todayView(){
  TextView date=tx(new SimpleDateFormat("M월 d일 E요일",Locale.KOREA).format(new Date()),14,Color.GRAY);body.addView(date);
  int done=0;for(int i=0;i<habits.length();i++)if(HabitStore.done(habits.optJSONObject(i),HabitStore.today()))done++;
  int pct=habits.length()==0?0:Math.round(done*100f/habits.length());TextView p=tx("오늘의 달성률   "+pct+"%     ·     "+done+"/"+habits.length()+" 완료",16,green);p.setPadding(0,16,0,12);body.addView(p);
  for(int i=0;i<habits.length();i++)row(i);
  Button add=button("+  습관 추가");body.addView(add);add.setOnClickListener(v->habitDialog(-1));
  TextView note=tx("습관 카드를 길게 누르면 수정하거나 삭제할 수 있어요.",12,Color.GRAY);note.setPadding(0,15,0,0);body.addView(note);
 }
 Button button(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(green));return b;}
 void row(int index){JSONObject h=habits.optJSONObject(index);LinearLayout card=new LinearLayout(this);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(12,8,8,8);card.setBackgroundColor(Color.WHITE);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=9;body.addView(card,cp);
  CheckBox cb=new CheckBox(this);cb.setText(h.optString("name"));cb.setTextSize(16);cb.setTextColor(ink);cb.setButtonTintList(android.content.res.ColorStateList.valueOf(green));cb.setChecked(HabitStore.done(h,HabitStore.today()));card.addView(cb,new LinearLayout.LayoutParams(0,-2,1));
  TextView streak=tx("🔥"+HabitStore.streak(h),13,green);card.addView(streak);cb.setOnCheckedChangeListener((v,on)->{HabitStore.setDone(h,HabitStore.today(),on);save();draw();});
  card.setOnLongClickListener(v->{new AlertDialog.Builder(this).setItems(new String[]{"수정","삭제"},(d,w)->{if(w==0)habitDialog(index);else new AlertDialog.Builder(this).setMessage("이 습관을 삭제할까요?").setNegativeButton("취소",null).setPositiveButton("삭제",(x,y)->{JSONArray n=new JSONArray();for(int j=0;j<habits.length();j++)if(j!=index)n.put(habits.opt(j));habits=n;save();draw();}).show();}).show();return true;});
 }
 void habitDialog(int index){
  JSONObject old=index>=0?habits.optJSONObject(index):new JSONObject();LinearLayout box=vertical();box.setPadding(8,4,8,0);
  EditText name=new EditText(this);name.setSingleLine(true);name.setHint("습관 이름");name.setText(old.optString("name"));box.addView(name);
  CheckBox reminder=new CheckBox(this);reminder.setText("매일 알림 받기");reminder.setChecked(old.optBoolean("reminder",false));box.addView(reminder);
  Button time=button("알림 시간 설정");box.addView(time);final int[] hhmm={old.optInt("hour",9),old.optInt("minute",0)};time.setText(String.format(Locale.KOREA,"알림 시간  %02d:%02d",hhmm[0],hhmm[1]));time.setOnClickListener(v->new TimePickerDialog(this,(view,h,m)->{hhmm[0]=h;hhmm[1]=m;time.setText(String.format(Locale.KOREA,"알림 시간  %02d:%02d",h,m));},hhmm[0],hhmm[1],true).show());
  new AlertDialog.Builder(this).setTitle(index<0?"새 습관":"습관 수정").setView(box).setNegativeButton("취소",null).setPositiveButton("저장",(d,w)->{String n=name.getText().toString().trim();if(n.isEmpty())return;try{JSONObject h=index<0?new JSONObject():old;h.put("name",n);h.put("reminder",reminder.isChecked());h.put("hour",hhmm[0]);h.put("minute",hhmm[1]);if(index<0){h.put("history",new JSONArray());habits.put(h);}schedule(index<0?habits.length()-1:index,h);save();draw();}catch(Exception e){}}).show();
 }
 void schedule(int id,JSONObject h){Intent i=new Intent(this,ReminderReceiver.class).putExtra("habitId",id);PendingIntent pi=PendingIntent.getBroadcast(this,2000+id,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);am.cancel(pi);if(!h.optBoolean("reminder"))return;Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,h.optInt("hour",9));c.set(Calendar.MINUTE,h.optInt("minute",0));c.set(Calendar.SECOND,0);if(c.getTimeInMillis()<=System.currentTimeMillis())c.add(Calendar.DATE,1);am.setInexactRepeating(AlarmManager.RTC_WAKEUP,c.getTimeInMillis(),AlarmManager.INTERVAL_DAY,pi);}
 void calendarView(){
  LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER);body.addView(head);Button prev=new Button(this);prev.setText("‹");head.addView(prev);TextView month=tx(new SimpleDateFormat("yyyy년 M월",Locale.KOREA).format(shown.getTime()),18,ink);head.addView(month);Button next=new Button(this);next.setText("›");head.addView(next);prev.setOnClickListener(v->{shown.add(Calendar.MONTH,-1);draw();});next.setOnClickListener(v->{shown.add(Calendar.MONTH,1);draw();});
  TextView days=tx("월       화       수       목       금       토       일",13,green);days.setPadding(0,18,0,8);body.addView(days);
  Calendar c=(Calendar)shown.clone();c.set(Calendar.DAY_OF_MONTH,1);int offset=(c.get(Calendar.DAY_OF_WEEK)+5)%7;int max=c.getActualMaximum(Calendar.DAY_OF_MONTH);
  for(int r=0;r<6;r++){LinearLayout line=new LinearLayout(this);body.addView(line);for(int col=0;col<7;col++){int day=r*7+col-offset+1;TextView cell=tx(day>0&&day<=max?Integer.toString(day):"",14,ink);cell.setGravity(Gravity.CENTER);cell.setPadding(0,12,0,12);if(day>0&&day<=max){Calendar x=(Calendar)c.clone();x.set(Calendar.DAY_OF_MONTH,day);String ds=new SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(x.getTime());int n=0;for(int j=0;j<habits.length();j++)if(HabitStore.done(habits.optJSONObject(j),ds))n++;if(n>0)cell.setBackgroundColor(n>=habits.length()?Color.rgb(191,226,199):Color.rgb(232,242,231));}line.addView(cell,new LinearLayout.LayoutParams(0,-2,1));}}
  TextView hint=tx("색이 있는 날짜는 습관을 실천한 날입니다.",12,Color.GRAY);hint.setPadding(0,12,0,0);body.addView(hint);
 }
 void statsView(){
  int total=0,doneToday=0;for(int i=0;i<habits.length();i++){JSONObject h=habits.optJSONObject(i);total+=HabitStore.count(h);if(HabitStore.done(h,HabitStore.today()))doneToday++;}
  statCard("등록한 습관",habits.length()+"개");statCard("오늘 완료",doneToday+" / "+habits.length());statCard("누적 완료 기록",total+"회");
  TextView sub=tx("습관별 기록",18,ink);sub.setPadding(0,18,0,8);body.addView(sub);
  for(int i=0;i<habits.length();i++){JSONObject h=habits.optJSONObject(i);int n=HabitStore.count(h);TextView t=tx(h.optString("name")+"   ·   "+n+"회 완료   ·   최장 현재 연속 "+HabitStore.streak(h)+"일",14,ink);t.setPadding(12,14,12,14);t.setBackgroundColor(Color.WHITE);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=7;body.addView(t,p);}
 }
 void statCard(String a,String b){LinearLayout c=vertical();c.setPadding(14,12,14,12);c.setBackgroundColor(Color.WHITE);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=8;body.addView(c,p);c.addView(tx(a,13,Color.GRAY));c.addView(tx(b,23,green));}
 void settingsView(){
  TextView t=tx("내 기록은 이 기기 안에만 저장됩니다. 계정이나 서버로 전송하지 않습니다.",14,ink);t.setPadding(0,0,0,18);body.addView(t);
  Button ex=button("백업 파일 내보내기 (JSON)");body.addView(ex);ex.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"HabitBloom-backup.json");startActivityForResult(i,EXPORT);});
  Button im=button("백업 파일 가져오기");body.addView(im);im.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("application/json");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,IMPORT);});
  TextView warning=tx("주의: 앱 삭제 시 내부 기록이 삭제될 수 있습니다. 정기적으로 백업해 주세요.",12,Color.GRAY);warning.setPadding(0,15,0,0);body.addView(warning);
 }
 @Override protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);if(res!=RESULT_OK||data==null)return;Uri u=data.getData();try{if(req==EXPORT){OutputStream o=getContentResolver().openOutputStream(u);o.write(habits.toString(2).getBytes("UTF-8"));o.close();Toast.makeText(this,"백업 파일을 저장했습니다.",0).show();}else if(req==IMPORT){InputStream in=getContentResolver().openInputStream(u);ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))>0)out.write(buf,0,n);in.close();JSONArray a=new JSONArray(new String(out.toByteArray(),"UTF-8"));new AlertDialog.Builder(this).setMessage("현재 기록을 백업 파일 내용으로 교체할까요?").setNegativeButton("취소",null).setPositiveButton("가져오기",(d,w)->{habits=a;save();draw();Toast.makeText(this,"복원이 완료되었습니다.",0).show();}).show();}}catch(Exception e){Toast.makeText(this,"파일 처리 실패: "+e.getMessage(),1).show();}}
}
