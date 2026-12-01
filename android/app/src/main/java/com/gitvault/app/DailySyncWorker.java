package com.gitvault.app;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.webkit.*;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
/** WorkManager owns execution lifetime; a private offscreen host runs exactly
 * the same synchronization and encrypted storage code as manual updates. */
public class DailySyncWorker extends Worker {
 static final int NOTIFICATION=27841;
 private final Handler main=new Handler(Looper.getMainLooper());private final CountDownLatch complete=new CountDownLatch(1);private final AtomicBoolean cancelled=new AtomicBoolean();
 private volatile DailySyncPorts ports;private volatile WebView view;private volatile JSONObject result;private volatile boolean ready;private long notified;
 public DailySyncWorker(@NonNull Context context,@NonNull WorkerParameters parameters){super(context,parameters);}
 private Notification notification(String message){
  Context c=getApplicationContext();NotificationManager manager=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(new NotificationChannel(DailySyncSchedule.CHANNEL,"每日项目同步",NotificationManager.IMPORTANCE_LOW));
  PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  PendingIntent stop=PendingIntent.getBroadcast(c,0,new Intent(c,DailySyncReceiver.class).setAction(DailySyncSchedule.CANCEL),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  return new NotificationCompat.Builder(c,DailySyncSchedule.CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("GitVault 每日任务").setContentText(message).setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"取消本次任务",stop).build();
 }
 private ForegroundInfo foregroundInfo(String message){return Build.VERSION.SDK_INT>=29?new ForegroundInfo(NOTIFICATION,notification(message),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC):new ForegroundInfo(NOTIFICATION,notification(message));}
 private void progress(String message){long now=android.os.SystemClock.elapsedRealtime();if(now-notified<1000)return;notified=now;String safe=CrashDiagnostics.safe(message,300);DailySyncSchedule.update(getApplicationContext(),safe,"运行中",false);setForegroundAsync(foregroundInfo(safe));}
 public final class Runtime {
  @JavascriptInterface public void call(String payload){DailySyncPorts current=ports;if(current!=null)current.call(payload);}
  @JavascriptInterface public void progress(String message){DailySyncWorker.this.progress(message);}
  @JavascriptInterface public void started(){ready=true;}
  @JavascriptInterface public void finish(String payload){try{if(result==null)result=new JSONObject(payload);}catch(Exception error){result=new JSONObject();}complete.countDown();}
 }
 protected DailySyncPorts createPorts(){return new DailySyncPorts(getApplicationContext(),(event,message)->{if(event.equals("fatal"))failure(message);else progress(message);});}
 protected String backgroundBootstrap(DailySyncPorts adapter,JSONObject worker)throws Exception{return adapter.bootstrap(worker);}
 private void start(JSONObject settings)throws Exception{
  DailySyncPorts adapter=createPorts();ports=adapter;JSONObject worker=new JSONObject().put("id",getId().toString()).put("day",DailySyncSchedule.day()).put("settings",settings);String bootstrap=backgroundBootstrap(adapter,worker);
  main.post(()->{try{
   if(cancelled.get()||isStopped()){complete.countDown();return;}
   WebView web=new WebView(new android.view.ContextThemeWrapper(getApplicationContext(),R.style.AppTheme));view=web;adapter.view=web;
   web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.addJavascriptInterface(new Runtime(),"GitVaultDaily");
   web.setWebViewClient(new WebViewClient(){
    @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){return true;}
    @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest request){
     android.net.Uri uri=request.getUrl();if(!"https".equals(uri.getScheme())||!"localhost".equals(uri.getHost()))return null;
     try{String path=uri.getPath();if(path==null||path.equals("/"))path="/index.html";String relative=path.substring(1);ExportPath.validate(relative);InputStream input=getApplicationContext().getAssets().open("public/"+relative);String mime=relative.endsWith(".js")?"application/javascript":relative.endsWith(".css")?"text/css":relative.endsWith(".html")?"text/html":relative.endsWith(".svg")?"image/svg+xml":relative.endsWith(".json")?"application/json":"application/octet-stream";
      if(relative.equals("index.html")){String html=GitVaultGitPlugin.readText(input,1024*1024);html=html.replace("<head>","<head>"+bootstrap);input=new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));}
      Map<String,String> headers=new HashMap<>();headers.put("Cache-Control","no-store");headers.put("Content-Security-Policy","default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; connect-src https:; img-src 'self' data:; frame-src 'none'; base-uri 'none'; form-action 'none'");return new WebResourceResponse(mime,"UTF-8",200,"OK",headers,input);
     }catch(Exception error){return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    }
    @android.annotation.TargetApi(26) @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){failure("后台渲染进程已退出，项目与已完成结果保留");return true;}
    @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame())failure("后台资源无法加载："+error.getDescription());}
   });web.loadUrl("https://localhost/index.html?gitvault-daily=1");
  }catch(Throwable error){failure("后台执行环境启动失败："+error.getMessage());}});
 }
 private void failure(String message){try{result=new JSONObject().put("error",true).put("message",CrashDiagnostics.safe(message,500));}catch(Exception ignored){}complete.countDown();}
 private void cancel(){cancelled.set(true);DailySyncPorts current=ports;if(current!=null)current.stop();}
 @Override public void onStopped(){cancel();super.onStopped();}
 @NonNull @Override public Result doWork(){
  Context c=getApplicationContext();boolean lease=false;
  try{
   JSONObject settings=DailySyncSchedule.settings(c);if(!DailySyncSchedule.due(c))return Result.success();
   if(!DailySyncSchedule.notificationsAllowed(c)){DailySyncSchedule.update(c,"任务通知权限已关闭，请在设置中重新允许","等待权限",true);return Result.success();}
   if(!DailySyncSchedule.notificationsAllowed(c)){DailySyncSchedule.update(c,"通知权限已关闭，请重新允许后恢复每日任务","待处理",true);return Result.success();}
   lease=DailySyncGate.begin(this::cancel);if(!lease)return Result.retry();
   SharedPreferences budget=DailySyncSchedule.preferences(c);String today=DailySyncSchedule.day();int runs=today.equals(budget.getString("runsDay",""))?budget.getInt("runs",0):0;
   if(runs>=6){DailySyncSchedule.completed(c,new JSONObject().put("error",true).put("message","今日后台任务多次中断，进度已保留；可手动执行或等待明天"),true);return Result.success();}
   budget.edit().putString("runsDay",today).putInt("runs",runs+1).commit();
   setForegroundAsync(foregroundInfo("准备检查项目更新，可取消")).get(20,TimeUnit.SECONDS);
   DailySyncSchedule.update(c,"正在启动每日后台任务","运行中",false);start(settings);long start=android.os.SystemClock.elapsedRealtime(),deadline=start+25*60*1000,stopAt=0;
   while(!complete.await(1,TimeUnit.SECONDS)){
    long now=android.os.SystemClock.elapsedRealtime();if(!ready&&now-start>60000){failure("后台资源未能及时启动，请查看日志后重试");cancel();break;}
    if(isStopped()||cancelled.get()||now>=deadline){cancel();if(stopAt==0)stopAt=now;if(now-stopAt>45000)break;}
   }
   boolean stopped=cancelled.get()||isStopped();String message=result!=null?result.optString("message","每日任务已停止，结果保留"):"每日任务已中断，已保存进度，下次继续";
   DailySyncSchedule.update(c,message,stopped?"已停止":result!=null&&result.optBoolean("error")?"失败":"已完成",true);
   if(!stopped&&result!=null)DailySyncSchedule.completed(c,result,true);
   if(stopped){if(today.equals(budget.getString("cancelledDay",""))){DailySyncSchedule.completed(c,new JSONObject().put("cancelled",true).put("message",message),true);return Result.success();}return Result.retry();}
   return result==null||result.optBoolean("retry")?Result.retry():Result.success();
  }catch(Throwable error){DailySyncSchedule.update(c,"每日后台任务未完成："+CrashDiagnostics.safe(error.getMessage(),500),"失败",true);return getRunAttemptCount()<2?Result.retry():Result.success();}
  finally{
   boolean interrupted=Thread.interrupted();if(ports!=null)for(;;){try{ports.close();break;}catch(InterruptedException stopped){interrupted=true;}}
   WebView current=view;ports=null;view=null;main.post(()->{if(current!=null){current.removeJavascriptInterface("GitVaultDaily");current.stopLoading();current.destroy();}});
   if(lease)DailySyncGate.end();if(interrupted)Thread.currentThread().interrupt();
  }
 }
}
