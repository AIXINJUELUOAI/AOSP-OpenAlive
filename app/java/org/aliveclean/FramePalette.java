package org.aliveclean;

import android.app.WallpaperColors;
import android.graphics.*;
import android.opengl.GLES30;
import java.nio.ByteBuffer;
import java.util.function.BiConsumer;

/** Sample the existing portrait texture through a small single-sample FBO, including native players. */
final class FramePalette {
    static WallpaperColors capture(int width,int height,boolean wide,BiConsumer<Integer,Integer> draw){
        float scale=Math.min(1,256f/Math.max(width,height));int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
        int[] fbo=new int[1],texture=new int[1];Bitmap bitmap=null;
        try{
            GLES30.glGenTextures(1,texture,0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture[0]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D,0,GLES30.GL_RGBA8,w,h,0,GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,null);
            GLES30.glGenFramebuffers(1,fbo,0);GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo[0]);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER,GLES30.GL_COLOR_ATTACHMENT0,GLES30.GL_TEXTURE_2D,texture[0],0);
            if(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)!=GLES30.GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Palette framebuffer");
            draw.accept(w,h);ByteBuffer pixels=ByteBuffer.allocateDirect(w*h*4);GLES30.glReadPixels(0,0,w,h,GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,pixels);pixels.position(0);
            bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888,false,ColorSpace.get(wide?ColorSpace.Named.DISPLAY_P3:ColorSpace.Named.SRGB));
            bitmap.copyPixelsFromBuffer(pixels);return WallpaperColors.fromBitmap(bitmap);
        }finally{if(bitmap!=null)bitmap.recycle();GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);GLES30.glDeleteFramebuffers(1,fbo,0);GLES30.glDeleteTextures(1,texture,0);}
    }
    private FramePalette(){}
}
