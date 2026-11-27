"""Host regression for the real bind-local hooks, including nested scopes and native errors."""
from pathlib import Path
import os,subprocess
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/aosp-binding-check'
JDK=Path(os.environ['JAVA_HOME'])/'bin'
EXE='.exe' if os.name=='nt' else ''
FILES={
'android/content/ComponentName.java':'''package android.content;
public final class ComponentName {
 final String pkg,cls;public ComponentName(String p,String c){pkg=p;cls=c;}
 public String getPackageName(){return pkg;}public String getClassName(){return cls;}
 public boolean equals(Object o){return o instanceof ComponentName&&pkg.equals(((ComponentName)o).pkg)&&cls.equals(((ComponentName)o).cls);}
 public int hashCode(){return pkg.hashCode()+cls.hashCode();}
}''',
'android/os/Build.java':'package android.os;public final class Build {public static class VERSION {public static int SDK_INT=37;}}',
'android/os/IRemoteCallback.java':'package android.os;public interface IRemoteCallback {}',
'android/app/WallpaperInfo.java':'''package android.app;import android.content.ComponentName;
public final class WallpaperInfo {
 final ComponentName component;public WallpaperInfo(ComponentName c){component=c;}
 public ComponentName getComponent(){return component;}public boolean supportsAmbientMode(){return true;}
}''',
'android/app/WallpaperManager.java':'''package android.app;public class WallpaperManager {
 public static final int FLAG_LOCK=2,FLAG_SYSTEM=1;
 public WallpaperInfo getWallpaperInfo(){return null;}public WallpaperInfo getWallpaperInfo(int which){return null;}
 public int getWallpaperId(int which){return -1;}
}''',
'android/app/wallpaper/WallpaperDescription.java':'''package android.app.wallpaper;import android.content.ComponentName;
public final class WallpaperDescription {final ComponentName c;public WallpaperDescription(ComponentName c){this.c=c;}public ComponentName getComponent(){return c;}}''',
'com/android/server/wallpaper/WallpaperData.java':'package com.android.server.wallpaper;public final class WallpaperData {final int userId;public WallpaperData(int u){userId=u;}}',
'com/android/server/wallpaper/WallpaperManagerService.java':'''package com.android.server.wallpaper;
public final class WallpaperManagerService {
 public boolean bindWallpaperDescriptionLocked(android.app.wallpaper.WallpaperDescription d,boolean f,boolean from,WallpaperData data,android.os.IRemoteCallback reply){return true;}
}''',
'de/robv/android/xposed/XC_MethodHook.java':'''package de.robv.android.xposed;import java.lang.reflect.Member;import java.util.HashMap;
public abstract class XC_MethodHook {
 protected void beforeHookedMethod(MethodHookParam p)throws Throwable{}
 protected void afterHookedMethod(MethodHookParam p)throws Throwable{}
 public static class MethodHookParam {
  public Object thisObject;public Object[] args;public Member method;Object result;Throwable failure;
  final HashMap<String,Object> extra=new HashMap<>();
  public boolean hasThrowable(){return failure!=null;}public Object getResult(){return result;}public void setResult(Object r){result=r;failure=null;}
  public void setObjectExtra(String key,Object value){extra.put(key,value);}public Object getObjectExtra(String key){return extra.get(key);}
 }
 public final class Unhook {final Member method;Unhook(Member m){method=m;}public void unhook(){XposedBridge.hooks.remove(method);}}
}''',
'de/robv/android/xposed/XposedBridge.java':'''package de.robv.android.xposed;import java.lang.reflect.Member;import java.util.HashMap;
public final class XposedBridge {
 public static final HashMap<Member,XC_MethodHook> hooks=new HashMap<>();
 public static boolean allowDeopt=true;public static int failHook=-1,calls;
 public static void deoptimizeMethod(Member member){if(!allowDeopt)throw new IllegalStateException("deopt");}
 public static XC_MethodHook.Unhook hookMethod(Member m,XC_MethodHook hook){if(++calls==failHook)return null;hooks.put(m,hook);return hook.new Unhook(m);}
 public static void log(String s){}
 public static XC_MethodHook.MethodHookParam before(Member m,Object owner,Object...args)throws Throwable {
  XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam();p.method=m;p.thisObject=owner;p.args=args;hooks.get(m).beforeHookedMethod(p);return p;
 }
 public static void finish(XC_MethodHook.MethodHookParam p,Object result,Throwable failure)throws Throwable {
  p.result=result;p.failure=failure;hooks.get(p.method).afterHookedMethod(p);
 }
}''',
'org/aliveclean/AospBindingTest.java':'''package org.aliveclean;
import android.content.ComponentName;import android.app.WallpaperInfo;import android.app.wallpaper.WallpaperDescription;
import com.android.server.wallpaper.*;import de.robv.android.xposed.*;import java.lang.reflect.*;
public final class AospBindingTest {
 static int checks;static Method bind,getter;static WallpaperManagerService service=new WallpaperManagerService();
 static ComponentName own=new ComponentName("org.aliveclean","org.aliveclean.CleanWallpaper");
 static ComponentName foreign=new ComponentName("foreign","foreign.CleanWallpaper");
 static void check(boolean value){checks++;if(!value)throw new AssertionError("check "+checks);}
 static XC_MethodHook.MethodHookParam enter(ComponentName c,int user)throws Throwable {
  return XposedBridge.before(bind,service,new WallpaperDescription(c),false,true,new WallpaperData(user),null);
 }
 static boolean metadata(ComponentName c,boolean nativeValue)throws Throwable {
  XC_MethodHook.MethodHookParam p=XposedBridge.before(getter,new WallpaperInfo(c));XposedBridge.finish(p,nativeValue,null);return (Boolean)p.getResult();
 }
 public static void main(String[] args)throws Throwable {
  AospAmbientAccess.install(AospBindingTest.class.getClassLoader());check(XposedBridge.hooks.size()==2);
  bind=WallpaperManagerService.class.getDeclaredMethods()[0];getter=WallpaperInfo.class.getDeclaredMethod("supportsAmbientMode");
  check(metadata(own,true));
  XC_MethodHook.MethodHookParam outer=enter(own,0);
  check(metadata(foreign,true));check(!metadata(own,false));check(!metadata(own,true));check(metadata(own,true));
  XC_MethodHook.MethodHookParam nested=enter(own,10);check(!metadata(own,true));XposedBridge.finish(nested,true,null);check(metadata(own,true));
  XC_MethodHook.MethodHookParam other=enter(foreign,0);check(metadata(own,true));XposedBridge.finish(other,false,new Error("native"));
  check(metadata(own,true));XposedBridge.finish(outer,false,new Error("native"));check(metadata(own,true));
  XC_MethodHook.MethodHookParam invalid=enter(own,-1);check(metadata(own,true));XposedBridge.finish(invalid,true,null);
  XC_MethodHook.MethodHookParam mismatch=enter(own,0);
  check(metadata(new ComponentName("org.aliveclean","org.aliveclean.Other"),true));check(!metadata(own,true));XposedBridge.finish(mismatch,true,null);
  AospAmbientAccess.Scope separate=new AospAmbientAccess.Scope(own,0);check(!separate.consume(foreign));check(separate.consume(own));check(!separate.consume(own));
  check(!AppliedWallpaper.supported(new ComponentName("org.aliveclean","org.aliveclean.Other")));
  for(String name:new String[]{"Earth","Moon","Mars","Saturn","Snowmountain","Geometry"})check(AppliedWallpaper.supported(new ComponentName("org.aliveclean","org.aliveclean.XiaomiWallpaper$"+name)));
  XposedBridge.hooks.clear();XposedBridge.allowDeopt=false;AospAmbientAccess.install(AospBindingTest.class.getClassLoader());check(XposedBridge.hooks.isEmpty());
  XposedBridge.allowDeopt=true;XposedBridge.calls=0;XposedBridge.failHook=2;AospAmbientAccess.install(AospBindingTest.class.getClassLoader());check(XposedBridge.hooks.isEmpty());
  XposedBridge.failHook=-1;AospAmbientAccess.install(AospBindingTest.class.getClassLoader());check(XposedBridge.hooks.size()==2);
  System.out.println("AOSP_BINDING_OK checks="+checks);
 }
}'''
}

