package com.gitvault.app;
import org.junit.*;
import static org.junit.Assert.*;
public class DailySyncGateTest {
 @Before public void reset(){synchronized(DailySyncGate.class){DailySyncGate.visible=false;DailySyncGate.uiPresent=false;DailySyncGate.uiReleased=false;DailySyncGate.background=false;DailySyncGate.interactions=0;DailySyncGate.cancel=null;}}
 @Test public void workerRequiresAFlushedUiHandoffAndStaleAcknowledgementsCannotUnlockIt(){DailySyncGate.attach();assertFalse(DailySyncGate.begin(()->{}));long epoch=DailySyncGate.pause();assertFalse(DailySyncGate.begin(()->{}));assertFalse(DailySyncGate.acknowledge(epoch,true));assertTrue(DailySyncGate.acknowledge(epoch,false));assertTrue(DailySyncGate.begin(()->{}));DailySyncGate.end();DailySyncGate.foreground();assertFalse(DailySyncGate.acknowledge(epoch,false));assertFalse(DailySyncGate.begin(()->{}));}
 @Test public void directoryPickerAndForegroundReturnPreventConcurrentBackgroundWrites(){DailySyncGate.attach();DailySyncGate.holdInput();long epoch=DailySyncGate.pause();assertFalse(DailySyncGate.acknowledge(epoch,false));DailySyncGate.releaseInput();assertTrue(DailySyncGate.acknowledge(epoch,false));final boolean[] stopped={false};long g=DailySyncGate.generation();assertTrue(DailySyncGate.begin(()->stopped[0]=true));assertTrue(DailySyncGate.foreground());assertTrue(stopped[0]);assertTrue(DailySyncGate.active());DailySyncGate.end();assertEquals(g+1,DailySyncGate.generation());}
 @Test public void oldActivityCannotReleaseItsReplacement(){long old=DailySyncGate.attach();DailySyncGate.attach();DailySyncGate.detached(old);assertTrue(DailySyncGate.uiPresent);assertFalse(DailySyncGate.begin(()->{}));}
}
