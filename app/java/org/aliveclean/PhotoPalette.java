package org.aliveclean;

import android.app.WallpaperColors;
import android.graphics.Bitmap;

/** Palette of the same centre-cover photo window used by the native copy pass. */
final class PhotoPalette {
    static WallpaperColors colors(Bitmap bitmap,int width,int height){
        PhotoViewport viewport=new PhotoViewport();viewport.dimensions(bitmap.getWidth(),bitmap.getHeight(),width,height);
        int left=Math.max(0,Math.min(bitmap.getWidth()-1,Math.round(viewport.left()*bitmap.getWidth())));
        int top=Math.max(0,Math.min(bitmap.getHeight()-1,Math.round(viewport.top()*bitmap.getHeight())));
        int w=Math.max(1,Math.min(bitmap.getWidth()-left,Math.round(viewport.width()*bitmap.getWidth())));
        int h=Math.max(1,Math.min(bitmap.getHeight()-top,Math.round(viewport.height()*bitmap.getHeight())));
        Bitmap visible=Bitmap.createBitmap(bitmap,left,top,w,h);
        try{return WallpaperColors.fromBitmap(visible);}finally{if(visible!=bitmap)visible.recycle();}
    }
}
