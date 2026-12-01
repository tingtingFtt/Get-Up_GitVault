package com.gitvault.app;
import com.getcapacitor.*;
import com.getcapacitor.annotation.*;
@CapacitorPlugin(name="GitVaultSchedule",permissions={@Permission(alias="notifications",strings={android.Manifest.permission.POST_NOTIFICATIONS})})
public class GitVaultSchedulePlugin extends Plugin {
 @PluginMethod public void state(PluginCall call){try{call.resolve(JSObject.fromJSONObject(DailySyncSchedule.state(getContext())));}catch(Exception e){call.reject("读取每日任务设置失败",e);}}
 @PluginMethod public void configure(PluginCall call){try{if(call.getBoolean("enabled",false)&&!DailySyncSchedule.notificationsAllowed(getContext()))throw new IllegalStateException("请允许任务通知后再开启每日任务");DailySyncSchedule.configure(getContext(),call.getData());call.resolve(JSObject.fromJSONObject(DailySyncSchedule.state(getContext())));}catch(Exception e){call.reject(e.getMessage(),e);}}
 @PluginMethod public void cancel(PluginCall call){DailySyncSchedule.preferences(getContext()).edit().putString("cancelledDay",DailySyncSchedule.day()).commit();DailySyncGate.stop();call.resolve();}
 @PluginMethod public void foregroundFinished(PluginCall call){try{DailySyncSchedule.completed(getContext(),call.getData(),call.getBoolean("scheduled",false));call.resolve();}catch(Exception e){call.reject("每日任务回执保存失败",e);}}
 @PluginMethod public void uiPaused(PluginCall call){JSObject v=new JSObject();v.put("accepted",DailySyncGate.acknowledge(call.getData().optLong("epoch"),call.getBoolean("busy",true)));call.resolve(v);}
 @PluginMethod public void requestNotifications(PluginCall call){if(DailySyncSchedule.notificationsAllowed(getContext())){notificationResult(call);return;}requestPermissionForAlias("notifications",call,"notificationResult");}
 @PermissionCallback private void notificationResult(PluginCall call){JSObject v=new JSObject();v.put("granted",DailySyncSchedule.notificationsAllowed(getContext()));call.resolve(v);}
}
