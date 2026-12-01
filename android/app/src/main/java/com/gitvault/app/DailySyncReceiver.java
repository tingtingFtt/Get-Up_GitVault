package com.gitvault.app;
import android.content.*;
public class DailySyncReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){if(DailySyncSchedule.CANCEL.equals(intent.getAction())){DailySyncSchedule.preferences(context).edit().putString("cancelledDay",DailySyncSchedule.day()).commit();DailySyncGate.stop();return;}final PendingResult result=goAsync();new Thread(()->{try{if(!DailySyncGate.active())DailySyncSchedule.enqueue(context,DailySyncSchedule.settings(context),true);}catch(Exception e){DailySyncSchedule.update(context,"每日任务调度失败："+e.getMessage(),"失败",true);}finally{result.finish();}},"gitvault-clock-change").start();}
}
