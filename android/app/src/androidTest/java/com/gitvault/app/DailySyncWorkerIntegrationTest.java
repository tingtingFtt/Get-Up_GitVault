package com.gitvault.app;
import android.content.*;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.*;
import android.os.Build;
import android.security.keystore.*;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.*;
import androidx.work.testing.TestWorkerBuilder;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import javax.crypto.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class DailySyncWorkerIntegrationTest {
 static Context fixture;static boolean block;private Context context;private String name;private EncryptedProjectRecords records;private ExecutorService executor;private Map<String,?> saved;
 public static class TestHost extends DailySyncWorker {
  public TestHost(Context context,WorkerParameters parameters){super(context,parameters);}
  @Override protected DailySyncPorts createPorts(){return new DailySyncPorts(fixture,(event,message)->{});}
  @Override protected String backgroundBootstrap(DailySyncPorts adapter,JSONObject worker)throws Exception{return adapter.bootstrap(worker)+"<script>for(const key of ['gitvault_daily_journal_v1','gitvault_global_token','gitvault_repos_v8','gitvault_repos_v7'])localStorage.removeItem(key);window.fetch=async(input,init={})=>{if(init.method&&init.method!=='GET')throw Error('Unexpected remote write');if(String(input).includes('/repos/source/project/git/ref/heads/main')){"+(block?"return new Promise((resolve,reject)=>{init.signal.addEventListener('abort',()=>reject(init.signal.reason),{once:true});});":"return new Response(JSON.stringify({object:{type:'commit',sha:'new-source'}}),{status:200});")+"}throw Error('Unexpected request: '+input);};</script>";}
 }
 @Before public void setup()throws Exception{
  context=ApplicationProvider.getApplicationContext();if(Build.VERSION.SDK_INT>=33)InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(context.getPackageName(),android.Manifest.permission.POST_NOTIFICATIONS);
  executor=Executors.newSingleThreadExecutor();saved=new HashMap<>(DailySyncSchedule.preferences(context).getAll());name="daily-fixture-"+UUID.randomUUID()+".db";
  fixture=new ContextWrapper(context){@Override public java.io.File getDatabasePath(String ignored){return context.getDatabasePath(name);}@Override public SQLiteDatabase openOrCreateDatabase(String ignored,int mode,SQLiteDatabase.CursorFactory factory){return context.openOrCreateDatabase(name,mode,factory);}@Override public SQLiteDatabase openOrCreateDatabase(String ignored,int mode,SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler handler){return context.openOrCreateDatabase(name,mode,factory,handler);}@Override public SharedPreferences getSharedPreferences(String key,int mode){return context.getSharedPreferences("fixture-"+name+key,mode);}};
  KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);if(!keys.containsAlias("gitvault.credentials.v1")){KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");generator.init(new KeyGenParameterSpec.Builder("gitvault.credentials.v1",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generator.generateKey();}
  records=new EncryptedProjectRecords(fixture,(SecretKey)keys.getKey("gitvault.credentials.v1",null));JSONObject p=new JSONObject().put("id","daily-project").put("owner","source").put("repo","project").put("url","https://github.com/source/project").put("branch","main").put("repositoryId",42).put("latestCommitSha","old-source").put("token","background-test-token").put("remark","").put("description","").put("tags",new JSONArray()).put("checkInterval",0).put("tree",new JSONArray()).put("repoMeta",new JSONObject()).put("backups",new JSONArray().put(new JSONObject().put("commitSha","older-version"))).put("uploadTarget",new JSONObject().put("id",77).put("owner","account").put("repo","fixed-name").put("branch","release").put("purgeAfterUpload",false));
  records.commit(0,new JSONArray().put("daily-project"),new JSONArray().put(new JSONObject().put("id","daily-project").put("json",p.toString())),new JSONArray());
  DailySyncSchedule.preferences(context).edit().clear().putString("settings",DailySyncSchedule.defaults().put("enabled",true).put("mode","check").put("scope","all").toString()).putLong("nextDue",0).commit();synchronized(DailySyncGate.class){assertFalse(DailySyncGate.active());DailySyncGate.visible=false;DailySyncGate.uiPresent=false;DailySyncGate.uiReleased=false;}block=false;
 }
 @After public void cleanup()throws Exception{
  DailySyncGate.stop();executor.shutdown();assertTrue(executor.awaitTermination(30,TimeUnit.SECONDS));records.close();context.deleteDatabase(name);fixture.getSharedPreferences("gitvault_secure",0).edit().clear().commit();SharedPreferences.Editor edit=DailySyncSchedule.preferences(context).edit().clear();for(Map.Entry<String,?> e:saved.entrySet()){Object v=e.getValue();if(v instanceof String)edit.putString(e.getKey(),(String)v);else if(v instanceof Long)edit.putLong(e.getKey(),(Long)v);else if(v instanceof Boolean)edit.putBoolean(e.getKey(),(Boolean)v);else if(v instanceof Integer)edit.putInt(e.getKey(),(Integer)v);}edit.commit();((android.app.NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(DailySyncWorker.NOTIFICATION);
 }
 @Test(timeout=120000) public void workerLoadsBundledAppUsesEncryptedRecordsAndKeepsTargetAndHistory()throws Exception{
  TestHost worker=TestWorkerBuilder.from(context,TestHost.class,executor).build();assertEquals(ListenableWorker.Result.success(),worker.doWork());assertFalse(DailySyncGate.active());JSONObject p=new JSONObject(records.read(records.index().getLong("revision"),0).getJSONArray("rows").getJSONObject(0).getString("json"));assertTrue(p.toString(),p.optBoolean("hasUpdate"));assertEquals("old-source",p.getString("latestCommitSha"));assertEquals("new-source",p.getJSONObject("latestRemoteCommit").getString("sha"));assertEquals(77,p.getJSONObject("uploadTarget").getInt("id"));assertEquals("release",p.getJSONObject("uploadTarget").getString("branch"));assertEquals("older-version",p.getJSONArray("backups").getJSONObject(0).getString("commitSha"));assertTrue(DailySyncSchedule.state(context).toString(),DailySyncSchedule.state(context).getString("message").contains("成功 1"));
 }
 @Test(timeout=120000) public void cancelStartupStopsPortsAndKeepsTheSourceSnapshot()throws Exception{
  block=true;TestHost worker=TestWorkerBuilder.from(context,TestHost.class,executor).build();Future<ListenableWorker.Result> result=executor.submit(worker::doWork);for(int i=0;i<100&&!DailySyncGate.active();i++)Thread.sleep(20);assertTrue(DailySyncGate.active());DailySyncSchedule.preferences(context).edit().putString("cancelledDay",DailySyncSchedule.day()).commit();DailySyncGate.stop();assertEquals(ListenableWorker.Result.success(),result.get(60,TimeUnit.SECONDS));assertFalse(DailySyncGate.active());assertEquals("old-source",new JSONObject(records.read(records.index().getLong("revision"),0).getJSONArray("rows").getJSONObject(0).getString("json")).getString("latestCommitSha"));
 }
 @Test public void scheduleKeepsNetworkAndChargingConstraintsAndRejectsInvalidTimes()throws Exception{
  JSONObject v=DailySyncSchedule.defaults().put("enabled",true).put("chargingOnly",true).put("wifiOnly",true).put("time","03:00");DailySyncSchedule.configure(context,v);
  java.util.List<WorkInfo> active=new java.util.ArrayList<>();for(WorkInfo info:WorkManager.getInstance(context).getWorkInfosForUniqueWork(DailySyncSchedule.NAME).get(10,TimeUnit.SECONDS))if(!info.getState().isFinished())active.add(info);
  assertEquals(1,active.size());assertEquals(NetworkType.UNMETERED,active.get(0).getConstraints().getRequiredNetworkType());assertTrue(active.get(0).getConstraints().requiresCharging());assertTrue(DailySyncSchedule.settings(context).getBoolean("enabled"));
  try{DailySyncSchedule.validate(new JSONObject(v.toString()).put("time","25:61"));fail("invalid clock accepted");}catch(IllegalArgumentException expected){}
  java.util.Calendar now=java.util.Calendar.getInstance();now.set(2026,java.util.Calendar.JANUARY,1,2,55,0);now.set(java.util.Calendar.MILLISECOND,0);assertEquals(5*60*1000L,DailySyncSchedule.delay("03:00",now.getTimeInMillis()));
  WorkManager.getInstance(context).cancelUniqueWork(DailySyncSchedule.NAME).getResult().get(10,TimeUnit.SECONDS);
 }

}
