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
}
