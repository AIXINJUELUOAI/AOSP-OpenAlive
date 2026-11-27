package org.aliveclean;
public final class AospFrameHandoffTest {
    static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        AospFrameHandoff gate=new AospFrameHandoff();int[] calls={0,0};Object a=new Object(),b=new Object();
        Runnable first=()->calls[0]++,end=()->calls[1]++;
        gate.arm(a,1000,0,first,end);check(gate.current(a));check(calls[0]==0&&calls[1]==0);
        gate.swapped(1,100,true);check(calls[0]==0&&calls[1]==0);
        gate.swapped(0,200,true);check(calls[0]==1&&calls[1]==0);
        gate.swapped(0,300,true);check(calls[0]==1&&calls[1]==0);
        gate.swapped(0,400,false);check(calls[0]==1&&calls[1]==1);
        gate.swapped(0,500,false);check(calls[0]==1&&calls[1]==1);
        gate.arm(a,600,0,first,end);gate.swapped(0,600,false);check(calls[0]==1&&calls[1]==1);check(!gate.current(a));
        gate.arm(a,1000,0,first,end);gate.clear();gate.swapped(0,700,false);check(calls[0]==1&&calls[1]==1);
        gate.arm(a,1000,0,first,end);gate.arm(b,1500,1,first,end);gate.swapped(0,800,false);check(calls[0]==1&&calls[1]==1);
        gate.swapped(1,900,false);check(calls[0]==2&&calls[1]==2);check(gate.current(b));
        for(int aod=-1;aod<=1;aod++)for(int bits=0;bits<128;bits++){
            boolean preview=(bits&1)!=0,visible=(bits&2)!=0,interactive=(bits&4)!=0,ambient=(bits&8)!=0,on=(bits&16)!=0,dozing=(bits&32)!=0,prepared=(bits&64)!=0;
            boolean actual=AospScenePolicy.drawable(preview,aod,visible,interactive,ambient,on,dozing,prepared);
            boolean expected=visible&&(on?(preview||interactive||!preview&&aod==1&&prepared):!preview&&aod==1&&ambient&&dozing);
            check(actual==expected);
        }
        System.out.println("AOSP_FRAME_HANDOFF_OK checks="+checks);
    }
}
