"""Execute the real portrait relay against deterministic EGL/BufferQueue doubles, without a device."""
from pathlib import Path
import os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
JAVA=Path(os.environ.get('JAVA_HOME','C:/Program Files/Android/Android Studio/jbr'))/'bin'
EXT='.exe' if os.name=='nt' else ''
FILES={
'android/os/Looper.java':'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/HandlerThread.java':'package android.os;public class HandlerThread {public HandlerThread(String s){}public void start(){}public Looper getLooper(){return new Looper();}public void quitSafely(){}}',
'android/os/Handler.java':'''package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long delay){return true;}public void removeCallbacks(Runnable r){}}''',
'android/os/SystemClock.java':'package android.os;public class SystemClock {public static long now=1000;public static long uptimeMillis(){return now;}}',
'android/util/Log.java':'package android.util;public class Log {public static int e(String t,String m,Throwable e){return 0;}public static int w(String t,String m,Throwable e){return 0;}}',
'android/graphics/Rect.java':'package android.graphics;public class Rect {public final int left,top,right,bottom;public Rect(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}public int width(){return right-left;}public int height(){return bottom-top;}}',
'android/graphics/SurfaceTexture.java':'''package android.graphics;import android.os.Handler;public class SurfaceTexture {
 public static SurfaceTexture latest;public long stamp;public int width,height;private OnFrameAvailableListener listener;private Handler handler;
 public interface OnFrameAvailableListener {void onFrameAvailable(SurfaceTexture t);}
 public SurfaceTexture(int id){latest=this;}public void setDefaultBufferSize(int w,int h){width=w;height=h;}
 public void setOnFrameAvailableListener(OnFrameAvailableListener l,Handler h){listener=l;handler=h;}public void updateTexImage(){}
 public void getTransformMatrix(float[] matrix){for(int i=0;i<16;i++)matrix[i]=i%5==0?1:0;}public long getTimestamp(){return stamp;}public void release(){}
 public void fire(long s){stamp=s;handler.post(()->listener.onFrameAvailable(this));}
}''',
'android/view/Surface.java':'''package android.view;import android.graphics.SurfaceTexture;public class Surface {public boolean valid=true;public Surface(){}public Surface(SurfaceTexture t){}public boolean isValid(){return valid;}public void release(){valid=false;}}''',
'android/view/SurfaceHolder.java':'package android.view;public interface SurfaceHolder {Surface getSurface();android.graphics.Rect getSurfaceFrame();}',
'android/opengl/EGLDisplay.java':'package android.opengl;public class EGLDisplay {}',
'android/opengl/EGLContext.java':'package android.opengl;public class EGLContext {}',
'android/opengl/EGLConfig.java':'package android.opengl;public class EGLConfig {}',
'android/opengl/EGLSurface.java':'package android.opengl;public class EGLSurface {public int id;public EGLSurface(int i){id=i;}}',
'android/opengl/EGL14.java':'''package android.opengl;public class EGL14 {
 public static final EGLDisplay EGL_NO_DISPLAY=new EGLDisplay();public static final EGLContext EGL_NO_CONTEXT=new EGLContext();public static final EGLSurface EGL_NO_SURFACE=new EGLSurface(0);
 public static final int EGL_DEFAULT_DISPLAY=0,EGL_NONE=0,EGL_RENDERABLE_TYPE=1,EGL_SURFACE_TYPE=2,EGL_WINDOW_BIT=4,EGL_PBUFFER_BIT=8,EGL_RED_SIZE=10,EGL_GREEN_SIZE=11,EGL_BLUE_SIZE=12,EGL_ALPHA_SIZE=13,EGL_CONTEXT_CLIENT_VERSION=14,EGL_WIDTH=15,EGL_HEIGHT=16;
 public static int swaps,windows,contexts;public static boolean failNextSwap,failNextWindow,failCurrent;public static EGLSurface lastSwap;
 public static EGLDisplay eglGetDisplay(int i){return new EGLDisplay();}public static boolean eglInitialize(EGLDisplay d,int[] v,int a,int[] b,int c){return true;}
 public static boolean eglChooseConfig(EGLDisplay d,int[] a,int p,EGLConfig[] c,int q,int n,int[] count,int r){c[0]=new EGLConfig();count[0]=1;return true;}
 public static EGLContext eglCreateContext(EGLDisplay d,EGLConfig c,EGLContext parent,int[] attrs,int i){contexts++;return new EGLContext();}
 public static EGLSurface eglCreatePbufferSurface(EGLDisplay d,EGLConfig c,int[] a,int p){return new EGLSurface(-1);}
 public static EGLSurface eglCreateWindowSurface(EGLDisplay d,EGLConfig c,Object s,int[] a,int p){windows++;if(failNextWindow){failNextWindow=false;return EGL_NO_SURFACE;}return new EGLSurface(windows);}
 public static boolean eglMakeCurrent(EGLDisplay d,EGLSurface a,EGLSurface b,EGLContext c){return !failCurrent;}
 public static boolean eglSwapBuffers(EGLDisplay d,EGLSurface s){if(failNextSwap){failNextSwap=false;return false;}swaps++;lastSwap=s;return true;}
 public static boolean eglDestroySurface(EGLDisplay d,EGLSurface s){return true;}public static boolean eglDestroyContext(EGLDisplay d,EGLContext c){return !failCurrent;}public static boolean eglTerminate(EGLDisplay d){return true;}public static boolean eglReleaseThread(){return true;}
}''',
'android/opengl/GLES11Ext.java':'package android.opengl;public class GLES11Ext {public static final int GL_TEXTURE_EXTERNAL_OES=999;}',
'android/opengl/GLES30.java':'''package android.opengl;public class GLES30 {
 public static final int GL_VERTEX_SHADER=1,GL_FRAGMENT_SHADER=2,GL_LINK_STATUS=3,GL_COMPILE_STATUS=4,GL_ARRAY_BUFFER=5,GL_STATIC_DRAW=6,GL_FLOAT=7,GL_TEXTURE_MIN_FILTER=8,GL_TEXTURE_MAG_FILTER=9,GL_LINEAR=10,GL_TEXTURE_WRAP_S=11,GL_TEXTURE_WRAP_T=12,GL_CLAMP_TO_EDGE=13,GL_FRAMEBUFFER=14,GL_BLEND=15,GL_DEPTH_TEST=16,GL_SCISSOR_TEST=17,GL_CULL_FACE=18,GL_TEXTURE0=19,GL_TRIANGLE_STRIP=20;
 private static int id=1;public static int rotation,viewportW,viewportH;public static String fragment;
 public static int glCreateShader(int t){return id++;}public static void glShaderSource(int shader,String source){if(source.contains("samplerExternalOES"))fragment=source;}
 public static void glCompileShader(int s){}public static void glGetShaderiv(int s,int p,int[] out,int i){out[i]=1;}public static String glGetShaderInfoLog(int s){return "";}
 public static int glCreateProgram(){return id++;}public static void glAttachShader(int p,int s){}public static void glLinkProgram(int p){}public static void glDeleteShader(int s){}public static void glGetProgramiv(int p,int k,int[] out,int i){out[i]=1;}public static String glGetProgramInfoLog(int p){return "";}
 public static int glGetUniformLocation(int p,String name){return name.equals("rotation")?2:1;}public static void glGenVertexArrays(int n,int[] out,int i){out[i]=id++;}public static void glBindVertexArray(int v){}public static void glGenBuffers(int n,int[] out,int i){out[i]=id++;}public static void glBindBuffer(int k,int b){}public static void glBufferData(int k,int n,java.nio.Buffer b,int hint){}public static void glEnableVertexAttribArray(int a){}public static void glVertexAttribPointer(int a,int size,int k,boolean n,int stride,int offset){}
 public static void glGenTextures(int n,int[] out,int i){out[i]=id++;}public static void glBindTexture(int t,int i){}public static void glTexParameteri(int t,int name,int v){}public static void glBindFramebuffer(int t,int f){}public static void glViewport(int x,int y,int w,int h){viewportW=w;viewportH=h;}public static void glDisable(int v){}public static void glColorMask(boolean a,boolean b,boolean c,boolean d){}public static void glUseProgram(int p){}public static void glActiveTexture(int t){}public static void glUniformMatrix4fv(int a,int n,boolean t,float[] m,int o){}public static void glUniform1i(int a,int v){if(a==2)rotation=v;}public static void glUniform2f(int a,float x,float y){}public static void glDrawArrays(int mode,int start,int count){}public static void glDeleteProgram(int p){}public static void glDeleteTextures(int n,int[] a,int i){}public static void glDeleteBuffers(int n,int[] a,int i){}public static void glDeleteVertexArrays(int n,int[] a,int i){}
}''',
'org/aliveclean/VivoColorSpace.java':'package org.aliveclean;import android.opengl.*;import android.view.Surface;class VivoColorSpace {static EGLSurface window(EGLDisplay d,EGLConfig c,Surface s){return EGL14.eglCreateWindowSurface(d,c,s,new int[]{EGL14.EGL_NONE},0);}}',
'org/aliveclean/PortraitSurfaceTest.java':'''package org.aliveclean;
import android.view.*;import android.graphics.*;import android.opengl.*;
public class PortraitSurfaceTest {
 static int checks,acks,failures;static PortraitSurface.Input first,last;static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  PortraitSurface relay=new PortraitSurface(1000,2000);Surface actual=new Surface();
  relay.attach(actual,2000,1000,1,input->{check(input!=null);if(first==null)first=input;last=input;});
  check(first.width==1000&&first.height==2000);check(EGL14.swaps==0);check(!relay.redraw(120));SurfaceTexture texture=SurfaceTexture.latest;check(texture.width==1000&&texture.height==2000);
  relay.afterFrame(1,()->acks++);check(acks==0);texture.fire(1);check(acks==1);check(EGL14.swaps==1);check(GLES30.rotation==1);check(GLES30.viewportW==2000&&GLES30.viewportH==1000);
  relay.afterFrame(1,()->acks++);check(acks==2);relay.afterFrame(3,()->acks++);texture.fire(2);check(acks==2);texture.fire(3);check(acks==3);
  relay.rotation(0);texture.fire(4);check(GLES30.rotation==1); // Rotation notice precedes the new Surface dimensions.
  int contexts=EGL14.contexts;relay.detach();int swaps=EGL14.swaps;texture.fire(4);check(EGL14.swaps==swaps);relay.afterFrame(4,()->acks++);check(acks==3);
  relay.attach(new Surface(),1000,2000,0,input->{last=input;});check(last.surface==first.surface);check(EGL14.contexts==contexts);check(GLES30.rotation==0);check(GLES30.viewportW==1000&&GLES30.viewportH==2000);check(acks==4);
  relay.visible(false);swaps=EGL14.swaps;texture.fire(5);relay.offset(.003f,.05f);check(EGL14.swaps==swaps);check(relay.redraw(120));check(EGL14.swaps==swaps+1); // Redraw must reach the new Surface even before visibility resumes.
  relay.visible(true);texture.fire(6);check(EGL14.swaps>swaps);relay.rotation(3);texture.fire(7);check(GLES30.rotation==0);relay.attach(new Surface(),2000,1000,3,input->{last=input;});check(last.surface==first.surface);check(GLES30.rotation==3);check(SurfaceTexture.latest==texture);
  SurfaceHolder holder=PortraitSurface.holder(new SurfaceHolder(){public Surface getSurface(){return actual;}public Rect getSurfaceFrame(){return new Rect(0,0,2000,1000);}},first);
  check(holder.getSurface()==first.surface);check(holder.getSurfaceFrame().width()==1000&&holder.getSurfaceFrame().height()==2000);
  EGL14.failNextSwap=true;relay.attach(new Surface(),1000,2000,0,input->{if(input==null)failures++;});check(failures==1);
  relay.afterFrame(8,()->acks++);texture.fire(8);check(acks==4);
  relay.close();check(!relay.redraw(120));check(!first.surface.isValid());swaps=EGL14.swaps;texture.fire(9);check(EGL14.swaps==swaps);
  PortraitSurface broken=new PortraitSurface(1000,2000);EGL14.failNextWindow=true;broken.attach(new Surface(),1000,2000,0,input->{check(input==null);failures++;});check(failures==2);broken.close();
  PortraitSurface lost=new PortraitSurface(1000,2000);lost.attach(new Surface(),1000,2000,0,input->{if(input==null)failures++;else last=input;});EGL14.failCurrent=true;SurfaceTexture.latest.fire(10);check(failures==3);lost.close();check(!last.surface.isValid());EGL14.failCurrent=false;
  System.out.println("PORTRAIT_SURFACE_LIFECYCLE_OK checks="+checks);
 }
}'''
}
FILES['android/app/WallpaperColors.java']='package android.app;public class WallpaperColors {public final int w,h;public WallpaperColors(int a,int b){w=a;h=b;}public static WallpaperColors fromBitmap(android.graphics.Bitmap bitmap){return new WallpaperColors(bitmap.w,bitmap.h);}}'
FILES['android/graphics/ColorSpace.java']='package android.graphics;public class ColorSpace {public enum Named {DISPLAY_P3,SRGB}public static ColorSpace get(Named n){return new ColorSpace();}}'
FILES['android/graphics/Bitmap.java']='package android.graphics;public class Bitmap {public enum Config {ARGB_8888}public final int w,h;Bitmap(int a,int b){w=a;h=b;}public static Bitmap createBitmap(int w,int h,Config c,boolean alpha,ColorSpace space){return new Bitmap(w,h);}public void copyPixelsFromBuffer(java.nio.Buffer b){}public void recycle(){}}'
FILES['android/os/Handler.java']='''package android.os;public class Handler {public static final java.util.ArrayList<Runnable> delayed=new java.util.ArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long delay){delayed.add(r);return true;}public void removeCallbacks(Runnable r){delayed.removeIf(v->v==r);}public static void runDelayed(){java.util.ArrayList<Runnable> copy=new java.util.ArrayList<>(delayed);delayed.clear();for(Runnable r:copy)r.run();}}'''
FILES['org/aliveclean/VivoColorSpace.java']=FILES['org/aliveclean/VivoColorSpace.java'].replace('static EGLSurface window','static boolean supportsDisplayP3(EGLDisplay d){return false;}static EGLSurface window')
FILES['android/opengl/GLES30.java']=FILES['android/opengl/GLES30.java'].replace('private static int id=1;','''public static final int GL_TEXTURE_2D=30,GL_RGBA8=31,GL_RGBA=32,GL_UNSIGNED_BYTE=33,GL_COLOR_ATTACHMENT0=34,GL_FRAMEBUFFER_COMPLETE=35;public static int reads,boundFramebuffer;public static void glTexImage2D(int a,int b,int c,int w,int h,int d,int e,int f,java.nio.Buffer data){}public static void glGenFramebuffers(int n,int[] a,int i){a[i]=id++;}public static void glFramebufferTexture2D(int a,int b,int c,int d,int e){}public static int glCheckFramebufferStatus(int a){return GL_FRAMEBUFFER_COMPLETE;}public static void glReadPixels(int x,int y,int w,int h,int f,int t,java.nio.Buffer pixels){reads++;}public static void glDeleteFramebuffers(int n,int[] a,int i){}private static int id=1;''').replace('void glBindFramebuffer(int t,int f){}','void glBindFramebuffer(int t,int f){boundFramebuffer=f;}')
FILES['org/aliveclean/PortraitSurfaceTest.java']=FILES['org/aliveclean/PortraitSurfaceTest.java'].replace('  System.out.println("PORTRAIT_SURFACE_LIFECYCLE_OK checks="+checks);','''  final int[] palettes={0};PortraitSurface home=new PortraitSurface(1200,2670);home.attach(new Surface(),1200,2670,0,input->{});
  long stale=System.nanoTime();home.colors(10,c->{palettes[0]++;check(c.w<=256&&c.h==256);});home.scene(2,false);SystemClockNow(5000);SurfaceTexture.latest.fire(stale);check(palettes[0]==0);
  SurfaceTexture.latest.fire(System.nanoTime());android.os.Handler.runDelayed();check(palettes[0]==1);check(GLES30.reads==1);check(GLES30.boundFramebuffer==0);
  home.colors(10,c->palettes[0]++);SurfaceTexture.latest.fire(System.nanoTime());check(palettes[0]==1);
  home.colors(11,c->palettes[0]++);home.scene(0,false);SystemClockNow(8000);SurfaceTexture.latest.fire(System.nanoTime());android.os.Handler.runDelayed();check(palettes[0]==1);
  home.scene(2,false);SurfaceTexture.latest.fire(System.nanoTime());check(palettes[0]==1);SystemClockNow(10000);android.os.Handler.runDelayed();check(palettes[0]==2); // Static frames publish without continuous animation.
  home.close();SystemClockNow(20000);android.os.Handler.runDelayed();check(palettes[0]==2);
  System.out.println("PORTRAIT_SURFACE_LIFECYCLE_OK checks="+checks);''').replace(' static int checks,acks,failures;',' static void SystemClockNow(long t){android.os.SystemClock.now=t;}static int checks,acks,failures;')

with tempfile.TemporaryDirectory(prefix='openalive-portrait-') as output:
 out=Path(output);sources=[]
 for name,text in FILES.items():
  p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');sources.append(p)
 sources += [ROOT/'app/java/org/aliveclean'/f'{name}.java' for name in ['FramePalette','PortraitGeometry','PortraitSurface']]
 subprocess.run([str(JAVA/('javac'+EXT)),'-encoding','UTF-8','-d',str(out/'classes'),*map(str,sources)],check=True)
 subprocess.run([str(JAVA/('java'+EXT)),'-cp',str(out/'classes'),'org.aliveclean.PortraitSurfaceTest'],check=True)
