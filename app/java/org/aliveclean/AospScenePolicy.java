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
    private AospScenePolicy(){}
}
