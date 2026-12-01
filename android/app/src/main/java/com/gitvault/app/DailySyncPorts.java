package com.gitvault.app;
import android.content.Context;
import android.os.*;
import android.webkit.WebView;
import com.getcapacitor.*;
import java.lang.reflect.Method;
import java.util.*;
import org.json.*;
/** Only bundled code may use these ports. Activity, picker and installer APIs
 * are excluded; the tested Git and managed-directory implementations are reused. */
final class DailySyncPorts {
 private final Handler main=new Handler(Looper.getMainLooper());private final java.util.function.BiConsumer<String,String> event;
 private final Map<String,Map<String,Method>> methods=new HashMap<>();private final Map<String,Plugin> plugins=new HashMap<>();
 final GitVaultNativePlugin files;final GitVaultGitPlugin git;volatile WebView view;
 DailySyncPorts(Context context,java.util.function.BiConsumer<String,String> event){
  this.event=event;
  files=new GitVaultNativePlugin(){@Override public Context getContext(){return context;}@Override protected boolean backgroundHost(){return true;}@Override protected void notifyListeners(String name,JSObject value){emit("GitVaultNative",name,value);}};
  git=new GitVaultGitPlugin(){@Override public Context getContext(){return context;}@Override protected void notifyListeners(String name,JSObject value){emit("GitVaultGit",name,value);}};
  Set<String> allowed=new HashSet<>(Arrays.asList("readVault","writeVault","recordIndex","readRecords","beginRecordMigration","stageRecordMigration","finishRecordMigration","archiveRecordBackup","commitRecords","folderCancel","folderStatus","folderBegin","folderList","folderFile","folderRead","folderFinish","folderAttach","folderClear","folderDiscard","folderPut","folderCopy","folderCleanTemporary"));
  register("GitVaultNative",files,GitVaultNativePlugin.class,allowed);register("GitVaultGit",git,GitVaultGitPlugin.class,null);
 }
 private void register(String id,Plugin plugin,Class<?> type,Set<String> allowed){Map<String,Method> entries=new HashMap<>();for(Method method:type.getDeclaredMethods())if(method.getAnnotation(PluginMethod.class)!=null&&(allowed==null||allowed.contains(method.getName())))entries.put(method.getName(),method);plugins.put(id,plugin);methods.put(id,entries);}
 JSONArray headers()throws Exception{JSONArray headers=new JSONArray();for(String plugin:plugins.keySet()){JSONArray list=new JSONArray();for(String name:methods.get(plugin).keySet())list.put(new JSONObject().put("name",name).put("rtype","promise"));list.put(new JSONObject().put("name","addListener").put("rtype","callback"));list.put(new JSONObject().put("name","removeListener").put("rtype","promise"));headers.put(new JSONObject().put("name",plugin).put("methods",list));}return headers;}
 String bootstrap(JSONObject worker)throws Exception{return "<script>window.__gitvaultDailyWorker="+worker.toString().replace("<","\\u003c")+";window.androidBridge={};(()=>{let sequence=0;const pending=new Map(),listeners=new Map();const cap=window.Capacitor={PluginHeaders:"+headers()+"};cap.nativePromise=(plugin,method,options={})=>{if(method==='removeListener'){listeners.delete(options.callbackId);return Promise.resolve();}return new Promise((resolve,reject)=>{const id=String(++sequence);pending.set(id,{resolve,reject});GitVaultDaily.call(JSON.stringify({id,plugin,method,options}));});};cap.nativeCallback=(plugin,method,options,callback)=>{if(method!=='addListener')return Promise.reject(Error('Unsupported callback'));const id='listener-'+(++sequence);listeners.set(id,{plugin,event:options.eventName,callback});return Promise.resolve(id);};window.__gitvaultNativeReply=(id,ok,value)=>{const entry=pending.get(id);if(!entry)return;pending.delete(id);if(ok)entry.resolve(value);else entry.reject(Object.assign(Error(value.message||'Native task failed'),value));};window.__gitvaultNativeEvent=(plugin,name,value)=>{for(const item of listeners.values())if(item.plugin===plugin&&item.event===name)item.callback(value);};})();</script>";}
 private void evaluate(String script){main.post(()->{WebView current=view;if(current!=null)current.evaluateJavascript(script,null);});}
 private void emit(String plugin,String name,JSObject value){evaluate("window.__gitvaultNativeEvent&&window.__gitvaultNativeEvent("+JSONObject.quote(plugin)+","+JSONObject.quote(name)+","+value+")");if(!value.optString("message").isEmpty())event.accept(name,value.optString("message"));}
 void call(String payload){try{
  JSONObject data=new JSONObject(payload);String id=data.getString("id"),plugin=data.getString("plugin"),name=data.getString("method");Method method=methods.getOrDefault(plugin,Collections.emptyMap()).get(name);
  if(method==null){JSObject error=new JSObject();error.put("message","后台不允许调用此原生方法");reply(id,false,error);return;}
  JSObject options=JSObject.fromJSONObject(data.optJSONObject("options")==null?new JSONObject():data.getJSONObject("options"));
  PluginCall call=new PluginCall(null,plugin,id,name,options){@Override public void resolve(JSObject value){reply(id,true,value==null?new JSObject():value);}@Override public void resolve(){resolve(new JSObject());}@Override public void reject(String message,String code,Exception ex,JSObject value){JSObject error=new JSObject();error.put("message",message);error.put("code",code);if(value!=null)error.put("data",value);reply(id,false,error);}@Override public void errorCallback(String message){reject(message);}};
  try{method.invoke(plugins.get(plugin),call);}catch(Exception error){call.reject(error.getCause()==null?error.getMessage():error.getCause().getMessage());}
 }catch(Exception error){event.accept("fatal","后台原生调用失败："+CrashDiagnostics.safe(error.getMessage(),300));}}
 private void reply(String id,boolean ok,JSObject value){evaluate("window.__gitvaultNativeReply&&window.__gitvaultNativeReply("+JSONObject.quote(id)+","+ok+","+value+")");}
 void stop(){git.requestStopAll();files.requestStopAll();evaluate("window.__gitvaultDailyCancelled=true;window.__gitvaultCancelDaily&&window.__gitvaultCancelDaily()");}
 void close()throws InterruptedException{stop();git.handleOnDestroy();files.handleOnDestroy();while(!git.awaitBackgroundStop()||!files.awaitBackgroundStop()){}view=null;}
}
