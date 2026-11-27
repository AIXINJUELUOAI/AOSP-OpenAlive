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
sources=[]
for name,text in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');sources.append(p)
for name in ['AppliedWallpaper','AospAmbientAccess']:sources.append(ROOT/'app/java/org/aliveclean'/(name+'.java'))
classes=OUT/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(JDK/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,sources)],check=True)
subprocess.run([str(JDK/('java'+EXE)),'-cp',str(classes),'org.aliveclean.AospBindingTest'],check=True)
