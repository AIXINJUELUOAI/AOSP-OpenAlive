package org.aliveclean;

/** Phone wallpaper stays in the natural portrait coordinate system, independently of app rotation. */
final class PortraitGeometry {
    static int width(int w,int h){return Math.min(w,h);}
    static int height(int w,int h){return Math.max(w,h);}
    static boolean sameDisplay(int oldW,int oldH,int w,int h){return oldW>0&&oldH>0&&width(oldW,oldH)==width(w,h)&&height(oldW,oldH)==height(w,h);}
    // Inverse of the platform's natural -> rotated display mapping, using top-left coordinates.
    static float x(float u,float v,int rotation){return rotation==1?1-v:rotation==2?1-u:rotation==3?v:u;}
    static float y(float u,float v,int rotation){return rotation==1?u:rotation==2?1-v:rotation==3?1-u:v;}
    static boolean compatible(int width,int height,int rotation){return width==height||(width>height)==(rotation%2==1);}
    static float scaleX(int outW,int outH,int width,int height,int rotation){
        float w=rotation%2==0?width:height,h=rotation%2==0?height:width;
        return outW/w/Math.min(outW/w,outH/h);
    }
    static float scaleY(int outW,int outH,int width,int height,int rotation){
        float w=rotation%2==0?width:height,h=rotation%2==0?height:width;
        return outH/h/Math.min(outW/w,outH/h);
    }
    private PortraitGeometry(){}
}
