package org.aliveclean;
public final class AospRotationHandoffTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("rotation "+checks);}
 public static void main(String[] args){
  AospRotationHandoff window=new AospRotationHandoff();check(!window.canWait(1000,false,true));
  window.changed(1,0,1000);check(window.canWait(1000,false,true));check(window.canWait(1499,false,true));check(!window.canWait(1500,false,true));
  for(int t=1000;t<1500;t++){check(!window.canWait(t,true,true));check(!window.canWait(t,false,false));window.changed(0,0,t);}
  check(!window.canWait(1500,false,true)); // Repeated layout callbacks do not extend a rotation lease.
  window.changed(0,1,2000);check(window.canWait(2001,false,true));window.clear();check(!window.canWait(2001,false,true));
  System.out.println("AOSP_ROTATION_OCCLUSION_OK checks="+checks);
 }
}
