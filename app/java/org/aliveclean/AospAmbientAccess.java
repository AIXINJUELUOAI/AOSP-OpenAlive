// SPDX-License-Identifier: Apache-2.0
// Adapted from NativeComplements 163e5c9; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.content.ComponentName;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.List;

/** A single bind-local metadata exception, restricted to exact OpenAlive components. */
final class AospAmbientAccess {
    static final class Scope {
        final ComponentName component;final int user;boolean consumed;
        Scope(ComponentName component,int user){this.component=component;this.user=user;}
        boolean consume(ComponentName info){
            if(consumed||user<0||!AppliedWallpaper.supported(component)||!component.equals(info))return false;
            consumed=true;return true;
        }
    }
    static void deoptimize(Member caller)throws ReflectiveOperationException {
        Method method=XposedBridge.class.getDeclaredMethod("deoptimizeMethod",Member.class);
        Object result=method.invoke(null,caller);
        if(Boolean.FALSE.equals(result))throw new IllegalStateException("caller deoptimization failed");
    }
    static XC_MethodHook.Unhook hook(Member member,XC_MethodHook callback){
        XC_MethodHook.Unhook handle=XposedBridge.hookMethod(member,callback);
        if(handle==null)throw new IllegalStateException("hook installation failed");
        return handle;
    }
    static void install(ClassLoader loader){
        final ThreadLocal<Scope> scope=new ThreadLocal<>();
        final List<XC_MethodHook.Unhook> handles=new ArrayList<>();
        try{
            Class<?> service=Class.forName("com.android.server.wallpaper.WallpaperManagerService",false,loader);
            Class<?> description=Class.forName("android.app.wallpaper.WallpaperDescription",false,loader);
            Class<?> data=Class.forName("com.android.server.wallpaper.WallpaperData",false,loader);
            Class<?> callback=Class.forName("android.os.IRemoteCallback",false,loader);
            final Method bind=service.getDeclaredMethod("bindWallpaperDescriptionLocked",description,boolean.class,boolean.class,data,callback);
            final Method component=description.getDeclaredMethod("getComponent");
            final Method ambient=android.app.WallpaperInfo.class.getDeclaredMethod("supportsAmbientMode");
            final Field user=data.getDeclaredField("userId");
            if(bind.getReturnType()!=boolean.class||ambient.getReturnType()!=boolean.class
                ||component.getReturnType()!=ComponentName.class||user.getType()!=int.class)throw new NoSuchMethodException("ambient bind ABI");
            component.setAccessible(true);user.setAccessible(true);
            deoptimize(bind);
            handles.add(hook(ambient,new XC_MethodHook(){
                @Override protected void afterHookedMethod(MethodHookParam call){
                    Scope current=scope.get();
                    if(!call.hasThrowable()&&Boolean.TRUE.equals(call.getResult())&&current!=null
                        &&current.consume(((android.app.WallpaperInfo)call.thisObject).getComponent()))call.setResult(false);
                }
            }));
            handles.add(hook(bind,new XC_MethodHook(){
                @Override protected void beforeHookedMethod(MethodHookParam call){
                    call.setObjectExtra("openalive.previousBind",scope.get());
                    Scope next=new Scope(null,-1);
                    try{next=new Scope((ComponentName)component.invoke(call.args[0]),user.getInt(call.args[3]));}catch(Exception ignored){}
                    scope.set(next);
                }
                @Override protected void afterHookedMethod(MethodHookParam call){
                    Scope previous=(Scope)call.getObjectExtra("openalive.previousBind");
                    if(previous==null)scope.remove();else scope.set(previous);
                }
            }));
            XposedBridge.log("OpenAlive AOSP ambient binding installed");
        }catch(Throwable failure){
            for(int i=handles.size()-1;i>=0;i--)try{handles.get(i).unhook();}catch(Throwable ignored){}
            XposedBridge.log("OpenAlive AOSP ambient binding unavailable: "+failure.getClass().getSimpleName());
        }
    }
}
