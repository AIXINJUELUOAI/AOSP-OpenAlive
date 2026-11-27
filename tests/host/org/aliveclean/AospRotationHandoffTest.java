package org.aliveclean;
public final class AospRotationHandoffTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("rotation "+checks);}
 public static void main(String[] args){
  AospRotationHandoff window=new AospRotationHandoff();check(!window.canWait(1000,false,true));
  window.changed(1,0,1000);check(window.canWait(1000,false,true));check(window.canWait(1499,false,true));check(!window.canWait(1500,false,true));
  for(int t=1000;t<1500;t++){check(!window.canWait(t,true,true));check(!window.canWait(t,false,false));window.changed(0,0,t);}
  check(!window.canWait(1500,false,true)); // Repeated layout callbacks do not extend a rotation lease.
  window.changed(0,1,2000);check(window.canWait(2001,false,true));window.clear();check(!window.canWait(2001,false,true));
  for(int before=0;before<4;before++)for(int after=0;after<4;after++){
   int w=before%2==0?1200:2670,h=before%2==0?2670:1200;
   int nextW=after%2==0?1200:2670,nextH=after%2==0?2670:1200;
   check(AospRotationHandoff.wakeStable(before,w,h,after,nextW,nextH)==(before==after));
   check(!AospRotationHandoff.wakeStable(before,w,h,before,w+1,h));
   check(!AospRotationHandoff.wakeStable(before,w,h,before,w,h+1));
  }
  check(!AospRotationHandoff.wakeStable(0,0,0,0,0,0));
  // A landscape-to-portrait sleep can wait; the reverse wake geometry cannot retain the old gate.
  window.changed(1,0,3000);check(window.canWait(3200,false,true));check(!AospRotationHandoff.wakeStable(0,1200,2670,1,2670,1200));
  System.out.println("AOSP_ROTATION_OCCLUSION_OK checks="+checks);
 }
}
