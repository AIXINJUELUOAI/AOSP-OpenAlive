package org.aliveclean;

/** Scene decisions from current platform facts; unknown AOD state has no ambient eligibility. */
final class AospScenePolicy {
    static final float AMBIENT_Y=.05f;
    static void position(WallpaperMotion motion){motion.follow(0,AMBIENT_Y);}
    static int target(boolean preview,int alwaysOn,boolean interactive,boolean ambient,boolean locked){
        if(preview)return 1;
        return alwaysOn==1&&(!interactive||ambient)?0:locked?1:2;
    }
    static boolean drawable(boolean preview,int alwaysOn,boolean visible,boolean interactive,
                            boolean ambient,boolean on,boolean dozing){
        return drawable(preview,alwaysOn,visible,interactive,ambient,on,dozing,false);
    }
    static boolean drawable(boolean preview,int alwaysOn,boolean visible,boolean interactive,
                            boolean ambient,boolean on,boolean dozing,boolean preparedSleep){
        if(!visible)return false;
        if(on)return preview||interactive||!preview&&alwaysOn==1&&preparedSleep;
        return !preview&&alwaysOn==1&&ambient&&dozing;
    }
    static boolean animate(int alwaysOn,int previous,int next){
        return alwaysOn==1||previous!=0&&next!=0;
    }
    /** Native commands precede the sampled PowerManager / KeyguardManager state. Visual state only. */
    static final class Events {
        private boolean sampled,interactive,sleeping,waking,unlocked;
        void sleep(){sleeping=true;waking=false;unlocked=false;}
        void wake(){sleeping=false;waking=true;}
        void unlock(){wake();unlocked=true;}
        void lock(){unlocked=false;}
        void command(String action){
            if("android.wallpaper.goingtosleep".equals(action))sleep();
            else if("android.wallpaper.wakingup".equals(action))wake();
            else if("android.wallpaper.keyguardgoingaway".equals(action)||"android.wallpaper.keyguard_going_away".equals(action))unlock();
            else if("android.wallpaper.keyguardlocked".equals(action)||"android.wallpaper.keyguard_locked".equals(action))lock();
        }
        int target(boolean preview,int alwaysOn,boolean on,boolean ambient,boolean locked){
            if(sampled&&interactive!=on){if(on)wake();else sleep();}
            sampled=true;interactive=on;
            if(preview)return 1;
            if(sleeping)return alwaysOn==1?0:locked?1:2;
            if(waking)return unlocked?2:locked?1:2;
            return AospScenePolicy.target(false,alwaysOn,on,ambient,locked);
        }
    }
    private AospScenePolicy(){}
}
