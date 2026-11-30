#!/usr/bin/env python3
"""Compile real core sources with minimal Android stand-ins, then run JVM tests.
These stand-ins only support core tests; they do not validate Android rendering.
Requires Python 3 and JDK 11+ (no Android SDK or third-party packages).
"""
import pathlib, subprocess, tempfile
root = pathlib.Path(__file__).resolve().parents[1]
stubs = {
'android/content/Context.java': '''package android.content;
public class Context {
 public static final int MODE_PRIVATE=0;
 public static final String ALARM_SERVICE="alarm";
 public static final String NOTIFICATION_SERVICE="notification";
 public static android.app.AlarmManager testAlarmManager;
 public static android.app.NotificationManager testNotificationManager;
 public static final java.util.List<android.content.Intent> startedServices=new java.util.ArrayList<>();
 private final java.util.Map<String,SharedPreferences> stores=new java.util.HashMap<>();
 public SharedPreferences getSharedPreferences(String n,int m){
  return stores.computeIfAbsent(n,k->new SharedPreferences());}
 public Object getSystemService(String n){
  if (ALARM_SERVICE.equals(n)) return testAlarmManager;
  if (NOTIFICATION_SERVICE.equals(n)) return testNotificationManager;
  return null;
 }
 public void startService(android.content.Intent i){startedServices.add(i);}
 public void startForegroundService(android.content.Intent i){startedServices.add(i);}
}''',
'android/content/Intent.java': '''package android.content;
import java.util.*;
public class Intent {
 public static final int FLAG_ACTIVITY_NEW_TASK=268435456;
 public static final int FLAG_ACTIVITY_CLEAR_TOP=67108864;
 private String action; private final Map<String,Object> extras=new HashMap<>();
 public Intent(){}
 public Intent(Context c, Class<?> cls){}
 public Intent setAction(String a){action=a; return this;}
 public Intent setFlags(int f){return this;}
 public String getAction(){return action;}
 public Intent putExtra(String k,long v){extras.put(k,v); return this;}
 public Intent putExtra(String k,int v){extras.put(k,v); return this;}
 public Intent putExtra(String k,boolean v){extras.put(k,v); return this;}
 public Intent putExtra(String k,String v){extras.put(k,v); return this;}
 public long getLongExtra(String k,long d){Object v=extras.get(k); return v instanceof Number?((Number)v).longValue():d;}
 public int getIntExtra(String k,int d){Object v=extras.get(k); return v instanceof Number?((Number)v).intValue():d;}
 public boolean getBooleanExtra(String k,boolean d){Object v=extras.get(k); return v instanceof Boolean?(Boolean)v:d;}
 public String getStringExtra(String k){Object v=extras.get(k); return v instanceof String?(String)v:null;}
}''',
'android/content/BroadcastReceiver.java': '''package android.content;
public abstract class BroadcastReceiver {
 public abstract void onReceive(Context ctx, Intent in);
}''',
'android/app/AlarmManager.java': '''package android.app;
import java.util.*;
public class AlarmManager {
 public static final int RTC_WAKEUP=0;
 /** Trigger times armed by the set methods (test recording). */
 public static final List<Long> armedTimes=new ArrayList<>();
 public static final List<PendingIntent> armedIntents=new ArrayList<>();
 public static class AlarmClockInfo {
  private final long trigger; private final PendingIntent show;
  public AlarmClockInfo(long t, PendingIntent s){trigger=t; show=s;}
  public long getTriggerTime(){return trigger;}
 }
 public void cancel(PendingIntent pi){}
 public boolean canScheduleExactAlarms(){return true;}
 public void setAlarmClock(AlarmClockInfo info, PendingIntent pi){
  armedTimes.add(info.getTriggerTime()); armedIntents.add(pi);}
 public void setExactAndAllowWhileIdle(int type,long when,PendingIntent pi){
  armedTimes.add(when); armedIntents.add(pi);}
 public void setAndAllowWhileIdle(int type,long when,PendingIntent pi){
  armedTimes.add(when); armedIntents.add(pi);}
 public void set(int type,long when,PendingIntent pi){
  armedTimes.add(when); armedIntents.add(pi);}
}''',
'android/app/PendingIntent.java': '''package android.app;
import android.content.Context;
import android.content.Intent;
public class PendingIntent {
 public static final int FLAG_UPDATE_CURRENT=1;
 public static final int FLAG_IMMUTABLE=2;
 private final int req; private final Intent intent;
 private PendingIntent(int r, Intent i){req=r; intent=i;}
 public static PendingIntent getBroadcast(Context c,int req,Intent i,int flags){
  return new PendingIntent(req,i);}
 public static PendingIntent getActivity(Context c,int req,Intent i,int flags){
  return new PendingIntent(req,i);}
 public Intent getIntent(){return intent;}
 public int getRequestCode(){return req;}
}''',
# Compile-only stand-ins for the receiver's fallback-notification path (v2.7);
# the harness never executes it (the stub Context starts services fine).
'android/app/Notification.java': '''package android.app;
import android.content.Context;
import android.app.PendingIntent;
public class Notification {
 public static class Builder {
  public Builder(Context c){}
  public Builder(Context c, String channel){}
  public Builder setSmallIcon(int i){return this;}
  public Builder setContentTitle(CharSequence t){return this;}
  public Builder setContentText(CharSequence t){return this;}
  public Builder setContentIntent(PendingIntent pi){return this;}
  public Builder setAutoCancel(boolean b){return this;}
  public Builder setFullScreenIntent(PendingIntent pi, boolean b){return this;}
  public Notification build(){return new Notification();}
 }
}''',
'android/app/NotificationChannel.java': '''package android.app;
public class NotificationChannel {
 public NotificationChannel(String id, CharSequence name, int importance){}
 public void setDescription(String d){}
}''',
'android/app/NotificationManager.java': '''package android.app;
public class NotificationManager {
 public static final int IMPORTANCE_HIGH=4;
 /** Notifications posted by notify() (test recording). */
 public static final java.util.List<Integer> postedIds=new java.util.ArrayList<>();
 public void createNotificationChannel(NotificationChannel ch){}
 public void notify(int id, Notification n){postedIds.add(id);}
}''',
'android/R.java': '''package android;
public final class R {
 public static final class drawable { public static final int ic_lock_idle_alarm=0; }
}''',
'android/os/Build.java': '''package android.os;
public class Build {
 public static class VERSION { public static final int SDK_INT=34; }
}''',
'android/content/SharedPreferences.java': '''package android.content;
import java.util.*;
public class SharedPreferences {
 private final Map<String,Object> m=new HashMap<>();
 public int getInt(String k,int d){return (Integer)m.getOrDefault(k,d);}
 public long getLong(String k,long d){return (Long)m.getOrDefault(k,d);}
 public float getFloat(String k,float d){return (Float)m.getOrDefault(k,d);}
 public boolean getBoolean(String k,boolean d){return (Boolean)m.getOrDefault(k,d);}
 public boolean contains(String k){return m.containsKey(k);}
 public String getString(String k,String d){return (String)m.getOrDefault(k,d);}
 @SuppressWarnings("unchecked") public Set<String> getStringSet(String k,Set<String>d){return (Set<String>)m.getOrDefault(k,d);}
 public Editor edit(){return new Editor();}
 public class Editor {
  public Editor putInt(String k,int v){m.put(k,v);return this;}
  public Editor putLong(String k,long v){m.put(k,v);return this;}
  public Editor putFloat(String k,float v){m.put(k,v);return this;}
  public Editor putBoolean(String k,boolean v){m.put(k,v);return this;}
  public Editor putString(String k,String v){m.put(k,v);return this;}
  public Editor putStringSet(String k,Set<String>v){m.put(k,v);return this;}
  public void apply(){}
 }
}''',
'android/text/format/DateFormat.java': '''package android.text.format;
public class DateFormat {public static boolean is24HourFormat(android.content.Context c){return false;}}''',
'android/view/View.java':'package android.view; public class View {}',
'android/view/ViewGroup.java':'''package android.view; public class ViewGroup extends View {
public int getChildCount(){return 0;} public View getChildAt(int i){return null;}}''',
# Minimal org.json stand-ins: only enough to COMPILE Weather.java. The JSON
# parsing paths are never executed headlessly (no network); any call throws.
'org/json/JSONObject.java':'''package org.json;
public class JSONObject {
 public JSONObject(){}
 public JSONObject(String s){throw new UnsupportedOperationException("no JSON headlessly");}
 public JSONObject getJSONObject(String k){throw new UnsupportedOperationException("no JSON headlessly");}
 public double getDouble(String k){throw new UnsupportedOperationException("no JSON headlessly");}
 public int getInt(String k){throw new UnsupportedOperationException("no JSON headlessly");}
 public double optDouble(String k,double d){return d;}
 public int optInt(String k,int d){return d;}
 public boolean has(String k){return false;}
 public String getString(String k){throw new UnsupportedOperationException("no JSON headlessly");}
 public JSONArray optJSONArray(String k){return null;}
 public JSONArray getJSONArray(String k){throw new UnsupportedOperationException("no JSON headlessly");}
}''',
'org/json/JSONArray.java':'''package org.json;
public class JSONArray {
 public int length(){return 0;}
 public String getString(int i){throw new UnsupportedOperationException("no JSON headlessly");}
 public double getDouble(int i){throw new UnsupportedOperationException("no JSON headlessly");}
 public int getInt(int i){throw new UnsupportedOperationException("no JSON headlessly");}
 public double optDouble(int i,double d){return d;}
}''',
'android/widget/TextView.java':'''package android.widget; public class TextView extends android.view.View {
private CharSequence text=""; public CharSequence getText(){return text;}
public void setText(CharSequence s){text=s;} public void setTextLocale(java.util.Locale l){}
public void setLetterSpacing(float f){} }''',
'android/widget/EditText.java':'''package android.widget; public class EditText extends TextView {
public CharSequence getHint(){return null;} public void setHint(CharSequence s){}}'''
}
with tempfile.TemporaryDirectory(prefix='salatona-tests-') as tmp:
 tmp=pathlib.Path(tmp)
 sources=[]
 for name,text in stubs.items():
  p=tmp/name; p.parent.mkdir(parents=True,exist_ok=True); p.write_text(text); sources.append(str(p))
 for name in ['PrayerTimes','PrayerCalc','Daylight','Prefs','Lang','Cities','RamadanWindow','WindMath','AthanTiming','IslamicEvents','AthanScheduler','AthanAlarmReceiver','Weather','AthanNotifPolicy','SkyScene']:
  sources.append(str(root/'app/java/com/leo/salah'/f'{name}.java'))
 # Compile-only stand-ins for classes the scheduler/receiver reference but the
 # harness never runs (real MainActivity/AthanOverlayService need the Android UI).
 for name in ['MainActivity','AthanOverlayService']:
  p=tmp/'com/leo/salah'/f'{name}.java'; p.parent.mkdir(parents=True,exist_ok=True)
  p.write_text(f'package com.leo.salah;\npublic class {name} {{}}\n'); sources.append(str(p))
 sources += [str(root/'test/DstTest.java'),str(root/'test/headless/CoreRegressionTest.java'),
             str(root/'test/headless/PropertyTests.java')]
 subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-d',str(tmp),*sources],check=True)
 for test in ['DstTest','CoreRegressionTest','PropertyTests']:
  subprocess.run(['java','-Dsalatona.root='+str(root),'-cp',str(tmp),test],check=True)
 # Parse every production Java file with the JDK compiler, without Android type resolution.
 subprocess.run(['java',str(root/'test/headless/ParseSources.java'),str(root/'app/java')],check=True)
