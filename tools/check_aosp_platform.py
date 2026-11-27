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
 static Field field(Class<?> c,String n,Class<?> type)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);if(f.getType()!=type)throw new NoSuchFieldException(n);return f;}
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
sources=[]
for name,text in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');sources.append(p)
for name in ['AppliedWallpaper','AospAmbientAccess','AospDozeBlur','AospVisualContent']:sources.append(ROOT/'app/java/org/aliveclean'/(name+'.java'))
classes=OUT/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(JDK/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,sources)],check=True)
subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.AospBindingTest'],check=True)

for test in ['AospDozeBlurTest','AospVisualContentTest']:
 subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.'+test],check=True)
