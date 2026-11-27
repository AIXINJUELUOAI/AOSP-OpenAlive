// SPDX-License-Identifier: Apache-2.0
// Adapted from NativeComplements 163e5c9; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.Context;
import de.robv.android.xposed.*;
import java.lang.reflect.*;

/** Project the selected user's own ambient wallpaper through the host's Flow implementation. */
final class AospSystemUi {
    static void install(ClassLoader loader){
        AospColorDelivery.install(loader,XposedBridge::log);
        try{
            final Access access=new Access(loader);
            AospClockTracker.install(loader,access::clockEligible,XposedBridge::log);
            AospAmbientAccess.deoptimize(access.constructor);
            AospAmbientAccess.hook(access.constructor,new XC_MethodHook(){
                @Override protected void afterHookedMethod(MethodHookParam call){
                    if(call.hasThrowable())return;
                    try{access.project(call.thisObject,call.args[3],(Context)call.args[5]);AospColorDelivery.connect((Context)call.args[5],XposedBridge::log);}
                    catch(Throwable failure){XposedBridge.log("OpenAlive AOSP projection: "+failure.getClass().getSimpleName());}
                }
            });
            AospDozeBlur.install(loader,access,XposedBridge::log);
            AospSleepHandoff.install(loader,access,XposedBridge::log);
            XposedBridge.log("OpenAlive AOSP ambient repository installed");
        }catch(Throwable failure){XposedBridge.log("OpenAlive AOSP ambient repository unavailable: "+failure.getClass().getSimpleName());}
    }
    static final class MatchToken {
        final Object user,lock,home;final int uid,wallpaperId,lockId;
        MatchToken(Object u,Object l,Object h,int id,int w,int k){user=u;lock=l;home=h;uid=id;wallpaperId=w;lockId=k;}
        boolean same(MatchToken t){return t!=null&&user==t.user&&lock==t.lock&&home==t.home&&uid==t.uid&&wallpaperId==t.wallpaperId&&lockId==t.lockId;}
    }
    static final class Access implements AospSleepHandoff.Selection {
        volatile Runnable changed=()->{};
        final java.util.Map<Object,Gate> gates=new java.util.WeakHashMap<>();
        static final class Gate {final Object selected,lock,home;volatile MatchToken match,clockMatch;Gate(Object s,Object l,Object h){selected=s;lock=l;home=h;}}
        public void changes(Runnable listener){changed=listener;}
        boolean clockEligible(){
            synchronized(gates){for(Gate g:gates.values())try{
                MatchToken m=g.clockMatch;
                if(m!=null&&m.uid/100000==android.os.Process.myUid()/100000&&current.invoke(g.selected)==m.user&&status.get(m.user)==complete&&(!lockIsState||current.invoke(g.lock)==m.lock)&&current.invoke(g.home)==m.home)return true;
            }catch(Exception ignored){}}
            return false;
        }
        Object ambientToken(Object repository){
            try{Gate g;synchronized(gates){g=gates.get(repository);}if(g==null)return null;MatchToken m=g.clockMatch;
                return m!=null&&m.uid/100000==android.os.Process.myUid()/100000&&current.invoke(g.selected)==m.user&&status.get(m.user)==complete&&(!lockIsState||current.invoke(g.lock)==m.lock)&&current.invoke(g.home)==m.home?m:null;
            }catch(Exception unknown){return null;}
        }
        public int uid(Object repository){MatchToken token=(MatchToken)token(repository);return token==null?-1:token.uid;}
        public Object token(Object repository){try{Gate g;synchronized(gates){g=gates.get(repository);}if(g==null)return null;MatchToken m=g.match;return m!=null&&current.invoke(g.selected)==m.user&&status.get(m.user)==complete&&(!lockIsState||current.invoke(g.lock)==m.lock)&&current.invoke(g.home)==m.home?m:null;}catch(Exception e){return null;}}

