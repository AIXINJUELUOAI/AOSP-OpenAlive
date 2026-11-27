package org.aliveclean;

/** Worker-owned acknowledgements: only a matching, unexpired real buffer swap can release a gate. */
final class AospFrameHandoff {
    private Object token;private long expires;private int target;
    private Runnable ready,finished;
    boolean current(Object value){return token==value;}
    void arm(Object value,long until,int mode,Runnable first,Runnable end){token=value;expires=until;target=mode;ready=first;finished=end;}
    void swapped(int mode,long now,boolean moving){
        if(token==null||mode!=target)return;
        if(now>=expires){clear();return;}
        Runnable first=ready;ready=null;if(first!=null)first.run();
        if(!moving){Runnable end=finished;finished=null;if(end!=null)end.run();}
    }
    void clear(){token=null;ready=finished=null;}
}
