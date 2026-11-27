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
'com/android/systemui/keyguard/ui/view/KeyguardRootView.java':'package com.android.systemui.keyguard.ui.view;public class KeyguardRootView extends android.view.ViewGroup {}',
'org/aliveclean/AospVisualContentTest.java':"""package org.aliveclean;
import android.view.*;import android.graphics.Canvas;import android.os.SystemClock;import de.robv.android.xposed.*;import java.lang.reflect.*;import java.util.*;import com.android.keyguard.ClockEventController;import com.android.systemui.plugins.keyguard.ui.clocks.*;import com.android.systemui.statusbar.notification.stack.*;
public class AospVisualContentTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("content "+checks);}
 static Method draw;static ViewGroup parent=new ViewGroup();static View small=new View(),large=new View();
 static Canvas begin(View child)throws Throwable {Canvas c=new Canvas();pending=XposedBridge.before(draw,parent,c,child,0L);return c;}
 static XC_MethodHook.MethodHookParam pending;
 static void end(Canvas c,boolean error)throws Throwable{XposedBridge.finish(pending,true,error?new Error("native draw"):null);check(c.depth==1&&!c.clipped&&c.alpha==255);if(!error)check(Boolean.TRUE.equals(pending.getResult()));}
 public static void main(String[] args)throws Throwable{
  String[] episode={"sleep"};boolean[] fade={true},wake={false};List<String> logs=new ArrayList<>();
  Runnable refresh=AospVisualContent.install(AospVisualContentTest.class.getClassLoader(),()->episode[0],()->fade[0],()->wake[0],v->v.parent==parent,logs::add);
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
  int invalidations=small.invalidated;wake[0]=true;refresh.run();check(small.invalidated>invalidations);
  c=begin(small);check(c.clipped);end(c,false);check(small.alpha==.7f);
  c=begin(large);check(c.clipped);end(c,true);
  c=begin(stack.mView);check(!c.clipped&&c.alpha==255);end(c,false);
  c=begin(foreign);check(!c.clipped);end(c,false);
  small.display.id=1;c=begin(small);check(!c.clipped);end(c,false);small.display.id=0;
  invalidations=small.invalidated;wake[0]=false;refresh.run();check(small.invalidated>invalidations);
  c=begin(small);check(!c.clipped&&c.alpha==255);end(c,false);check(small.alpha==.7f);
  com.android.systemui.keyguard.ui.view.KeyguardRootView group=new com.android.systemui.keyguard.ui.view.KeyguardRootView();group.parent=parent;
  c=begin(group);check(!c.clipped&&c.alpha==255);end(c,false);
  int groupInvalid=group.invalidated;wake[0]=true;refresh.run();check(group.invalidated>groupInvalid);
  // An empty canvas clip encloses the complete native root, including arbitrary present/future children.
  c=begin(group);check(c.clipped);end(c,false);check(group.alpha==.7f);
  c=begin(group);check(c.clipped);end(c,true);
  ViewGroup normalShade=new ViewGroup();normalShade.parent=parent;c=begin(normalShade);check(!c.clipped);end(c,false);
  c=begin(stack.mView);check(!c.clipped);end(c,false); // A notification shade outside keyguard is unchanged.
  group.display.id=1;c=begin(group);check(!c.clipped);end(c,false);group.display.id=0;
  group.attached=false;c=begin(group);check(!c.clipped);end(c,false);group.attached=true;
  group.parent=new ViewGroup();c=begin(group);check(!c.clipped);end(c,false);group.parent=parent;
  groupInvalid=group.invalidated;wake[0]=false;refresh.run();check(group.invalidated>groupInvalid);
  c=begin(group);check(!c.clipped&&c.alpha==255);end(c,false);
  episode[0]="sleep-again";refresh.run();c=begin(group);check(!c.clipped&&c.alpha==255);end(c,false);
  c=begin(small);check(c.clipped);end(c,false);episode[0]=null;refresh.run();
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


_context=FILES['android/content/Context.java']
_context=_context.replace('public class Context {','''public class Context {
 public Context ce;private Context dp;private boolean protectedData;private final java.io.File base;
 public final android.os.UserManager user=new android.os.UserManager();private final java.util.Map<String,SharedPreferences> prefs=new java.util.HashMap<>();public int credentialReads;
 public Context(){ce=this;try{base=java.nio.file.Files.createTempDirectory("alive-store-test-").toFile();}catch(java.io.IOException e){throw new RuntimeException(e);}}
 private Context(Context c){ce=c;protectedData=true;base=c.base;}
 public boolean isDeviceProtectedStorage(){return protectedData;}public Context createDeviceProtectedStorageContext(){if(protectedData)return this;if(dp==null)dp=new Context(this);return dp;}
 public Context createCredentialProtectedStorageContext(){return ce;}
 public java.io.File getFilesDir(){if(!protectedData&&!ce.user.unlocked)throw new IllegalStateException("CE locked");java.io.File f=new java.io.File(base,protectedData?"de":"ce");f.mkdirs();return f;}
 public SharedPreferences getSharedPreferences(String n,int mode){if(!protectedData){ce.credentialReads++;if(!ce.user.unlocked)throw new IllegalStateException("CE locked");}SharedPreferences p=prefs.get(n);if(p==null){p=new MemoryPreferences();prefs.put(n,p);}return p;}
''').replace('getApplicationContext(){return this;}','getApplicationContext(){return ce;}').replace('return (T)(c==android.app.WallpaperManager.class?','return (T)(c==android.os.UserManager.class?ce.user:c==android.app.WallpaperManager.class?')
FILES['android/content/Context.java']=_context
FILES.update({
'android/os/UserManager.java':'package android.os;public class UserManager {public boolean unlocked=true;public boolean isUserUnlocked(){return unlocked;}}',
'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public interface SharedPreferences {
 Map<String,?> getAll();boolean getBoolean(String n,boolean d);int getInt(String n,int d);long getLong(String n,long d);String getString(String n,String d);Editor edit();
 interface Editor {Editor putBoolean(String n,boolean v);Editor putInt(String n,int v);Editor putLong(String n,long v);Editor putString(String n,String v);boolean commit();}
}''',
'android/content/MemoryPreferences.java':'''package android.content;import java.util.*;public class MemoryPreferences implements SharedPreferences {
 final Map<String,Object> data=new HashMap<>();public Map<String,?> getAll(){return new HashMap<>(data);}public boolean getBoolean(String n,boolean d){return data.containsKey(n)?(Boolean)data.get(n):d;}public int getInt(String n,int d){return data.containsKey(n)?(Integer)data.get(n):d;}public long getLong(String n,long d){return data.containsKey(n)?(Long)data.get(n):d;}public String getString(String n,String d){return data.containsKey(n)?(String)data.get(n):d;}
 public Editor edit(){return new Editor(){Map<String,Object> next=new HashMap<>(data);public Editor putBoolean(String n,boolean v){next.put(n,v);return this;}public Editor putInt(String n,int v){next.put(n,v);return this;}public Editor putLong(String n,long v){next.put(n,v);return this;}public Editor putString(String n,String v){next.put(n,v);return this;}public boolean commit(){data.clear();data.putAll(next);return true;}};}
}''',
'android/util/AtomicFile.java':'''package android.util;import java.io.*;public class AtomicFile {
 final File file,temp;public AtomicFile(File f){file=f;temp=new File(f.getPath()+".new");}public FileOutputStream startWrite()throws IOException{return new FileOutputStream(temp);}
 public void finishWrite(FileOutputStream s){try{s.close();if(!temp.renameTo(file))throw new IOException("rename");}catch(IOException e){throw new RuntimeException(e);}}
 public void failWrite(FileOutputStream s){try{s.close();}catch(IOException ignored){}temp.delete();}
}''',
'org/aliveclean/SceneOptions.java':'''package org.aliveclean;import android.content.SharedPreferences;final class SceneOptions {
 static final String APPLIED="scene",DRAFT="scene.preview";final long revision,appliedUptime;int cosmic;String photo="photo",homePhoto="photo",framePhoto="photo";boolean followLock=true,framePair;VivoOptions vivo;
 SceneOptions(long r,long t){revision=r;appliedUptime=t;}SceneOptions(SharedPreferences p){this(p.getLong("applied_revision",0),p.getLong("applied_uptime",0));cosmic=p.getInt("cosmic",0);photo=p.getString("photo","photo");}
 boolean pairedFrame(){return framePair;}SharedPreferences.Editor edit(SharedPreferences p){return p.edit().putInt("cosmic",cosmic).putString("photo",photo).putLong("applied_revision",revision).putLong("applied_uptime",appliedUptime);}
}''',
'org/aliveclean/VivoOptions.java':'package org.aliveclean;class VivoOptions {java.util.ArrayList<String> photos=new java.util.ArrayList<>(),rasterVideos=new java.util.ArrayList<>();String paint="",subject="",video="",videoFirstFrame="";}',
'org/aliveclean/AppliedSceneStoreTest.java':'''package org.aliveclean;import android.content.*;import java.io.*;import java.nio.file.*;import java.util.*;
public class AppliedSceneStoreTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("store "+checks);}interface Action{void run()throws Exception;}
 static void fails(Action r)throws Exception{try{r.run();throw new AssertionError("expected failure");}catch(IOException expected){checks++;}}
 public static void main(String[] args)throws Exception{
  Context c=new Context();SharedPreferences old=c.getSharedPreferences(SceneOptions.APPLIED,0);old.edit().putInt("cosmic",15).commit();c.getSharedPreferences(SceneOptions.DRAFT,0).edit().putString("photo","draft.jpg").commit();
  Files.write(new File(c.getFilesDir(),"draft.jpg").toPath(),new byte[]{9});c.user.unlocked=false;int reads=c.credentialReads;
  check(!AppliedSceneStore.prepare(c));check(!AppliedSceneStore.ready(c));check(AppliedSceneStore.preferences(c).getAll().isEmpty());check(c.credentialReads==reads);
  c.user.unlocked=true;check(AppliedSceneStore.prepare(c));check(AppliedSceneStore.ready(c));check(AppliedSceneStore.preferences(c).getInt("cosmic",0)==15);check(!new File(AppliedSceneStore.runtime(c).getFilesDir(),"draft.jpg").exists());
  c.user.unlocked=false;reads=c.credentialReads;check(AppliedSceneStore.prepare(c));check(AppliedSceneStore.preferences(c).getInt("cosmic",0)==15);check(c.credentialReads==reads);
  fails(()->AppliedSceneStore.publish(c,new SceneOptions(0,0)));check(c.credentialReads==reads);c.user.unlocked=true;
  SceneOptions photo=new SceneOptions(20,0);photo.photo="picked.jpg";File original=new File(c.getFilesDir(),photo.photo);byte[] first={1,2,3};Files.write(original.toPath(),first);
  check(AppliedSceneStore.publish(c,photo));File copied=new File(AppliedSceneStore.runtime(c).getFilesDir(),photo.photo);check(Arrays.equals(Files.readAllBytes(copied.toPath()),first));check(Arrays.equals(Files.readAllBytes(original.toPath()),first));
  check(AppliedSceneStore.publish(c,photo));Files.write(original.toPath(),new byte[]{4,5,6});fails(()->AppliedSceneStore.publish(c,photo));check(Arrays.equals(Files.readAllBytes(copied.toPath()),first));check(Files.readAllBytes(original.toPath())[0]==4);
  SceneOptions bad=new SceneOptions(21,0);bad.photo="../outside.jpg";fails(()->AppliedSceneStore.publish(c,bad));check(AppliedSceneStore.preferences(c).getString("photo","").equals("picked.jpg"));
  bad.photo="missing.jpg";fails(()->AppliedSceneStore.publish(c,bad));check(AppliedSceneStore.preferences(c).getString("photo","").equals("picked.jpg"));
  Context other=new Context();check(!AppliedSceneStore.ready(other));check(!new File(other.getFilesDir(),"picked.jpg").exists());check(old.getInt("cosmic",0)==15);
  System.out.println("APPLIED_DIRECT_BOOT_OK checks="+checks);
 }
}''',
'android/content/res/AssetManager.java':'package android.content.res;public class AssetManager {}',
'android/graphics/Color.java':'''package android.graphics;public class Color {public static int parseColor(String s){long v=Long.parseLong(s.substring(1),16);return (int)(s.length()==7?(v|0xff000000L):v);}public static int red(int c){return (c>>16)&255;}public static int green(int c){return (c>>8)&255;}public static int blue(int c){return c&255;}public static int alpha(int c){return c>>>24;}}''',
'android/view/animation/Interpolator.java':'package android.view.animation;public interface Interpolator {float getInterpolation(float t);}',
'android/view/animation/PathInterpolator.java':'package android.view.animation;public class PathInterpolator implements Interpolator {public PathInterpolator(float a,float b,float c,float d){}public float getInterpolation(float t){return t;}}',
'org/json/JSONException.java':'package org.json;public class JSONException extends RuntimeException {public JSONException(String s){super(s);}}',
'org/json/JSONArray.java':'package org.json;public class JSONArray {public double getDouble(int i){throw new JSONException("unexpected camera array");}}',
'org/json/JSONObject.java':'''package org.json;import java.util.*;import java.io.*;public class JSONObject {
 final Properties values;final String prefix;public JSONObject(String s){values=new Properties();prefix="";try{values.load(new StringReader(s));}catch(IOException e){throw new JSONException(e.toString());}}
 JSONObject(Properties p,String n){values=p;prefix=n;}String value(String n){String v=values.getProperty(prefix+n);if(v==null)throw new JSONException(prefix+n);return v;}
 public JSONObject getJSONObject(String n){return new JSONObject(values,prefix+n+".");}public double getDouble(String n){return Double.parseDouble(value(n));}public String getString(String n){return value(n);}public JSONArray getJSONArray(String n){return new JSONArray();}
}''',
'org/aliveclean/AssetGl.java':'''package org.aliveclean;public class AssetGl {static String text(android.content.res.AssetManager a,String n)throws java.io.IOException {return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("white.fixture"))),java.nio.charset.StandardCharsets.UTF_8);}}''',
'org/aliveclean/WhiteAmbientPositionTest.java':'''package org.aliveclean;public class WhiteAmbientPositionTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("white "+checks);}
 static void endpoint(CosmicMotion m){check(Math.abs(m.values[0])<.0001f);check(Math.abs(.5f-m.values[1]-.45f)<.0001f);}
 public static void main(String[] args)throws Exception{
  for(int initial=0;initial<3;initial++){
   CosmicMotion m=new CosmicMotion(new android.content.res.AssetManager(),15,false,initial);if(initial==0)check(Math.abs(m.values[1]-.325f)<.0001f);
   AospScenePolicy.position(m);if(initial==0)endpoint(m);m.change(0,false);endpoint(m);m.change(2,false);m.change(0,true);m.advance(0,1);m.advance(3_000_000_000L,1);endpoint(m);
  }
  System.out.println("WHITE_AMBIENT_POSITION_OK checks="+checks);
 }
}'''
})
import json
_flat={}
def _flatten_white(value,prefix=''):
 for name,v in value.items():
  if isinstance(v,dict):_flatten_white(v,prefix+name+'.')
  else:_flat[prefix+name]=str(v)
_flatten_white(json.loads((ROOT/'app/assets/cosmic/v15.json').read_text(encoding='utf-8')))
_white=OUT/'white.properties';_white.parent.mkdir(parents=True,exist_ok=True);_white.write_text('\n'.join(n+'='+v for n,v in _flat.items()),encoding='utf-8')

# Native clock movement is captured from real predraw geometry, not from a replacement clock/timer.
FILES['android/graphics/Point.java']='package android.graphics;public class Point {public int x,y;}'
FILES['android/graphics/Rect.java']='''package android.graphics;public class Rect {public int left,top,right,bottom;public void set(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}public void set(Rect r){set(r.left,r.top,r.right,r.bottom);}public void setEmpty(){set(0,0,0,0);}public boolean equals(Object o){if(!(o instanceof Rect))return false;Rect r=(Rect)o;return left==r.left&&top==r.top&&right==r.right&&bottom==r.bottom;}public int hashCode(){return left+top+right+bottom;}}'''
FILES['android/view/ViewTreeObserver.java']='''package android.view;public class ViewTreeObserver {public interface OnPreDrawListener {boolean onPreDraw();}public OnPreDrawListener listener;public void addOnPreDrawListener(OnPreDrawListener l){listener=l;}public void removeOnPreDrawListener(OnPreDrawListener l){if(listener==l)listener=null;}public boolean isAlive(){return true;}public void draw(){if(listener!=null)listener.onPreDraw();}}'''
FILES['android/view/Display.java']='''package android.view;public class Display {public static final int DEFAULT_DISPLAY=0,STATE_ON=2,STATE_DOZE=3,STATE_DOZE_SUSPEND=4;public int id,state=STATE_DOZE,w=1000,h=2000;public int getDisplayId(){return id;}public int getState(){return state;}public void getRealSize(android.graphics.Point p){p.x=w;p.y=h;}}'''
FILES['android/view/View.java']=FILES['android/view/View.java'].replace('public class View {','''public class View {public final ViewTreeObserver observer=new ViewTreeObserver();public int x=400,y=200,w=100,h=200;public boolean shown=true,layout;private android.content.Context context;public android.content.Context getContext(){if(context==null)context=new android.content.Context();return context;}public View getRootView(){return parent==null?this:parent.getRootView();}public ViewTreeObserver getViewTreeObserver(){return observer;}public boolean isShown(){return shown;}public float getAlpha(){return alpha;}public boolean isLayoutRequested(){return layout;}public void getLocationOnScreen(int[] xy){xy[0]=x;xy[1]=y;}''').replace('return 100;}public int getHeight(){return 200;','return w;}public int getHeight(){return h;')
FILES['android/os/Bundle.java']='''package android.os;public class Bundle {private final java.util.Map<String,Integer> values=new java.util.HashMap<>();public void putInt(String k,int v){values.put(k,v);}public int getInt(String k){return getInt(k,0);}public int getInt(String k,int d){return values.getOrDefault(k,d);}}'''
FILES['org/aliveclean/AospHandoffTransport.java']='''package org.aliveclean;public class AospHandoffTransport {static android.os.Bundle identityOptions(){return new android.os.Bundle();}static int sentUid(android.content.BroadcastReceiver r){return r.senderUid;}static String sentPackage(android.content.BroadcastReceiver r){return r.senderPackage;}public static final String ACTION_LAYOUT="layout";public static int sends;public static android.os.Bundle last;public static void send(android.content.Context c,String action,android.os.Bundle b){sends++;last=b;}}'''
FILES['org/aliveclean/AospClockTrackerTest.java']='''package org.aliveclean;
import android.view.*;import de.robv.android.xposed.*;import java.lang.reflect.*;import com.android.keyguard.ClockEventController;import com.android.systemui.plugins.keyguard.ui.clocks.*;
public class AospClockTrackerTest {
 static int checks;static boolean selected=true;static void check(boolean v){checks++;if(!v)throw new AssertionError("clock "+checks);}
 static Method doze;static void amount(ClockEventController c,float a)throws Throwable{XC_MethodHook.MethodHookParam p=XposedBridge.before(doze,null,c,a);XposedBridge.finish(p,null,null);}
 public static void main(String[] args)throws Throwable{
  AospClockTracker.install(AospClockTrackerTest.class.getClassLoader(),()->selected,s->{});check(XposedBridge.hooks.size()==2);
  ClockEventController c=new ClockEventController();View small=new View(),large=new View();ViewGroup root=new ViewGroup();small.parent=large.parent=root;small.alpha=0;large.alpha=1;
  c.clock=new ClockController(){public ClockFaceController getSmallClock(){return ()->small;}public ClockFaceController getLargeClock(){return ()->large;}};
  doze=ClockEventController.class.getDeclaredMethod("access$handleDoze",ClockEventController.class,float.class);
  amount(c,.5f);root.observer.draw();check(AospHandoffTransport.sends==0);
  amount(c,1);root.observer.draw();check(AospHandoffTransport.sends==1);AodRegion region=AospClockTracker.region(AospHandoffTransport.last);check(region!=null&&region.top==200&&region.bottom==400);
  root.observer.draw();check(AospHandoffTransport.sends==1);large.y+=8;root.observer.draw();check(AospHandoffTransport.sends==2);
  selected=false;large.y+=8;root.observer.draw();check(AospHandoffTransport.sends==2);selected=true;
  root.display.id=1;root.observer.draw();check(AospHandoffTransport.sends==2);root.display.id=0;
  root.display.w=2000;root.display.h=1000;root.observer.draw();check(AospHandoffTransport.sends==2);root.display.w=1000;root.display.h=2000;
  root.display.state=Display.STATE_ON;root.observer.draw();check(AospHandoffTransport.sends==2);root.display.state=Display.STATE_DOZE_SUSPEND;root.observer.draw();check(AospHandoffTransport.sends==3);
  large.layout=true;large.y+=8;root.observer.draw();check(AospHandoffTransport.sends==3);large.layout=false;root.observer.draw();check(AospHandoffTransport.sends==4);
  amount(c,0);check(root.observer.listener==null);large.y+=8;root.observer.draw();check(AospHandoffTransport.sends==4);
  c.isPreview=true;amount(c,1);check(root.observer.listener==null);c.isPreview=false;
  amount(c,1);root.observer.draw();check(AospHandoffTransport.sends==5);
  ViewGroup replacement=new ViewGroup();View next=new View();next.parent=replacement;next.alpha=1;
  c.clock=new ClockController(){public ClockFaceController getSmallClock(){return ()->next;}public ClockFaceController getLargeClock(){return ()->next;}};
  Method set=ClockEventController.class.getDeclaredMethod("setClock",ClockController.class);XC_MethodHook.MethodHookParam p=XposedBridge.before(set,c,c.clock);XposedBridge.finish(p,null,null);
  check(root.observer.listener==null);replacement.observer.draw();check(AospHandoffTransport.sends==6);
  System.out.println("NATIVE_AOD_CLOCK_MOVEMENT_OK checks="+checks);
 }
}'''

# Preview source isolation, high-resolution visible-crop decode, and private palette cache.
FILES['android/content/SharedPreferences.java']=FILES['android/content/SharedPreferences.java'].replace('boolean commit();','Editor remove(String key);Editor clear();default void apply(){commit();}boolean commit();')
FILES['android/content/MemoryPreferences.java']=FILES['android/content/MemoryPreferences.java'].replace('public boolean commit(){','public Editor remove(String key){next.remove(key);return this;}public Editor clear(){next.clear();return this;}public boolean commit(){')
FILES['android/content/Context.java']=FILES['android/content/Context.java'].replace('public Context getApplicationContext(){','public Object getContentResolver(){return this;}public Context getApplicationContext(){')
FILES['android/provider/Settings.java']='package android.provider;public class Settings {public static class Global {public static int boot=7;public static int getInt(Object r,String key,int fallback){return boot;}}}'
FILES['android/os/Parcel.java']='''package android.os;public class Parcel {int value;public static Parcel obtain(){return new Parcel();}public void writeInt(int n){value=n;}public int readInt(){return value;}public byte[] marshall(){return java.nio.ByteBuffer.allocate(4).putInt(value).array();}public void unmarshall(byte[] bytes,int offset,int length){value=java.nio.ByteBuffer.wrap(bytes,offset,length).getInt();}public void setDataPosition(int p){}public void recycle(){}}'''
FILES['android/util/Base64.java']='package android.util;public class Base64 {public static final int NO_WRAP=2;public static byte[] decode(String v,int flags){return java.util.Base64.getDecoder().decode(v);}public static String encodeToString(byte[] v,int flags){return java.util.Base64.getEncoder().encodeToString(v);}}'
FILES['android/app/WallpaperColors.java']=FILES['android/app/WallpaperColors.java'].replace('public final int color;','public static class Creator {public WallpaperColors createFromParcel(android.os.Parcel p){return new WallpaperColors(p.readInt());}}public static final Creator CREATOR=new Creator();public void writeToParcel(android.os.Parcel p,int flags){p.writeInt(color);}public final int color;')
FILES['android/graphics/Rect.java']=FILES['android/graphics/Rect.java'].replace('public int left,top,right,bottom;','public int left,top,right,bottom;public Rect(){}public Rect(int l,int t,int r,int b){set(l,t,r,b);}')
FILES['android/graphics/ImageDecoder.java']='''package android.graphics;public class ImageDecoder {
 public static final int ALLOCATOR_SOFTWARE=1;public static int decodedWidth,decodedHeight;public static Rect crop;public static int allocations;
 public static class Source {int w,h;public Source(int a,int b){w=a;h=b;}}
 public static class Size {int w,h;Size(int a,int b){w=a;h=b;}public int getWidth(){return w;}public int getHeight(){return h;}}
 public static class Info {Size size;Info(Source s){size=new Size(s.w,s.h);}public Size getSize(){return size;}}
 public interface OnHeaderDecodedListener {void onHeaderDecoded(ImageDecoder decoder,Info info,Source source);}
 public static Bitmap decodeBitmap(Source source,OnHeaderDecodedListener listener)throws java.io.IOException{decodedWidth=source.w;decodedHeight=source.h;crop=null;listener.onHeaderDecoded(new ImageDecoder(),new Info(source),source);allocations++;return new Bitmap(1,1);}
 public void setTargetSize(int w,int h){decodedWidth=w;decodedHeight=h;}public void setCrop(Rect r){crop=r;}public void setAllocator(int a){}
}'''
FILES['org/aliveclean/ScenePreviewPhotoPaletteTest.java']='''package org.aliveclean;
import android.content.*;import android.graphics.*;import android.app.WallpaperColors;import android.os.*;
public class ScenePreviewPhotoPaletteTest {
 static int checks;static void check(boolean value){checks++;if(!value)throw new AssertionError("preview/photo "+checks);}static void near(int actual,int expected){check(Math.abs(actual-expected)<=2);}
 public static void main(String[] args)throws Exception{
  Context c=new Context();c.getSharedPreferences(SceneOptions.DRAFT,0).edit().putInt("cosmic",201).commit();SystemClock.now=10000;
  check(SystemPreview.source(c,true).equals(SceneOptions.APPLIED));SystemPreview.begin(c);check(SystemPreview.source(c,true).equals(SystemPreview.NAME));
  c.getSharedPreferences(SceneOptions.DRAFT,0).edit().putInt("cosmic",15).commit();check(c.getSharedPreferences(SystemPreview.NAME,0).getInt("cosmic",0)==201); // Lease is an immutable application preview.
  check(SystemPreview.source(c,false).equals(SceneOptions.APPLIED));SystemPreview.end(c);check(SystemPreview.source(c,true).equals(SceneOptions.APPLIED));
  SystemPreview.begin(c);SystemClock.now+=120000;check(SystemPreview.source(c,true).equals(SceneOptions.APPLIED));SystemPreview.begin(c);android.provider.Settings.Global.boot++;check(SystemPreview.source(c,true).equals(SceneOptions.APPLIED));
  SystemPreview.begin(c);c.user.unlocked=false;check(SystemPreview.source(c,true).equals(SceneOptions.APPLIED));c.user.unlocked=true;
  PhotoDecode.crop(new ImageDecoder.Source(6000,4000),1200,2670,8192);near(ImageDecoder.crop.right-ImageDecoder.crop.left,1200);near(ImageDecoder.crop.bottom-ImageDecoder.crop.top,2670);
  PhotoDecode.crop(new ImageDecoder.Source(4000,6000),1200,2670,8192);near(ImageDecoder.crop.right-ImageDecoder.crop.left,1200);near(ImageDecoder.crop.bottom-ImageDecoder.crop.top,2670);
  PhotoDecode.crop(new ImageDecoder.Source(6000,4000),1200,2670,2048);check(ImageDecoder.crop.bottom-ImageDecoder.crop.top<=2048);
  PhotoDecode.crop(new ImageDecoder.Source(800,600),1200,2670,8192);check(ImageDecoder.decodedWidth<=800&&ImageDecoder.decodedHeight<=600);
  int[] fit=PhotoDecode.fit(6000,4000,4096);check(fit[0]<=4096&&fit[1]<=4096);check((long)fit[0]*fit[1]<=8_010_000L);
  fit=PhotoDecode.fit(400,200,4096);check(fit[0]==400&&fit[1]==200);
  int allocated=ImageDecoder.allocations;try{PhotoDecode.crop(new ImageDecoder.Source(32768,32768),1200,2670,8192);throw new AssertionError("oversize");}catch(IllegalArgumentException expected){check(ImageDecoder.allocations==allocated);}
  WallpaperPaletteCache.save(c,"clean:1",new WallpaperColors(42));check(WallpaperPaletteCache.load(c,"clean:1").color==42);check(WallpaperPaletteCache.load(c,"clean:2")==null);
  for(String family:new String[]{"Earth","Moon","Mars","Saturn","Geometry","Snowmountain"}){WallpaperPaletteCache.save(c,"xiaomi:"+family+":0:32",new WallpaperColors(77));check(WallpaperPaletteCache.load(c,"xiaomi:"+family+":0:32").color==77);}
  check(WallpaperPaletteCache.load(c,"clean:1").color==42);c.user.unlocked=false;check(WallpaperPaletteCache.load(c,"clean:1").color==42);c.user.unlocked=true;
  check(WallpaperPaletteCache.load(new Context(),"clean:1")==null);Build.VERSION.SDK_INT++;check(WallpaperPaletteCache.load(c,"clean:1")==null);Build.VERSION.SDK_INT--;
  c.createDeviceProtectedStorageContext().getSharedPreferences("wallpaper.palette.clean",0).edit().putString("clean:1","***not-base64***").commit();check(WallpaperPaletteCache.load(c,"clean:1")==null);
  System.out.println("SYSTEM_PREVIEW_PHOTO_PALETTE_OK checks="+checks);
 }
}'''
FILES['org/aliveclean/AospColorDeliveryTest.java']=FILES['org/aliveclean/AospColorDeliveryTest.java'].replace('  System.out.println("AOSP_COLOR_DELIVERY_OK checks="+checks);','''  for(String family:new String[]{"Earth","Moon","Mars","Saturn","Geometry","Snowmountain"}){context.wallpaper.info=new WallpaperInfo(new ComponentName("org.aliveclean","org.aliveclean.XiaomiWallpaper$"+family));arm();check(callback(colors,1,0,false));check(!theme.mAcceptColorEvents);}
  context.wallpaper.info=new WallpaperInfo(new ComponentName("org.aliveclean","org.aliveclean.XiaomiWallpaper$Unknown"));arm();check(!callback(colors,1,0,false));
  System.out.println("AOSP_COLOR_DELIVERY_OK checks="+checks);''')

FILES['android/util/Log.java']='package android.util;public class Log {public static int w(String tag,String text,Throwable error){return 0;}}'


FILES['org/aliveclean/AospSystemUi.java']=FILES['org/aliveclean/AospSystemUi.java'].replace('boolean own=true;','boolean own=true,ambientOwn;Object ambientToken(Object repo){return own||ambientOwn?repo:null;}')
FILES['org/aliveclean/AospDozeBlurTest.java']=FILES['org/aliveclean/AospDozeBlurTest.java'].replace('access.own=true;depth.prevDozeAmount=0;','access.ambientOwn=true;check(access.token(new Object())==null);check(value()==0f);access.ambientOwn=false;access.own=true;depth.prevDozeAmount=0;')
FILES['org/aliveclean/AospColorDeliveryTest.java']=FILES['org/aliveclean/AospColorDeliveryTest.java'].replace('family));arm();check(callback','family));check(AppliedWallpaper.ambient(context.wallpaper.info,false));arm();check(callback')

sources=[]
for name,text in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');sources.append(p)
for name in ['SystemPreview','WallpaperPaletteCache','PhotoDecode','AodRegion','AospClockTracker','AppliedWallpaper','AospAmbientAccess','AospDozeBlur','AospVisualContent','AospColorDelivery','PhotoPalette','PhotoViewport','AppliedSceneStore','AospScenePolicy','WallpaperMotion','WallpaperTransitionTime','CosmicMotion']:sources.append(ROOT/'app/java/org/aliveclean'/(name+'.java'))
classes=OUT/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(JDK/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,sources)],check=True)
subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.AospBindingTest'],check=True)

for test in ['ScenePreviewPhotoPaletteTest','AospClockTrackerTest','AospDozeBlurTest','AospVisualContentTest','AospColorDeliveryTest','PhotoPaletteTest','AppliedSceneStoreTest']:
 subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.'+test],check=True)

subprocess.run([str(JDK/('java'+EXE)),'-Dwhite.fixture='+str(_white),'-cp',str(classes),'org.aliveclean.WhiteAmbientPositionTest'],check=True)

import xml.etree.ElementTree as ET
_manifest=ET.parse(ROOT/'app/AndroidManifest.xml').getroot();_a='{http://schemas.android.com/apk/res/android}'
_service=next(x for x in _manifest.findall('application/service') if x.get(_a+'name')=='.CleanWallpaper')
_receiver=next(x for x in _manifest.findall('application/receiver') if x.get(_a+'name')=='.AppliedSceneBootReceiver')
assert _service.get(_a+'directBootAware')=='true'
assert _receiver.get(_a+'directBootAware')=='true' and _receiver.get(_a+'exported')=='false'
assert _manifest.find('application').get(_a+'defaultToDeviceProtectedStorage') is None
print('DIRECT_BOOT_MANIFEST_OK')


# LOS24 / PixelUI QPR2 have a private getter instead of the setter used above.
getter_sources={
'com/android/systemui/statusbar/NotificationShadeDepthController.java':"""package com.android.systemui.statusbar;public class NotificationShadeDepthController {
 public com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor wallpaperInteractor=new com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor();
 public boolean wallpaperSupportsAmbientMode=true;public float prevDozeAmount=.8f;
 private float getNewWakeBlurRadius(float radius){return radius;}private void updateWakeBlurRadius(float radius){}
}""",
'org/aliveclean/AospDozeGetterTest.java':"""package org.aliveclean;
import de.robv.android.xposed.*;import java.lang.reflect.*;import java.util.*;import com.android.systemui.statusbar.*;
public class AospDozeGetterTest {
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("getter "+checks);}
 static Method radius;static NotificationShadeDepthController depth=new NotificationShadeDepthController();
 static Object value(Throwable error)throws Throwable {
  XC_MethodHook.MethodHookParam p=XposedBridge.before(radius,depth,25f);XposedBridge.finish(p,25f,error);
  check(p.hasThrowable()==(error!=null));return p.getResult();
 }
 public static void main(String[] args)throws Throwable {
  AospSystemUi.Access access=new AospSystemUi.Access();List<String> logs=new ArrayList<>();
  AospDozeBlur.install(AospDozeGetterTest.class.getClassLoader(),access,logs::add);
  check(XposedBridge.hooks.size()==1);check(logs.get(0).endsWith("installed"));
  radius=NotificationShadeDepthController.class.getDeclaredMethod("getNewWakeBlurRadius",float.class);
  check(value(null).equals(0f));access.own=false;check(value(null).equals(25f));
  access.ambientOwn=true;check(value(null).equals(0f));access.ambientOwn=false;access.own=true;
  depth.prevDozeAmount=0;check(value(null).equals(25f));depth.prevDozeAmount=.8f;
  depth.wallpaperSupportsAmbientMode=false;check(value(null).equals(25f));depth.wallpaperSupportsAmbientMode=true;
  check(value(new Error("native")).equals(25f));
  XposedBridge.hooks.clear();XposedBridge.calls=0;XposedBridge.failHook=1;
  AospDozeBlur.install(AospDozeGetterTest.class.getClassLoader(),access,logs::add);check(XposedBridge.hooks.isEmpty());
  XposedBridge.failHook=-1;XposedBridge.allowDeopt=false;
  AospDozeBlur.install(AospDozeGetterTest.class.getClassLoader(),access,logs::add);check(XposedBridge.hooks.isEmpty());
  System.out.println("LOS24_QPR2_DOZE_GETTER_OK checks="+checks);
 }
}"""}
getter_paths=[]
for name,source in getter_sources.items():
 p=OUT/'getter-src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');getter_paths.append(p)
subprocess.run([str(JDK/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-cp',str(classes),'-d',str(classes),*map(str,getter_paths)],check=True)
subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.AospDozeGetterTest'],check=True)
