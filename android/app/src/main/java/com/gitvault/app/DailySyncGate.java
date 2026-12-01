package com.gitvault.app;
/** UI releases ownership only after JS has flushed pending project writes. */
final class DailySyncGate {
 static boolean visible,uiPresent,uiReleased,background;
 static long uiId,epoch,generation;static int interactions;static Runnable cancel;
 static synchronized long attach(){uiPresent=true;uiReleased=false;visible=true;uiId++;epoch++;if(cancel!=null)cancel.run();return uiId;}
 static synchronized boolean foreground(){boolean reload=background;visible=true;uiReleased=false;epoch++;if(cancel!=null)cancel.run();return reload;}
 static synchronized long pause(){visible=false;uiReleased=false;return ++epoch;}
 static synchronized boolean acknowledge(long value,boolean busy){if(value==epoch&&!visible&&uiPresent)uiReleased=!busy&&interactions==0;return value==epoch&&uiReleased;}
 static synchronized void holdInput(){interactions++;uiReleased=false;}
 static synchronized void releaseInput(){interactions=Math.max(0,interactions-1);}
 static synchronized long generation(){return generation;}
 static synchronized void detached(long id){if(id==uiId){uiPresent=false;uiReleased=false;visible=false;epoch++;DailySyncGate.class.notifyAll();}}
 static synchronized boolean begin(Runnable stop){if(background||visible||uiPresent&&!uiReleased)return false;background=true;cancel=stop;return true;}
 static synchronized void end(){background=false;cancel=null;generation++;DailySyncGate.class.notifyAll();}
 static synchronized void stop(){if(cancel!=null)cancel.run();}
 static synchronized boolean active(){return background;}
 static synchronized void awaitIdle()throws InterruptedException{while(background)DailySyncGate.class.wait(1000);}
}
