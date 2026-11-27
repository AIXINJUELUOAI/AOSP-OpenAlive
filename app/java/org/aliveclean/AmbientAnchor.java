package org.aliveclean;

/** Reference clock displacement, bounded in portrait display coordinates. No movement timer. */
final class AmbientAnchor {
    static final float DEFAULT_Y=.45f,MIN_Y=.35f,MAX_Y=.65f;
    private AodRegion origin;
    private float x,y=DEFAULT_Y;
    boolean update(AodRegion region,int display,int width,int height){
        if(region==null||!region.fits(display,width,height)||width>=height)return false;
        if(origin==null||origin.displayId!=region.displayId||origin.screenWidth!=region.screenWidth||origin.screenHeight!=region.screenHeight)origin=region;
        // Keep the native travel distance rather than stretching a few pixels across 30% of the screen.
        x=clamp(region.sceneX()-origin.sceneX(),-.15f,.15f);
        y=clamp(DEFAULT_Y-(region.sceneY()-origin.sceneY()),MIN_Y,MAX_Y);
        return true;
    }
    float sceneX(){return x;}
    float sceneY(){return .5f-y;}
    float centerY(){return y;}
    private static float clamp(float value,float min,float max){return Math.max(min,Math.min(max,value));}
}
