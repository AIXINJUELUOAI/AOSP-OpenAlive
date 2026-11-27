// SPDX-License-Identifier: Apache-2.0
// Visible-crop decoding follows NativeComplements 134c743; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.graphics.*;
import java.io.IOException;

final class PhotoDecode {
    static final int MAX_EDGE=4096;
    static final long MAX_PIXELS=8_000_000;
    static int[] fit(int width,int height,int edge){
        validate(width,height);double scale=Math.min(1,Math.min((double)Math.min(MAX_EDGE,edge)/Math.max(width,height),Math.sqrt((double)MAX_PIXELS/((long)width*height))));
        return new int[]{scaled(width,scale),scaled(height,scale)};
    }
    static Bitmap fit(ImageDecoder.Source source,int edge)throws IOException{
        return ImageDecoder.decodeBitmap(source,(decoder,info,input)->{int[] size=fit(info.getSize().getWidth(),info.getSize().getHeight(),edge);decoder.setTargetSize(size[0],size[1]);decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
    }
    static Bitmap crop(ImageDecoder.Source source,int width,int height,int textureLimit)throws IOException{
        return ImageDecoder.decodeBitmap(source,(decoder,info,input)->{
            int sw=info.getSize().getWidth(),sh=info.getSize().getHeight();validate(sw,sh);
            PhotoViewport viewport=new PhotoViewport();viewport.dimensions(sw,sh,width,height);
            double cw=sw*viewport.width(),ch=sh*viewport.height();int edge=Math.max(1,Math.min(textureLimit,MAX_EDGE));
            double scale=Math.min(1,Math.min(Math.max(width/cw,height/ch),Math.min((double)edge/Math.max(cw,ch),Math.sqrt(MAX_PIXELS/(cw*ch)))));
            int dw=scaled(sw,scale),dh=scaled(sh,scale),left=Math.min(dw-1,Math.round(viewport.left()*dw)),top=Math.min(dh-1,Math.round(viewport.top()*dh));
            int right=Math.max(left+1,Math.min(dw,Math.round((viewport.left()+viewport.width())*dw))),bottom=Math.max(top+1,Math.min(dh,Math.round((viewport.top()+viewport.height())*dh)));
            decoder.setTargetSize(dw,dh);decoder.setCrop(new Rect(left,top,Math.min(right,left+edge),Math.min(bottom,top+edge)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }
    private static void validate(int w,int h){if(w<1||h<1||w>32768||h>32768||(long)w*h>100_000_000L)throw new IllegalArgumentException("Photo dimensions");}
    private static int scaled(int size,double scale){return Math.max(1,(int)Math.round(size*scale));}
    private PhotoDecode(){}
}