        final Constructor<?> constructor;
        final Class<?> flow,function;
        final Field ambient,lockInfo,homeInfo,settings,manager,background,selected,userInfo,userId,status;
        final Object complete;
        final Method combine,flowOn,current,getSetting,getInfo,getId,supports;
        final boolean lockIsState;
        final int settingMode; // 0: (default,user,name), 1: (default,name,user), 2: (name,default,user)
        int setting(Object secure,int user,String name)throws ReflectiveOperationException {
            if(settingMode==2)return (Integer)getSetting.invoke(secure,name,0,user);
            if(settingMode==1)return (Integer)getSetting.invoke(secure,0,name,user);
            return (Integer)getSetting.invoke(secure,0,user,name);
        }
        Access(ClassLoader loader)throws ReflectiveOperationException {
            Class<?> repository=type(loader,"com.android.systemui.wallpapers.data.repository.WallpaperRepositoryImpl");
            flow=type(loader,"kotlinx.coroutines.flow.Flow");
            function=type(loader,"kotlin.jvm.functions.Function5");
            Class<?> scope=type(loader,"kotlinx.coroutines.CoroutineScope"),dispatcher=type(loader,"kotlinx.coroutines.CoroutineDispatcher");
            Class<?> users=type(loader,"com.android.systemui.user.data.repository.UserRepository");
            Class<?> secure=type(loader,"com.android.systemui.util.settings.SecureSettings");
            Class<?> dispatcherType=type(loader,"com.android.systemui.broadcast.BroadcastDispatcher");
            Class<?> configImpl=null;
            try{configImpl=type(loader,"com.android.systemui.common.ui.domain.interactor.ConfigurationInteractorImpl");}
            catch(ClassNotFoundException ignored){}
            // LineageOS 24.0 declares the constructor argument as the ConfigurationInteractor
            // interface; PixelOS narrows it to ConfigurationInteractorImpl. Both are source-verified.
            Constructor<?> found=null;
            if(configImpl!=null)try{
                found=repository.getDeclaredConstructor(scope,dispatcher,dispatcherType,users,
                    WallpaperManager.class,android.content.Context.class,secure,configImpl);
            }catch(NoSuchMethodException narrower){}
            if(found==null)try{
                Class<?> config=type(loader,"com.android.systemui.common.ui.domain.interactor.ConfigurationInteractor");
                found=repository.getDeclaredConstructor(scope,dispatcher,dispatcherType,users,
                    WallpaperManager.class,android.content.Context.class,secure,config);
            }catch(NoSuchMethodException interfaceShape){
                if(configImpl==null)throw interfaceShape;
                throw new NoSuchMethodException("WallpaperRepositoryImpl constructor");
            }
            constructor=found;
            constructor.setAccessible(true);
            ambient=field(repository,"wallpaperSupportsAmbientMode",flow);
            Class<?> state=type(loader,"kotlinx.coroutines.flow.StateFlow");
            // QPR2 keeps the lock StateFlow local to the constructor; its WALLPAPER_CHANGED stream then
            // re-runs the projection, and the transform re-reads the lock wallpaper id/info itself.
            Field lockState;
            try{lockState=repository.getDeclaredField("lockscreenWallpaperInfo");}catch(NoSuchFieldException absent){lockState=null;}
            lockIsState=lockState!=null;
            lockInfo=lockIsState?assignable(repository,"lockscreenWallpaperInfo",state):assignable(repository,"wallpaperChanged",flow);
            homeInfo=assignable(repository,"wallpaperInfo",state);
            settings=field(repository,"secureSettings",secure);manager=field(repository,"wallpaperManager",WallpaperManager.class);
            background=field(repository,"bgDispatcher",dispatcher);
            selected=assignable(type(loader,"com.android.systemui.user.data.repository.UserRepositoryImpl"),"selectedUser",state);
            Class<?> model=type(loader,"com.android.systemui.user.data.model.SelectedUserModel");
            Class<?> info=type(loader,"android.content.pm.UserInfo"),selection=type(loader,"com.android.systemui.user.data.model.SelectionStatus");
            userInfo=field(model,"userInfo",info);userId=field(info,"id",int.class);status=field(model,"selectionStatus",selection);
            complete=selection.getDeclaredField("SELECTION_COMPLETE").get(null);
            current=state.getMethod("getValue");
            // R8 may keep the kotlinx facade (FlowKt) or only its file parts (FlowKt__ZipKt/__ContextKt).
            Class<?> context=type(loader,"kotlin.coroutines.CoroutineContext");
            Method combined;
            try{combined=type(loader,"kotlinx.coroutines.flow.FlowKt").getDeclaredMethod("combine",flow,flow,flow,flow,function);}
            catch(ClassNotFoundException|NoSuchMethodException facade){combined=type(loader,"kotlinx.coroutines.flow.FlowKt__ZipKt").getDeclaredMethod("combine",flow,flow,flow,flow,function);}
            combine=combined;
            Method context2;
            try{context2=type(loader,"kotlinx.coroutines.flow.FlowKt").getDeclaredMethod("flowOn",flow,context);}
            catch(ClassNotFoundException|NoSuchMethodException facade){context2=type(loader,"kotlinx.coroutines.flow.FlowKt__ContextKt").getDeclaredMethod("flowOn",flow,context);}
            flowOn=context2;
            Class<?> proxy=type(loader,"com.android.systemui.util.settings.UserSettingsProxy");
            Method setting;int mode;
            try{setting=proxy.getMethod("getIntForUser",int.class,int.class,String.class);mode=0;}
            catch(NoSuchMethodException older){
                try{setting=proxy.getMethod("getIntForUser",int.class,String.class,int.class);mode=1;}
                catch(NoSuchMethodException lineage){setting=proxy.getMethod("getIntForUser",String.class,int.class,int.class);mode=2;}
            }
            getSetting=setting;settingMode=mode;
            getInfo=WallpaperManager.class.getDeclaredMethod("getWallpaperInfo",int.class,int.class);
            getId=WallpaperManager.class.getDeclaredMethod("getWallpaperIdForUser",int.class,int.class);
            supports=WallpaperInfo.class.getDeclaredMethod("supportsAmbientMode");
            for(Method method:new Method[]{combine,flowOn,current,getSetting,getInfo,getId,supports})method.setAccessible(true);
            if(getSetting.getReturnType()!=int.class||getId.getReturnType()!=int.class||getInfo.getReturnType()!=WallpaperInfo.class
                    ||supports.getReturnType()!=boolean.class||!flow.isAssignableFrom(combine.getReturnType())||flowOn.getReturnType()!=flow
                    ||!function.isInterface())throw new NoSuchMethodException("ambient projection ABI");
        }
        void project(Object repository,Object userRepository,Context context)throws ReflectiveOperationException {
            final Object original=ambient.get(repository),selection=selected.get(userRepository);
            final Object secure=settings.get(repository),wallpaper=manager.get(repository);
            final Object lock=lockInfo.get(repository),home=homeInfo.get(repository);
            final Gate gate=new Gate(selection,lock,home);synchronized(gates){gates.put(repository,gate);}
            Object transform=Proxy.newProxyInstance(function.getClassLoader(),new Class<?>[]{function},(proxy,method,args)->{
                if(method.getName().equals("invoke")&&args!=null&&args.length==5){
                    Object nativeValue=args[0];gate.match=null;gate.clockMatch=null;
                    try{
                        Object model=args[3];
                        if(model==null||current.invoke(selection)!=model||status.get(model)!=complete)return nativeValue;
                        int user=userId.getInt(userInfo.get(model));
                        if(user<0||setting(secure,user,"doze_always_on")!=1)return nativeValue;
                        int lockId=(Integer)getId.invoke(wallpaper,WallpaperManager.FLAG_LOCK,user);
                        int which=WallpaperManager.FLAG_LOCK,actualId=lockId;
                        WallpaperInfo actual=(WallpaperInfo)getInfo.invoke(wallpaper,which,user);
                        if(actual==null&&lockId<0){
                            which=WallpaperManager.FLAG_SYSTEM;actualId=(Integer)getId.invoke(wallpaper,which,user);
                            actual=(WallpaperInfo)getInfo.invoke(wallpaper,which,user);
                        }
                        boolean own=actualId>0&&AppliedWallpaper.ambient(actual,(Boolean)supports.invoke(actual))
                            &&(Integer)getId.invoke(wallpaper,which,user)==actualId
                            &&(Integer)getId.invoke(wallpaper,WallpaperManager.FLAG_LOCK,user)==lockId
                            &&setting(secure,user,"doze_always_on")==1
                            &&current.invoke(selection)==model&&status.get(model)==complete
                            &&(!lockIsState||current.invoke(lock)==args[1])&&current.invoke(home)==args[2];
                        if(own){
                            android.content.pm.ApplicationInfo app=(android.content.pm.ApplicationInfo)android.content.pm.PackageManager.class.getMethod("getApplicationInfoAsUser",String.class,int.class,int.class).invoke(context.getPackageManager(),"org.aliveclean",0,user);
                            gate.clockMatch=new MatchToken(model,args[1],args[2],app.uid,actualId,lockId);
                            if("org.aliveclean.CleanWallpaper".equals(actual.getServiceName()))gate.match=gate.clockMatch;
                        }
                        return own?Boolean.TRUE:nativeValue;
                    }catch(Exception unknown){return nativeValue;}finally{changed.run();}
                }
                if(method.getName().equals("equals"))return proxy==args[0];
                if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);
                if(method.getName().equals("toString"))return "OpenAlive ambient projection";
                throw new UnsupportedOperationException(method.getName());
            });
            Object combined=combine.invoke(null,original,lock,home,selection,transform);
            Object projection=flowOn.invoke(null,combined,background.get(repository));
            if(!flow.isInstance(projection))throw new IllegalStateException("host Flow required");
            ambient.set(repository,projection);
        }
    }
    static Field repositoryField(ClassLoader loader,Class<?> owner,String name)throws ReflectiveOperationException {
        Class<?> impl=type(loader,"com.android.systemui.wallpapers.data.repository.WallpaperRepositoryImpl");Field f=owner.getDeclaredField(name);
        if(f.getType()!=impl){Class<?> contract=type(loader,"com.android.systemui.wallpapers.data.repository.WallpaperRepository");if(f.getType()!=contract||!contract.isAssignableFrom(impl))throw new NoSuchFieldException(name);}f.setAccessible(true);return f;
    }
    static Class<?> type(ClassLoader loader,String name)throws ClassNotFoundException{return Class.forName(name,false,loader);}
    static Field field(Class<?> owner,String name,Class<?> expected)throws ReflectiveOperationException {
        Field value=owner.getDeclaredField(name);value.setAccessible(true);
        if(value.getType()!=expected)throw new NoSuchFieldException(owner.getName()+"."+name);
        return value;
    }
    /** Declared as a concrete or interface Flow type that must implement the expected host interface. */
    private static Field assignable(Class<?> owner,String name,Class<?> expected)throws ReflectiveOperationException {
        Field value=owner.getDeclaredField(name);value.setAccessible(true);
        if(!expected.isAssignableFrom(value.getType()))throw new NoSuchFieldException(owner.getName()+"."+name);
        return value;
    }
}
