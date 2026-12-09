package com.privatehabit.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

public class HabitStore {
 static SharedPreferences p(Context c){return c.getSharedPreferences("habits",0);}
 public static String today(){return new SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(new Date());}
 public static JSONArray load(Context c){try{return new JSONArray(p(c).getString("items","[]"));}catch(Exception e){return new JSONArray();}}
 public static void save(Context c,JSONArray a){p(c).edit().putString("items",a.toString()).apply();}
 public static boolean done(JSONObject h,String day){JSONArray a=h.optJSONArray("history");if(a==null)return false;for(int i=0;i<a.length();i++)if(day.equals(a.optString(i)))return true;return false;}
 public static void setDone(JSONObject h,String day,boolean value){JSONArray old=h.optJSONArray("history");JSONArray n=new JSONArray();if(old!=null)for(int i=0;i<old.length();i++)if(!day.equals(old.optString(i)))n.put(old.optString(i));if(value)n.put(day);try{h.put("history",n);}catch(Exception e){}}
 public static int streak(JSONObject h){int s=0;Calendar c=Calendar.getInstance();for(int i=0;i<400;i++){String d=new SimpleDateFormat("yyyy-MM-dd",Locale.KOREA).format(c.getTime());if(done(h,d))s++;else if(i>0)break;c.add(Calendar.DATE,-1);}return s;}
 public static int count(JSONObject h){JSONArray a=h.optJSONArray("history");return a==null?0:a.length();}
 public static boolean scheduled(JSONObject h,Calendar c){String days=h.optString("days","1111111");int idx=(c.get(Calendar.DAY_OF_WEEK)+5)%7;return idx<days.length()&&days.charAt(idx)=='1';}
}
