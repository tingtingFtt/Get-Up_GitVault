package com.gitvault.app;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import androidx.core.content.ContextCompat;
import androidx.work.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
final class DailySyncSchedule {
 static final String NAME="gitvault-daily-sync",CHANNEL="gitvault-daily",CANCEL="com.gitvault.app.CANCEL_DAILY";
 static SharedPreferences preferences(Context c){return c.getSharedPreferences("gitvault_daily",0);}
 static JSONObject settings(Context c)throws Exception{String v=preferences(c).getString("settings","");return v.isEmpty()?defaults():validate(new JSONObject(v));}
 static JSONObject defaults()throws Exception{return new JSONObject().put("enabled",false).put("time","03:00").put("wifiOnly",true).put("chargingOnly",false).put("mode","sync").put("scope","bound");}
 static JSONObject validate(JSONObject v)throws Exception{
  String time=v.optString("time","03:00"),mode=v.optString("mode","sync"),scope=v.optString("scope","bound");
  if(!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")||!Arrays.asList("sync","check").contains(mode)||!Arrays.asList("bound","all").contains(scope))throw new IllegalArgumentException("每日任务设置无效");
  return new JSONObject().put("enabled",v.optBoolean("enabled",false)).put("time",time).put("wifiOnly",v.optBoolean("wifiOnly",true)).put("chargingOnly",v.optBoolean("chargingOnly",false)).put("mode",mode).put("scope",scope);
 }
 static long delay(String time,long now){Calendar t=Calendar.getInstance();t.setTimeInMillis(now);String[] p=time.split(":");t.set(Calendar.HOUR_OF_DAY,Integer.parseInt(p[0]));t.set(Calendar.MINUTE,Integer.parseInt(p[1]));t.set(Calendar.SECOND,0);t.set(Calendar.MILLISECOND,0);if(t.getTimeInMillis()<=now)t.add(Calendar.DAY_OF_YEAR,1);return t.getTimeInMillis()-now;}
 static synchronized void configure(Context c,JSONObject input)throws Exception{
  JSONObject v=validate(input);if(DailySyncGate.active()&&v.optBoolean("enabled"))throw new IllegalStateException("请先停止当前后台任务，再修改设置");
  if(!preferences(c).edit().putString("settings",v.toString()).commit())throw new java.io.IOException("每日设置未保存，请检查存储空间");enqueue(c,v,true);
 }
 static synchronized void enqueue(Context c,JSONObject v,boolean replace)throws Exception{
  if(!replace)v=settings(c);WorkManager manager=WorkManager.getInstance(c);
  if(!v.optBoolean("enabled")){DailySyncGate.stop();manager.cancelUniqueWork(NAME);return;}
  long now=System.currentTimeMillis(),wait=delay(v.getString("time"),now);
  PeriodicWorkRequest request=request(v).setNextScheduleTimeOverride(now+wait).build();
  if(replace||!preferences(c).contains("nextDue"))if(!preferences(c).edit().putLong("nextDue",now+wait).commit())throw new java.io.IOException("每日任务时间未保存");
  manager.enqueueUniquePeriodicWork(NAME,replace?ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE:ExistingPeriodicWorkPolicy.KEEP,request).getResult().get(8,TimeUnit.SECONDS);
 }
 static PeriodicWorkRequest.Builder request(JSONObject v){Constraints constraints=new Constraints.Builder().setRequiredNetworkType(v.optBoolean("wifiOnly",true)?NetworkType.UNMETERED:NetworkType.CONNECTED).setRequiresCharging(v.optBoolean("chargingOnly")).setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build();return new PeriodicWorkRequest.Builder(DailySyncWorker.class,24,TimeUnit.HOURS).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).addTag(NAME);}
 static void realign(Context c)throws Exception{JSONObject v=settings(c);if(!v.optBoolean("enabled"))return;WorkManager manager=WorkManager.getInstance(c);for(WorkInfo info:manager.getWorkInfosForUniqueWork(NAME).get(8,TimeUnit.SECONDS))if(!info.getState().isFinished())manager.updateWork(request(v).setId(info.getId()).setNextScheduleTimeOverride(preferences(c).getLong("nextDue",System.currentTimeMillis()+delay(v.getString("time"),System.currentTimeMillis()))).build()).get(8,TimeUnit.SECONDS);}
 static JSONObject state(Context c)throws Exception{SharedPreferences p=preferences(c);return new JSONObject().put("due",due(c)&&conditionsMet(c,settings(c))).put("settings",settings(c)).put("running",DailySyncGate.active()).put("message",p.getString("message","")).put("lastFinishedAt",p.getString("finished","")).put("lastResult",p.getString("result",""));}
 static boolean due(Context c)throws Exception{return settings(c).optBoolean("enabled")&&System.currentTimeMillis()>=preferences(c).getLong("nextDue",Long.MAX_VALUE)&&!day().equals(preferences(c).getString("cancelledDay",""));}
 static boolean notificationsAllowed(Context c){return Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(c,android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;}
 static boolean conditionsMet(Context c,JSONObject settings){
  if(!notificationsAllowed(c))return false;android.net.ConnectivityManager network=(android.net.ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);android.net.NetworkInfo info=network.getActiveNetworkInfo();if(info==null||!info.isConnected()||settings.optBoolean("wifiOnly",true)&&network.isActiveNetworkMetered())return false;
  Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(battery!=null){int status=battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1);boolean charging=status==BatteryManager.BATTERY_STATUS_CHARGING||status==BatteryManager.BATTERY_STATUS_FULL;if(settings.optBoolean("chargingOnly")&&!charging)return false;int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,100),scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,100);if(!charging&&scale>0&&level*100/scale<=15)return false;}return true;
 }
 static void completed(Context c,JSONObject r,boolean scheduled)throws Exception{
  boolean cancelled=r.optBoolean("cancelled");update(c,r.optString("message","每日任务完成"),cancelled?"已停止":r.optInt("failed")>0||r.optBoolean("error")?"部分失败":"已完成",true);
  if(scheduled&&cancelled)preferences(c).edit().putString("cancelledDay",day()).commit();
  if(scheduled&&(cancelled||!r.optBoolean("retry"))){preferences(c).edit().putLong("nextDue",System.currentTimeMillis()+delay(settings(c).getString("time"),System.currentTimeMillis())).commit();realign(c);}
 }
 static void update(Context c,String message,String result,boolean finished){SharedPreferences.Editor e=preferences(c).edit().putString("message",CrashDiagnostics.safe(message,700));if(finished)e.putString("finished",timestamp()).putString("result",result);e.commit();}
 static String timestamp(){java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());}
 static String day(){return new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date());}
}
