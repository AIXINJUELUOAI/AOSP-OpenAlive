package org.aliveclean;

import android.app.WallpaperColors;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.*;
import android.view.*;
import java.nio.*;
import java.util.*;
import java.util.function.Consumer;

/** One persistent portrait producer Surface; only its display window follows rotation/lifecycle. */
final class PortraitSurface implements AutoCloseable {
    static final class Input {final Surface surface;final int width,height;Input(Surface s,int w,int h){surface=s;width=w;height=h;}}
    private final HandlerThread thread=new HandlerThread("AlivePortrait");
    private final Handler handler;
    private final Handler main=new Handler(Looper.getMainLooper());
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface keep=EGL14.EGL_NO_SURFACE,window=EGL14.EGL_NO_SURFACE;
    private EGLConfig config;
    private SurfaceTexture texture;
    private Surface input,actual;
    private boolean wide;
    private int program,oes,vao,buffer,width,height,outWidth,outHeight,rotation;
    private int matrixAt,rotationAt,offsetAt,scaleAt;
    private final float[] transform=new float[16];
    private boolean frame,drawQueued,visible=true;
    private volatile boolean closed;
    private long timestamp,presented;
    private long paletteRevision=Long.MIN_VALUE,paletteAfter,paletteAt;
    private Consumer<WallpaperColors> paletteCallback;
    private final Runnable paletteTask=this::capturePalette;
    void colors(long revision,Consumer<WallpaperColors> callback){handler.post(()->{
        if(closed||paletteRevision==revision)return;
        paletteRevision=revision;paletteAfter=System.nanoTime();paletteAt=SystemClock.uptimeMillis()+1800;paletteCallback=callback;handler.removeCallbacks(paletteTask);
        handler.postDelayed(paletteTask,1800);
    });}
    private void capturePalette(){
        if(closed||paletteCallback==null||scene!=2||!frame||timestamp<paletteAfter)return;
        long delay=paletteAt-SystemClock.uptimeMillis();if(delay>0){handler.removeCallbacks(paletteTask);handler.postDelayed(paletteTask,delay);return;}
        try{current(keep);WallpaperColors colors=FramePalette.capture(width,height,wide&&VivoColorSpace.supportsDisplayP3(display),(w,h)->paint(w,h,0,0,0,1,1));
            Consumer<WallpaperColors> callback=paletteCallback;paletteCallback=null;callback.accept(colors);
        }catch(Exception failure){android.util.Log.w("AliveClean","Wallpaper palette capture",failure);paletteCallback=null;}
    }
    private int scene=1;
    private float anchorX,anchorY,offsetX,offsetY,fromX,fromY,targetX,targetY;
    private long offsetStart;
    private Consumer<Input> outputReady;
    private boolean errorSent;
    private final ArrayList<Pending> waiting=new ArrayList<>();
    private static final class Pending {final long stamp;final Runnable done;Pending(long s,Runnable r){stamp=s;done=r;}}
    private final Runnable tick=()->{drawQueued=false;draw();};
    PortraitSurface(int w,int h){width=PortraitGeometry.width(w,h);height=PortraitGeometry.height(w,h);thread.start();handler=new Handler(thread.getLooper());}
    void wideColor(boolean value){handler.post(()->{
        if(wide==value||closed)return;wide=value;
        if(window!=EGL14.EGL_NO_SURFACE&&actual!=null&&actual.isValid())try{dropWindow();window=createWindow(actual);if(window==EGL14.EGL_NO_SURFACE)fail();else queue();}catch(RuntimeException failure){fail();}
    });}
    private EGLSurface createWindow(Surface surface){return wide?VivoColorSpace.window(display,config,surface):EGL14.eglCreateWindowSurface(display,config,surface,new int[]{EGL14.EGL_NONE},0);}
    void visible(boolean value){handler.post(()->{visible=value;if(value)queue();else{handler.removeCallbacks(tick);drawQueued=false;}});}
    void rotation(int value){handler.post(()->{if(rotation==value||!PortraitGeometry.compatible(outWidth,outHeight,value))return;rotation=value;queue();});}
    void attach(Surface surface,int w,int h,int rotate,Consumer<Input> ready){handler.post(()->{
        if(closed||!surface.isValid()||w<1||h<1)return;
        outputReady=ready;errorSent=false;
        try{
            if(input==null)init(width,height);
            dropWindow();actual=surface;outWidth=w;outHeight=h;if(PortraitGeometry.compatible(w,h,rotate))rotation=rotate;
            window=createWindow(surface);
            if(window==EGL14.EGL_NO_SURFACE)throw new IllegalStateException("Portrait window");
            draw();if(window!=EGL14.EGL_NO_SURFACE){Input value=new Input(input,width,height);main.post(()->{if(!closed&&!errorSent)ready.accept(value);});}
        }catch(Exception failure){android.util.Log.e("AliveClean","Portrait surface attach",failure);fail();}
    });}
    void detach(){handler.post(()->{if(closed)return;dropWindow();actual=null;waiting.clear();presented=0;});}
    void afterFrame(long stamp,Runnable done){handler.post(()->{
        if(closed)return;
        if(window!=EGL14.EGL_NO_SURFACE&&presented>=stamp)done.run();
        else {if(waiting.size()>16)waiting.remove(0);waiting.add(new Pending(stamp,done));}
    });}
    void offset(float x,float y){handler.post(()->{anchorX=x;anchorY=y;retarget(false);});}
    void scene(int next,boolean animate){handler.post(()->{if(scene==next)return;scene=next;retarget(animate);if(next==2){paletteAt=Math.max(paletteAt,SystemClock.uptimeMillis()+1800);handler.removeCallbacks(paletteTask);handler.postDelayed(paletteTask,1800);}});}
    private void retarget(boolean animate){
        float x=scene==0?anchorX:0,y=scene==0?anchorY:0;
        if(x==targetX&&y==targetY)return;
        sample();fromX=offsetX;fromY=offsetY;targetX=x;targetY=y;
        // Interpolation is only for a native scene/clock event, never an autonomous burn-in sweep.
        offsetStart=animate?SystemClock.uptimeMillis():0;
        if(offsetStart==0){offsetX=targetX;offsetY=targetY;}queue();
    }
    private boolean sample(){
        if(offsetStart==0)return false;
        float t=Math.min(1,(SystemClock.uptimeMillis()-offsetStart)/400f);float e=t*t*(3-2*t);
        offsetX=fromX+(targetX-fromX)*e;offsetY=fromY+(targetY-fromY)*e;
        if(t>=1)offsetStart=0;return t<1;
    }
    private void queue(){if(!closed&&visible&&!drawQueued&&window!=EGL14.EGL_NO_SURFACE){drawQueued=true;handler.postDelayed(tick,16);}}
    private void init(int w,int h)throws Exception{
        width=w;height=h;display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version=new int[2];if(!EGL14.eglInitialize(display,version,0,version,1))throw new IllegalStateException("Portrait EGL");
        EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];
        if(!EGL14.eglChooseConfig(display,new int[]{EGL14.EGL_RENDERABLE_TYPE,0x40,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT|EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE},0,configs,0,1,count,0)||count[0]==0)throw new IllegalStateException("Portrait EGL config");
        config=configs[0];context=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
        keep=EGL14.eglCreatePbufferSurface(display,config,new int[]{EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE},0);current(keep);
        String vertex="#version 300 es\nlayout(location=0) in vec2 p;out vec2 uv;void main(){uv=p*.5+.5;gl_Position=vec4(p,0,1);}";
        String fragment="#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\nprecision highp float;in vec2 uv;uniform samplerExternalOES image;uniform mat4 tex;uniform int rotation;uniform vec2 offset;uniform vec2 viewportScale;out vec4 color;void main(){vec2 p=(uv-.5)*viewportScale+.5;if(rotation==1)p=vec2(p.y,1.-p.x);else if(rotation==2)p=1.-p;else if(rotation==3)p=vec2(1.-p.y,p.x);p-=offset;color=vec4(texture(image,(tex*vec4(clamp(p,0.,1.),0,1)).xy).rgb,1);}";
        int v=shader(GLES30.GL_VERTEX_SHADER,vertex),f=shader(GLES30.GL_FRAGMENT_SHADER,fragment);
        program=GLES30.glCreateProgram();GLES30.glAttachShader(program,v);GLES30.glAttachShader(program,f);GLES30.glLinkProgram(program);GLES30.glDeleteShader(v);GLES30.glDeleteShader(f);
        int[] ok=new int[1];GLES30.glGetProgramiv(program,GLES30.GL_LINK_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException(GLES30.glGetProgramInfoLog(program));
        matrixAt=GLES30.glGetUniformLocation(program,"tex");rotationAt=GLES30.glGetUniformLocation(program,"rotation");offsetAt=GLES30.glGetUniformLocation(program,"offset");scaleAt=GLES30.glGetUniformLocation(program,"viewportScale");
        int[] id=new int[1];GLES30.glGenVertexArrays(1,id,0);vao=id[0];GLES30.glBindVertexArray(vao);GLES30.glGenBuffers(1,id,0);buffer=id[0];GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,buffer);
        FloatBuffer vertices=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();vertices.put(new float[]{-1,-1,1,-1,-1,1,1,1}).position(0);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER,32,vertices,GLES30.GL_STATIC_DRAW);GLES30.glEnableVertexAttribArray(0);GLES30.glVertexAttribPointer(0,2,GLES30.GL_FLOAT,false,0,0);
        GLES30.glGenTextures(1,id,0);oes=id[0];GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,oes);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR);GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
        texture=new SurfaceTexture(oes);texture.setDefaultBufferSize(width,height);
        texture.setOnFrameAvailableListener(t->{if(closed)return;try{current(keep);t.updateTexImage();t.getTransformMatrix(transform);timestamp=t.getTimestamp();frame=true;capturePalette();draw();}catch(Exception failure){android.util.Log.w("AliveClean","Portrait input",failure);fail();}},handler);
        input=new Surface(texture);
    }
    private static int shader(int kind,String source){int shader=GLES30.glCreateShader(kind);GLES30.glShaderSource(shader,source);GLES30.glCompileShader(shader);int[] ok=new int[1];GLES30.glGetShaderiv(shader,GLES30.GL_COMPILE_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException(GLES30.glGetShaderInfoLog(shader));return shader;}
    private void current(EGLSurface surface){if(!EGL14.eglMakeCurrent(display,surface,surface,context))throw new IllegalStateException("Portrait current");}
    boolean redraw(long timeoutMs){
        java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean submitted=new java.util.concurrent.atomic.AtomicBoolean();
        if(!handler.post(()->{try{submitted.set(draw(true));}finally{done.countDown();}}))return false;
        try{return done.await(timeoutMs,java.util.concurrent.TimeUnit.MILLISECONDS)&&submitted.get();}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();return false;}
    }
    private void draw(){draw(false);}
    private boolean draw(boolean forced){
        if(closed||!forced&&!visible||!frame||window==EGL14.EGL_NO_SURFACE)return false;
        try{
            boolean moving=sample();current(window);GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);
            paint(outWidth,outHeight,rotation,offsetX,offsetY,PortraitGeometry.scaleX(outWidth,outHeight,width,height,rotation),PortraitGeometry.scaleY(outWidth,outHeight,width,height,rotation));
            if(!EGL14.eglSwapBuffers(display,window))throw new IllegalStateException("Portrait swap");
            presented=timestamp;for(Iterator<Pending> it=waiting.iterator();it.hasNext();){Pending p=it.next();if(p.stamp<=presented){it.remove();p.done.run();}}
            if(moving&&visible)queue();return true;
        }catch(Exception failure){android.util.Log.w("AliveClean","Portrait output",failure);dropWindow();waiting.clear();fail();return false;}
    }
    private void paint(int w,int h,int rotate,float dx,float dy,float sx,float sy){
        GLES30.glViewport(0,0,w,h);
            GLES30.glDisable(GLES30.GL_BLEND);GLES30.glDisable(GLES30.GL_DEPTH_TEST);GLES30.glDisable(GLES30.GL_SCISSOR_TEST);GLES30.glDisable(GLES30.GL_CULL_FACE);GLES30.glColorMask(true,true,true,true);
            GLES30.glUseProgram(program);GLES30.glBindVertexArray(vao);GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,oes);
            GLES30.glUniformMatrix4fv(matrixAt,1,false,transform,0);GLES30.glUniform1i(rotationAt,rotate);GLES30.glUniform2f(offsetAt,dx,dy);GLES30.glUniform2f(scaleAt,sx,sy);GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP,0,4);
    }
    private void fail(){if(!errorSent){errorSent=true;Consumer<Input> callback=outputReady;if(callback!=null)main.post(()->{if(!closed)callback.accept(null);});}}
    private void dropWindow(){handler.removeCallbacks(tick);drawQueued=false;if(window!=EGL14.EGL_NO_SURFACE){EGLSurface old=window;window=EGL14.EGL_NO_SURFACE;EGL14.eglMakeCurrent(display,keep,keep,context);EGL14.eglDestroySurface(display,old);}}
    static SurfaceHolder holder(SurfaceHolder original,Input input){
        return (SurfaceHolder)java.lang.reflect.Proxy.newProxyInstance(SurfaceHolder.class.getClassLoader(),new Class[]{SurfaceHolder.class},(proxy,method,args)->{
            if(method.getName().equals("getSurface"))return input.surface;
            if(method.getName().equals("getSurfaceFrame"))return new Rect(0,0,input.width,input.height);
            try{return method.invoke(original,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
        });
    }
    @Override public void close(){handler.post(()->{if(closed)return;closed=true;handler.removeCallbacks(paletteTask);paletteCallback=null;waiting.clear();try{dropWindow();if(input!=null)input.release();if(texture!=null)texture.release();if(display!=EGL14.EGL_NO_DISPLAY){if(EGL14.eglMakeCurrent(display,keep,keep,context)){GLES30.glDeleteProgram(program);GLES30.glDeleteTextures(1,new int[]{oes},0);GLES30.glDeleteBuffers(1,new int[]{buffer},0);GLES30.glDeleteVertexArrays(1,new int[]{vao},0);}EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);EGL14.eglDestroySurface(display,keep);EGL14.eglDestroyContext(display,context);EGL14.eglTerminate(display);EGL14.eglReleaseThread();}}finally{thread.quitSafely();}});}
}
