// SPDX-License-Identifier: Apache-2.0
// Adapted from NativeComplements 163e5c9; see assets/licenses/nativecomplements.
package org.aliveclean;

import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** Suppress only the selected wallpaper's native doze blur contribution. */
final class AospDozeBlur {
    static void install(ClassLoader loader,AospSystemUi.Access access,Consumer<String> log){
        List<XC_MethodHook.Unhook> hooks=new ArrayList<>();final boolean[] enabled={false};
        try{
            Class<?> depth=AospSystemUi.type(loader,"com.android.systemui.statusbar.NotificationShadeDepthController");
            Class<?> interactor=AospSystemUi.type(loader,"com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor");
            Field wallpapers=AospSystemUi.field(depth,"wallpaperInteractor",interactor);
            Field repository=AospSystemUi.repositoryField(loader,interactor,"wallpaperRepository");
            Field ambient=AospSystemUi.field(depth,"wallpaperSupportsAmbientMode",boolean.class),amount=AospSystemUi.field(depth,"prevDozeAmount",float.class);
            Method setter;
            try{setter=depth.getDeclaredMethod("setWakeAndUnlockBlurRadius",float.class);}catch(NoSuchMethodException lineage){setter=null;}
            if(setter==null){
                Method getter=depth.getDeclaredMethod("getNewWakeBlurRadius",float.class);
                if(getter.getReturnType()!=float.class)throw new NoSuchMethodException("doze blur ABI");
                AospAmbientAccess.deoptimize(getter);
                try{AospAmbientAccess.deoptimize(depth.getDeclaredMethod("updateWakeBlurRadius",float.class));}catch(NoSuchMethodException ignored){}
                hooks.add(AospAmbientAccess.hook(getter,new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam p){
                    if(p.hasThrowable()||!enabled[0])return;
                    try{if(ambient.getBoolean(p.thisObject)&&amount.getFloat(p.thisObject)>0&&access.ambientToken(repository.get(wallpapers.get(p.thisObject)))!=null)p.setResult(0f);}catch(Exception ignored){}
                }}));
            }else{
                if(setter.getReturnType()!=void.class)throw new NoSuchMethodException("doze blur setter ABI");
                Class<?> callback=nestedDoze(loader,depth),collector=nestedEmit(loader,depth);
                Field callbackOwner=AospSystemUi.field(callback,"this$0",depth),collectorOwner=AospSystemUi.field(collector,"this$0",depth);
                Field id=AospSleepHandoff.optionalField(collector,"$r8$classId",int.class);
                Method doze=callback.getDeclaredMethod("onDozeAmountChanged",float.class,float.class);
                Method emit=collector.getDeclaredMethod("emit",Object.class,AospSystemUi.type(loader,"kotlin.coroutines.Continuation"));
                final ThreadLocal<Object> producing=new ThreadLocal<>();
                for(Method m:new Method[]{doze,emit,setter})AospAmbientAccess.deoptimize(m);
                hooks.add(AospAmbientAccess.hook(doze,scope(producing,callbackOwner,null)));
                hooks.add(AospAmbientAccess.hook(emit,scope(producing,collectorOwner,id)));
                hooks.add(AospAmbientAccess.hook(setter,new XC_MethodHook(){protected void beforeHookedMethod(MethodHookParam p){
                    if(!enabled[0]||producing.get()!=p.thisObject)return;
                    try{if(ambient.getBoolean(p.thisObject)&&amount.getFloat(p.thisObject)>0&&access.ambientToken(repository.get(wallpapers.get(p.thisObject)))!=null){p.setObjectExtra("radius",p.args[0]);p.args[0]=0f;}}catch(Exception ignored){}
                }protected void afterHookedMethod(MethodHookParam p){Object old=p.getObjectExtra("radius");if(old!=null)p.args[0]=old;}}));
            }
            enabled[0]=true;log.accept("OpenAlive AOSP doze blur installed");
        }catch(Throwable failure){enabled[0]=false;for(XC_MethodHook.Unhook h:hooks)h.unhook();log.accept("OpenAlive AOSP doze blur unavailable: "+failure);}
    }
    private static XC_MethodHook scope(ThreadLocal<Object> local,Field owner,Field id){return new XC_MethodHook(){
        protected void beforeHookedMethod(MethodHookParam p){p.setObjectExtra("previous",local.get());try{if(id==null||id.getInt(p.thisObject)==1)local.set(owner.get(p.thisObject));else local.remove();}catch(Exception unknown){local.remove();}}
        protected void afterHookedMethod(MethodHookParam p){Object previous=p.getObjectExtra("previous");if(previous==null)local.remove();else local.set(previous);}
    };}
    private static Class<?> nestedDoze(ClassLoader loader,Class<?> owner)throws ReflectiveOperationException {
        // PixelOS retains this Kotlin property name; anonymous numeric names are the fallback.
        try{Class<?> c=AospSystemUi.type(loader,owner.getName()+"$statusBarStateCallback$1");c.getDeclaredMethod("onDozeAmountChanged",float.class,float.class);return c;}catch(ClassNotFoundException|NoSuchMethodException ignored){}
        for(int i=1;i<=64;i++)try{Class<?> c=AospSystemUi.type(loader,owner.getName()+"$"+i);c.getDeclaredMethod("onDozeAmountChanged",float.class,float.class);return c;}catch(ClassNotFoundException|NoSuchMethodException ignored){}
        throw new ClassNotFoundException("doze callback");
    }
    private static Class<?> nestedEmit(ClassLoader loader,Class<?> owner)throws ReflectiveOperationException {
        Class<?> continuation=AospSystemUi.type(loader,"kotlin.coroutines.Continuation");
        for(int i=1;i<=64;i++){
            String prefix=owner.getName()+"$"+i;
            try{Class<?> c=AospSystemUi.type(loader,prefix);if(c.getDeclaredMethod("emit",Object.class,continuation).getReturnType()==Object.class)return c;}catch(ClassNotFoundException|NoSuchMethodException ignored){}
            // R8 may remove the enclosing $2 class while retaining its $2$1 collector.
            for(int j=1;j<=16;j++)try{Class<?> n=AospSystemUi.type(loader,prefix+"$"+j);if(n.getDeclaredMethod("emit",Object.class,continuation).getReturnType()==Object.class)return n;}catch(ClassNotFoundException|NoSuchMethodException ignored){}
        }
        throw new ClassNotFoundException("ambient collector");
    }
}
