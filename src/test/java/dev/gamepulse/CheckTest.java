package dev.gamepulse;
import static dev.gamepulse.MainActivityKt.status;
public class CheckTest {
 @org.junit.Test public void thresholds(){
 assert status(null,70,90,false)==0;
 assert status(69,70,90,false)==1;
 assert status(70,70,90,false)==2;
 assert status(90,70,90,false)==3;
 assert status(45,40,45,false)==3;
 assert status(50,50,30,true)==1;
 assert status(30,50,30,true)==2;
 assert status(29,50,30,true)==3;
 System.out.println("8 thresholds passed");
 }
 @org.junit.Test public void edgeGestures(){
   org.junit.Assert.assertFalse(EngineKt.pull(0,0,false));
   org.junit.Assert.assertFalse(EngineKt.pull(29,0,false));
   org.junit.Assert.assertFalse(EngineKt.pull(32,80,false));
   org.junit.Assert.assertFalse(EngineKt.pull(-55,0,false));
   org.junit.Assert.assertTrue(EngineKt.pull(30,4,false));
   org.junit.Assert.assertTrue(EngineKt.pull(-40,0,true));
   org.junit.Assert.assertFalse(EngineKt.pull(50,0,true));
 }
 @org.junit.Test public void capacityThresholds(){
   org.junit.Assert.assertEquals(3,status(9,25,10,true));
   org.junit.Assert.assertEquals(2,status(10,25,10,true));
   org.junit.Assert.assertEquals(1,status(25,25,10,true));
 }
 @org.junit.Test public void profiles(){
   org.junit.Assert.assertEquals(1000,Profile.NORMAL.getInterval());
   org.junit.Assert.assertEquals(2000,Profile.PERFORMANCE.getInterval());
   org.junit.Assert.assertEquals(5000,Profile.SAVER.getInterval());
 }
}
