package org.aliveclean;
public final class AospSceneEventsTest {
 static int checks;static void check(int actual,int expected){checks++;if(actual!=expected)throw new AssertionError("native scene "+checks+": "+actual+" != "+expected);}
 public static void main(String[] args){
  AospScenePolicy.Events e=new AospScenePolicy.Events();
  check(e.target(false,1,true,false,false),2);
  // The sleep command precedes power/ambient callbacks, including landscape surface replacement.
  e.command("android.wallpaper.goingtosleep");check(e.target(false,1,true,false,false),0);
  check(e.target(false,1,false,false,false),0);check(e.target(false,1,false,true,true),0);
  e.command("android.wallpaper.wakingup");check(e.target(false,1,false,true,true),1);
  check(e.target(false,1,true,true,true),1);
  // Unlock starts while KeyguardManager still reports locked and ambient=false is pending.
  e.command("android.wallpaper.keyguardgoingaway");check(e.target(false,1,true,true,true),2);
  check(e.target(false,1,true,false,true),2);e.wake();check(e.target(false,1,true,false,true),2);
  check(e.target(false,1,true,false,false),2);
  e.command("android.wallpaper.keyguardlocked");check(e.target(false,1,true,false,true),1);
  e.sleep();check(e.target(false,1,true,false,true),0);e.unlock();
  check(e.target(false,1,true,true,true),2);
  // A real later power-off clears the previous authenticated visual phase.
  check(e.target(false,1,false,true,true),0);check(e.target(false,1,true,true,true),1);
  e.command("action_alive_launcher");check(e.target(false,1,true,true,true),1);
  e.command("android.wallpaper.keyguard_going_away");check(e.target(false,1,true,false,true),2);
  e.command("android.wallpaper.keyguard_locked");check(e.target(false,1,true,false,true),1);
  for(int setting:new int[]{-1,0,1})for(boolean preview:new boolean[]{false,true}){
   AospScenePolicy.Events a=new AospScenePolicy.Events();a.sleep();
   check(a.target(preview,setting,true,false,false),preview?1:setting==1?0:2);
   a.unlock();check(a.target(preview,setting,true,true,true),preview?1:2);
  }
  System.out.println("NATIVE_SCENE_EVENTS_OK checks="+checks);
 }
}
