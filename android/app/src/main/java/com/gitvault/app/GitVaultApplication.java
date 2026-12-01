package com.gitvault.app;
public class GitVaultApplication extends android.app.Application {
    @Override public void onCreate(){super.onCreate();CrashDiagnostics.install(this);new Thread(()->{try{DailySyncSchedule.enqueue(this,DailySyncSchedule.settings(this),false);}catch(Exception ignored){}},"gitvault-daily-schedule").start();}
}
