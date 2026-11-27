package org.aliveclean;

/** Only an observed display rotation admits a bounded occlusion wait. No visual/auth guard is relaxed. */
final class AospRotationHandoff {
    static final long MAX_WAIT_MS=500;
    private long until;
    void changed(int before,int after,long now){if(before!=after)until=now+MAX_WAIT_MS;}
    boolean canWait(long now,boolean waking,boolean safeExceptOcclusion){return !waking&&safeExceptOcclusion&&now<until;}
    // Wake must not inherit the sleep-only tolerance: native keyguard owns the rotation/exit.
    static boolean wakeStable(int rotation,int width,int height,int nextRotation,int nextWidth,int nextHeight){
        return width>0&&height>0&&rotation==nextRotation&&width==nextWidth&&height==nextHeight;
    }
    void clear(){until=0;}
}