# Exercise the actual doze and visual hooks with the named Kotlin callback that
# failed in test2, preserving native draw results and canvas state on exceptions.
FILES.update({
'org/aliveclean/AospSystemUi.java':"""package org.aliveclean;import java.lang.reflect.*;
final class AospSystemUi {
 static class Access {boolean own=true;Object token(Object repo){return own?repo:null;}}
 static Class<?> type(ClassLoader l,String n)throws ClassNotFoundException{return Class.forName(n,false,l);}
 static Field field(Class<?> c,String n,Class<?> type)throws ReflectiveOperationException{Field f=c.getDeclaredField(n);f.setAccessible(true);if(f.getType()!=type)throw new NoSuchFieldException(n);return f;}
 static Field repositoryField(ClassLoader l,Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
}""",
'org/aliveclean/AospSleepHandoff.java':"""package org.aliveclean;import java.lang.reflect.*;
final class AospSleepHandoff {static Field optionalField(Class<?> c,String n,Class<?> t)throws Exception{try{return AospSystemUi.field(c,n,t);}catch(NoSuchFieldException e){return null;}}}""",
'kotlin/coroutines/Continuation.java':'package kotlin.coroutines;public interface Continuation {}',
'com/android/systemui/wallpapers/domain/interactor/WallpaperInteractor.java':"""package com.android.systemui.wallpapers.domain.interactor;public class WallpaperInteractor {public Object wallpaperRepository=new Object();}""",
'com/android/systemui/statusbar/NotificationShadeDepthController.java':"""package com.android.systemui.statusbar;public class NotificationShadeDepthController {
 public com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor wallpaperInteractor=new com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor();
 public boolean wallpaperSupportsAmbientMode=true;public float prevDozeAmount=.8f;public void setWakeAndUnlockBlurRadius(float r){}
}""",
'com/android/systemui/statusbar/NotificationShadeDepthController$statusBarStateCallback$1.java':"""package com.android.systemui.statusbar;public class NotificationShadeDepthController$statusBarStateCallback$1 {
 public NotificationShadeDepthController this$0;public NotificationShadeDepthController$statusBarStateCallback$1(NotificationShadeDepthController o){this$0=o;}
 public void onDozeAmountChanged(float a,float b){}
}""",
'com/android/systemui/statusbar/NotificationShadeDepthController$2$1.java':"""package com.android.systemui.statusbar;public class NotificationShadeDepthController$2$1 {
 public NotificationShadeDepthController this$0;public int $r8$classId=1;public NotificationShadeDepthController$2$1(NotificationShadeDepthController o){this$0=o;}
 public Object emit(Object o,kotlin.coroutines.Continuation c){return null;}
}""",
'org/aliveclean/AospDozeBlurTest.java':"""package org.aliveclean;
import de.robv.android.xposed.*;import java.lang.reflect.*;import java.util.*;import com.android.systemui.statusbar.*;
public class AospDozeBlurTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("blur "+checks);}
 static Method radius;static NotificationShadeDepthController depth=new NotificationShadeDepthController();
 static float value()throws Throwable{XC_MethodHook.MethodHookParam p=XposedBridge.before(radius,depth,25f);float v=(Float)p.args[0];XposedBridge.finish(p,null,null);check((Float)p.args[0]==25f);return v;}
 public static void main(String[] args)throws Throwable{
  AospSystemUi.Access access=new AospSystemUi.Access();List<String> logs=new ArrayList<>();
  AospDozeBlur.install(AospDozeBlurTest.class.getClassLoader(),access,logs::add);if(XposedBridge.hooks.size()!=3)throw new AssertionError(logs.toString());check(logs.get(0).endsWith("installed"));
  radius=NotificationShadeDepthController.class.getDeclaredMethod("setWakeAndUnlockBlurRadius",float.class);
  Class<?> callback=Class.forName("com.android.systemui.statusbar.NotificationShadeDepthController$statusBarStateCallback$1");Object owner=callback.getConstructor(NotificationShadeDepthController.class).newInstance(depth);
  Method doze=callback.getDeclaredMethod("onDozeAmountChanged",float.class,float.class);check(value()==25f);
  XC_MethodHook.MethodHookParam scope=XposedBridge.before(doze,owner,.8f,.8f);check(value()==0f);
  depth.wallpaperSupportsAmbientMode=false;check(value()==25f);depth.wallpaperSupportsAmbientMode=true;
  access.own=false;check(value()==25f);access.own=true;depth.prevDozeAmount=0;check(value()==25f);depth.prevDozeAmount=.8f;
  XposedBridge.finish(scope,null,new Error("native"));check(value()==25f);
  Class<?> merged=Class.forName("com.android.systemui.statusbar.NotificationShadeDepthController$2$1");Object collector=merged.getConstructor(NotificationShadeDepthController.class).newInstance(depth);Method emit=merged.getDeclaredMethod("emit",Object.class,kotlin.coroutines.Continuation.class);
  merged.getField("$r8$classId").setInt(collector,2);scope=XposedBridge.before(emit,collector,null,null);check(value()==25f);XposedBridge.finish(scope,null,null);
  merged.getField("$r8$classId").setInt(collector,1);scope=XposedBridge.before(emit,collector,null,null);check(value()==0f);XposedBridge.finish(scope,null,null);check(value()==25f);
  XposedBridge.hooks.clear();XposedBridge.calls=0;XposedBridge.failHook=2;AospDozeBlur.install(AospDozeBlurTest.class.getClassLoader(),access,logs::add);check(XposedBridge.hooks.isEmpty());
  XposedBridge.failHook=-1;XposedBridge.allowDeopt=false;AospDozeBlur.install(AospDozeBlurTest.class.getClassLoader(),access,logs::add);check(XposedBridge.hooks.isEmpty());
  System.out.println("AOSP_DOZE_BLUR_OK checks="+checks);
 }
}""",
'android/graphics/Canvas.java':"""package android.graphics;public class Canvas {
 public int depth=1,alpha=255;public boolean clipped;public int save(){return depth++;}
 public int saveLayerAlpha(float a,float b,float c,float d,int value){alpha=value;return save();}
 public boolean clipRect(int a,int b,int c,int d){clipped=true;return true;}
 public void restoreToCount(int n){depth=n;clipped=false;alpha=255;}
}""",
'android/os/Looper.java':'package android.os;public class Looper {static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return MAIN;}}',
'android/os/Handler.java':'package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}',
'android/os/SystemClock.java':'package android.os;public class SystemClock {public static long now=100;public static long uptimeMillis(){return now;}}',
'android/view/Display.java':'package android.view;public class Display {public static final int DEFAULT_DISPLAY=0;public int id;public int getDisplayId(){return id;}}',
'android/view/View.java':"""package android.view;public class View {public ViewGroup parent;public final Display display=new Display();public boolean attached=true;public float alpha=.7f;public int invalidated;
 public boolean isAttachedToWindow(){return attached;}public Display getDisplay(){return display;}public View getParent(){return parent;}public void invalidate(){invalidated++;}public void postInvalidateOnAnimation(){invalidate();}public int getWidth(){return 100;}public int getHeight(){return 200;}
}""",
'android/view/ViewGroup.java':'package android.view;public class ViewGroup extends View {public boolean drawChild(android.graphics.Canvas c,View v,long t){return true;}}',
'com/android/systemui/plugins/keyguard/ui/clocks/ClockFaceController.java':'package com.android.systemui.plugins.keyguard.ui.clocks;public interface ClockFaceController {android.view.View getView();}',
'com/android/systemui/plugins/keyguard/ui/clocks/ClockController.java':'package com.android.systemui.plugins.keyguard.ui.clocks;public interface ClockController {ClockFaceController getSmallClock();ClockFaceController getLargeClock();}',
'com/android/keyguard/ClockEventController.java':"""package com.android.keyguard;public class ClockEventController {
 public boolean isPreview;public com.android.systemui.plugins.keyguard.ui.clocks.ClockController clock;
 public static void access$handleDoze(ClockEventController c,float a){}public void setClock(com.android.systemui.plugins.keyguard.ui.clocks.ClockController c){}
}""",
'com/android/systemui/statusbar/notification/stack/NotificationStackScrollLayout.java':'package com.android.systemui.statusbar.notification.stack;public class NotificationStackScrollLayout extends android.view.View {}',
'com/android/systemui/statusbar/notification/stack/NotificationStackScrollLayoutController.java':'package com.android.systemui.statusbar.notification.stack;public class NotificationStackScrollLayoutController {public NotificationStackScrollLayout mView;public void updateAlpha(){}}',
'org/aliveclean/AospVisualContentTest.java':"""package org.aliveclean;
import android.view.*;import android.graphics.Canvas;import android.os.SystemClock;import de.robv.android.xposed.*;import java.lang.reflect.*;import java.util.*;import com.android.keyguard.ClockEventController;import com.android.systemui.plugins.keyguard.ui.clocks.*;import com.android.systemui.statusbar.notification.stack.*;
public class AospVisualContentTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("content "+checks);}
 static Method draw;static ViewGroup parent=new ViewGroup();static View small=new View(),large=new View();
 static Canvas begin(View child)throws Throwable {Canvas c=new Canvas();pending=XposedBridge.before(draw,parent,c,child,0L);return c;}
 static XC_MethodHook.MethodHookParam pending;
 static void end(Canvas c,boolean error)throws Throwable{XposedBridge.finish(pending,true,error?new Error("native draw"):null);check(c.depth==1&&!c.clipped&&c.alpha==255);if(!error)check(Boolean.TRUE.equals(pending.getResult()));}
 public static void main(String[] args)throws Throwable{
  String[] episode={"sleep"};boolean[] fade={true};List<String> logs=new ArrayList<>();
  Runnable refresh=AospVisualContent.install(AospVisualContentTest.class.getClassLoader(),()->episode[0],()->fade[0],v->v.parent==parent,logs::add);
  check(logs.get(0).contains("READY"));check(XposedBridge.hooks.size()==4);draw=ViewGroup.class.getDeclaredMethod("drawChild",Canvas.class,View.class,long.class);
  small.parent=large.parent=parent;ClockEventController event=new ClockEventController();event.clock=new ClockController(){public ClockFaceController getSmallClock(){return ()->small;}public ClockFaceController getLargeClock(){return ()->large;}};
  Method doze=ClockEventController.class.getDeclaredMethod("access$handleDoze",ClockEventController.class,float.class);XC_MethodHook.MethodHookParam p=XposedBridge.before(doze,null,event,.5f);XposedBridge.finish(p,null,null);
  Canvas c=begin(small);check(c.clipped);end(c,false);check(small.alpha==.7f);
  c=begin(large);check(c.clipped);end(c,true);
  View foreign=new View();foreign.parent=parent;c=begin(foreign);check(!c.clipped&&c.alpha==255);end(c,false);
  small.display.id=1;c=begin(small);check(!c.clipped);end(c,false);small.display.id=0;
  small.attached=false;c=begin(small);check(!c.clipped);end(c,false);small.attached=true;
  NotificationStackScrollLayoutController stack=new NotificationStackScrollLayoutController();stack.mView=new NotificationStackScrollLayout();stack.mView.parent=parent;
  Method update=NotificationStackScrollLayoutController.class.getDeclaredMethod("updateAlpha");p=XposedBridge.before(update,stack);XposedBridge.finish(p,null,null);c=begin(stack.mView);check(c.clipped);end(c,false);
  episode[0]=null;refresh.run();c=begin(small);check(!c.clipped&&c.alpha==0);end(c,false);
  SystemClock.now+=150;c=begin(small);check(!c.clipped&&c.alpha>0&&c.alpha<255);end(c,false);
  // Wake/cancel during a release fade must restore the native clock immediately.
  fade[0]=false;refresh.run();c=begin(small);check(!c.clipped&&c.alpha==255);end(c,false);check(small.alpha==.7f);
  episode[0]="next";refresh.run();c=begin(small);check(c.clipped);end(c,false);episode[0]=null;refresh.run();c=begin(small);check(!c.clipped&&c.alpha==255);end(c,false);
  System.out.println("AOSP_VISUAL_CONTENT_OK checks="+checks);
 }
}"""
})

FILES.update({
'android/app/WallpaperManager.java':"""package android.app;public class WallpaperManager {
 public static final int FLAG_LOCK=2,FLAG_SYSTEM=1;public WallpaperInfo info;public int id=42;
 public WallpaperInfo getWallpaperInfo(){return info;}public WallpaperInfo getWallpaperInfo(int which){return info;}public int getWallpaperId(int which){return id;}
 public interface OnColorsChangedListener {void onColorsChanged(WallpaperColors c,int which,int user);}
}""",
'android/app/WallpaperColors.java':"""package android.app;import android.graphics.Bitmap;public class WallpaperColors {
 public final int color;public WallpaperColors(int c){color=c;}public boolean equals(Object o){return o instanceof WallpaperColors&&color==((WallpaperColors)o).color;}
 public static WallpaperColors fromBitmap(Bitmap b){long sum=0;for(int y=0;y<b.h;y++)for(int x=0;x<b.w;x++)sum+=b.pixels[y][x];return new WallpaperColors((int)(sum/(b.w*b.h)));}
}""",
'android/graphics/Bitmap.java':"""package android.graphics;public class Bitmap {
 public final int w,h;public final int[][] pixels;public boolean recycled;public Bitmap(int x,int y){w=x;h=y;pixels=new int[h][w];}
 public int getWidth(){return w;}public int getHeight(){return h;}public void recycle(){recycled=true;}
 public static Bitmap createBitmap(Bitmap b,int l,int t,int w,int h){if(l==0&&t==0&&w==b.w&&h==b.h)return b;Bitmap n=new Bitmap(w,h);for(int y=0;y<h;y++)for(int x=0;x<w;x++)n.pixels[y][x]=b.pixels[t+y][l+x];return n;}
}""",
'android/content/Intent.java':"""package android.content;import java.util.*;public class Intent {
 public static final int FLAG_RECEIVER_FOREGROUND=1;final String action;final Map<String,Object> extras=new HashMap<>();public Intent(String a){action=a;}public String getAction(){return action;}
 public Intent setPackage(String p){return this;}public Intent addFlags(int f){return this;}public Intent putExtra(String n,Object v){extras.put(n,v);return this;}public <T>T getParcelableExtra(String n,Class<T> c){return c.cast(extras.get(n));}
}""",
'android/content/IntentFilter.java':'package android.content;public class IntentFilter {public IntentFilter(String a){}}',
'android/content/BroadcastReceiver.java':'package android.content;public abstract class BroadcastReceiver {public int senderUid;public String senderPackage;public abstract void onReceive(Context c,Intent i);}',
'android/content/pm/PackageManager.java':'package android.content.pm;public class PackageManager {public int uid=10226;public int getPackageUid(String n,int f)throws NameNotFoundException{return uid;}public static class NameNotFoundException extends Exception {}}',
'android/content/Context.java':"""package android.content;public class Context {
 public static final int RECEIVER_EXPORTED=2;public final android.content.pm.PackageManager packages=new android.content.pm.PackageManager();
 public final android.app.WallpaperManager wallpaper=new android.app.WallpaperManager();public final android.os.PowerManager power=new android.os.PowerManager();public final android.app.KeyguardManager guard=new android.app.KeyguardManager();
 public BroadcastReceiver receiver;public boolean sendFail;public Context getApplicationContext(){return this;}public android.content.pm.PackageManager getPackageManager(){return packages;}
 @SuppressWarnings("unchecked") public <T>T getSystemService(Class<T> c){return (T)(c==android.app.WallpaperManager.class?wallpaper:c==android.os.PowerManager.class?power:guard);}
 public Intent registerReceiver(BroadcastReceiver r,IntentFilter f,int flags){receiver=r;return null;}
 public void sendOrderedBroadcast(Intent i,String p,android.os.Bundle o,BroadcastReceiver done,android.os.Handler h,int code,String d,android.os.Bundle extra){if(sendFail)throw new IllegalStateException("broadcast");done.onReceive(this,new Intent("done"));}
}""",
'android/app/Activity.java':'package android.app;public class Activity {public static final int RESULT_CANCELED=0;}',
'android/app/BroadcastOptions.java':'package android.app;public class BroadcastOptions {}',
'android/app/KeyguardManager.java':'package android.app;public class KeyguardManager {public boolean locked;public boolean isKeyguardLocked(){return locked;}}',
'android/os/PowerManager.java':'package android.os;public class PowerManager {public boolean interactive=true;public boolean isInteractive(){return interactive;}}',
'android/os/Bundle.java':'package android.os;public class Bundle {}',
'android/os/Process.java':'package android.os;public class Process {public static UserHandle myUserHandle(){return new UserHandle(0);}}',
'android/os/UserHandle.java':'package android.os;public class UserHandle {final int id;public UserHandle(int n){id=n;}public static UserHandle getUserHandleForUid(int u){return new UserHandle(u/100000);}public boolean equals(Object o){return o instanceof UserHandle&&id==((UserHandle)o).id;}}',
'android/os/Handler.java':'package android.os;public class Handler {Runnable pending;public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}public boolean postDelayed(Runnable r,long t){pending=r;return true;}public boolean hasCallbacks(Runnable r){return pending==r;}public void removeCallbacks(Runnable r){if(pending==r)pending=null;}}',
'org/aliveclean/AospHandoffTransport.java':"""package org.aliveclean;import android.content.BroadcastReceiver;final class AospHandoffTransport {
 static android.os.Bundle identityOptions(){return new android.os.Bundle();}static int sentUid(BroadcastReceiver r){return r.senderUid;}static String sentPackage(BroadcastReceiver r){return r.senderPackage;}
}""",
'org/aliveclean/CleanWallpaper.java':'package org.aliveclean;public class CleanWallpaper {}',
'org/aliveclean/SceneOptions.java':'package org.aliveclean;final class SceneOptions {final long revision,appliedUptime;SceneOptions(long r,long t){revision=r;appliedUptime=t;}}',
'com/android/systemui/settings/UserTracker.java':'package com.android.systemui.settings;public interface UserTracker {}',
'com/android/systemui/settings/UserTrackerImpl.java':'package com.android.systemui.settings;public class UserTrackerImpl implements UserTracker {public int user;public int getUserId(){return user;}}',
'com/android/systemui/theme/ThemeOverlayController.java':"""package com.android.systemui.theme;public class ThemeOverlayController {
 public boolean mAcceptColorEvents;public com.android.systemui.settings.UserTracker mUserTracker=new com.android.systemui.settings.UserTrackerImpl();
 public ThemeOverlayController$2 mOnColorsChangedListener=new ThemeOverlayController$2(this);
}""",
'com/android/systemui/theme/ThemeOverlayController$2.java':"""package com.android.systemui.theme;public class ThemeOverlayController$2 implements android.app.WallpaperManager.OnColorsChangedListener {
 public ThemeOverlayController this$0;public ThemeOverlayController$2(ThemeOverlayController c){this$0=c;}public void onColorsChanged(android.app.WallpaperColors c,int which,int user){}
}""",
'org/aliveclean/AospColorDeliveryTest.java':"""package org.aliveclean;
import android.app.*;import android.content.*;import android.os.*;import de.robv.android.xposed.*;import java.lang.reflect.*;import java.util.*;import com.android.systemui.theme.*;
public class AospColorDeliveryTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("color "+checks);}
 static Context context=new Context();static ThemeOverlayController theme=new ThemeOverlayController();static Method callback;static WallpaperColors colors=new WallpaperColors(22);
 static void arm(int uid,String pkg,WallpaperColors value){context.receiver.senderUid=uid;context.receiver.senderPackage=pkg;context.receiver.onReceive(context,new Intent("org.aliveclean.aosp.MANUAL_COLOR").putExtra("colors",value));}
 static void arm(){arm(10226,"org.aliveclean",colors);}
 static boolean callback(WallpaperColors c,int flags,int user,boolean error)throws Throwable{
  XC_MethodHook.MethodHookParam p=XposedBridge.before(callback,theme.mOnColorsChangedListener,c,flags,user);boolean during=theme.mAcceptColorEvents;
  XposedBridge.finish(p,null,error?new Error("native"):null);return during;
 }
 public static void main(String[] args)throws Throwable{
  context.wallpaper.info=new WallpaperInfo(new ComponentName("org.aliveclean","org.aliveclean.CleanWallpaper"));
  List<String> logs=new ArrayList<>();AospColorDelivery.install(AospColorDeliveryTest.class.getClassLoader(),logs::add);check(logs.get(0).contains("READY"));AospColorDelivery.connect(context,logs::add);check(context.receiver!=null);
  callback=theme.mOnColorsChangedListener.getClass().getDeclaredMethod("onColorsChanged",WallpaperColors.class,int.class,int.class);
  check(!callback(colors,1,0,false));arm();check(callback(new WallpaperColors(22),1,0,false));check(!theme.mAcceptColorEvents);check(!callback(colors,1,0,false));
  arm();check(callback(colors,3,0,true));check(!theme.mAcceptColorEvents);
  arm(9999,"org.aliveclean",colors);check(!callback(colors,1,0,false));arm(10226,"foreign",colors);check(!callback(colors,1,0,false));arm(110226,"org.aliveclean",colors);check(!callback(colors,1,0,false));
  arm();check(!callback(new WallpaperColors(33),1,0,false));check(!callback(colors,2,0,false));check(!callback(colors,1,1,false));check(callback(colors,1,0,false));
  arm();context.wallpaper.id++;check(!callback(colors,1,0,false));context.wallpaper.id--;check(callback(colors,1,0,false));
  arm();SystemClock.now+=2500;check(!callback(colors,1,0,false));
  context.power.interactive=false;arm();check(!callback(colors,1,0,false));context.power.interactive=true;
  context.guard.locked=true;arm();check(!callback(colors,1,0,false));context.guard.locked=false;
  arm();context.power.interactive=false;check(!callback(colors,1,0,false));context.power.interactive=true;check(callback(colors,1,0,false));
  context.wallpaper.info=new WallpaperInfo(new ComponentName("foreign","foreign.Wallpaper"));arm();check(!callback(colors,1,0,false));context.wallpaper.info=new WallpaperInfo(new ComponentName("org.aliveclean","org.aliveclean.CleanWallpaper"));
  theme.mAcceptColorEvents=true;arm();check(callback(colors,1,0,false));check(theme.mAcceptColorEvents);theme.mAcceptColorEvents=false;check(!callback(colors,1,0,false));
  check(AospColorDelivery.consumeManual(new SceneOptions(9,SystemClock.now)));check(!AospColorDelivery.consumeManual(new SceneOptions(9,SystemClock.now)));
  check(!AospColorDelivery.consumeManual(new SceneOptions(10,SystemClock.now+1)));check(!AospColorDelivery.consumeManual(new SceneOptions(11,SystemClock.now-5000)));check(!AospColorDelivery.consumeManual(new SceneOptions(0,SystemClock.now)));
  int[] calls={0};Handler main=new Handler(Looper.getMainLooper());AospColorDelivery.beforeNotify(context,main,colors,()->calls[0]++);check(calls[0]==1);
  context.sendFail=true;AospColorDelivery.beforeNotify(context,main,colors,()->calls[0]++);check(calls[0]==2);
  System.out.println("AOSP_COLOR_DELIVERY_OK checks="+checks);
 }
}""",
'org/aliveclean/PhotoPaletteTest.java':"""package org.aliveclean;import android.graphics.Bitmap;
public class PhotoPaletteTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("palette "+checks);}
 public static void main(String[] args){
  Bitmap landscape=new Bitmap(200,100);for(int y=0;y<100;y++)for(int x=0;x<200;x++)landscape.pixels[y][x]=x<50?100:x>=150?100:20;
  check(PhotoPalette.colors(landscape,100,100).color==20);check(!landscape.recycled);check(PhotoPalette.colors(landscape,200,100).color==60);check(!landscape.recycled);
  Bitmap portrait=new Bitmap(100,200);for(int y=0;y<200;y++)for(int x=0;x<100;x++)portrait.pixels[y][x]=y<50?100:y>=150?200:50;
  check(PhotoPalette.colors(portrait,100,100).color==50);check(!portrait.recycled);
  Bitmap single=new Bitmap(1,1);single.pixels[0][0]=55;check(PhotoPalette.colors(single,10,100).color==55);check(!single.recycled);
  System.out.println("PHOTO_PALETTE_OK checks="+checks);
 }
}"""
})

sources=[]
for name,text in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');sources.append(p)
for name in ['AppliedWallpaper','AospAmbientAccess','AospDozeBlur','AospVisualContent','AospColorDelivery','PhotoPalette','PhotoViewport']:sources.append(ROOT/'app/java/org/aliveclean'/(name+'.java'))
classes=OUT/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(JDK/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,sources)],check=True)
subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.AospBindingTest'],check=True)

for test in ['AospDozeBlurTest','AospVisualContentTest','AospColorDeliveryTest','PhotoPaletteTest']:
 subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.'+test],check=True)
