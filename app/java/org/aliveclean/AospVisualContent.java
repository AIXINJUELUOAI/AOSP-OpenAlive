// SPDX-License-Identifier: Apache-2.0
// Adapted from NativeComplements 163e5c9; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import de.robv.android.xposed.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Bounded drawing suppression; native clock animation, layout, progress and alpha stay intact. */
public final class AospVisualContent {
    private AospVisualContent() {}
    private static final long FADE_MS=300;

    /** Run the returned refresh after Host readiness/selection/cancellation changes, including when no frame is scheduled. */
    public static Runnable install(ClassLoader loader,Supplier<String> visual,
            BooleanSupplier fade,BooleanSupplier wakeContent,Predicate<View> sameRoot,Consumer<String> log) {
        Content content=new Content(visual,fade,wakeContent,sameRoot,log);
        try{
            Class<?> root=type(loader,"com.android.systemui.keyguard.ui.view.KeyguardRootView");
            if(!ViewGroup.class.isAssignableFrom(root))throw new NoSuchFieldException("keyguard root view type");
            content.keyguardRoot=root;
        }catch(ReflectiveOperationException|LinkageError unavailable){content.log("ALIVE_EXIT_GROUP_UNAVAILABLE "+unavailable.getClass().getSimpleName());}
        try {
            Class<?> clock=type(loader,"com.android.keyguard.ClockEventController");
            Class<?> controller=type(loader,"com.android.systemui.plugins.keyguard.ui.clocks.ClockController");
            Class<?> face=type(loader,"com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController");
            Field preview=field(clock,"isPreview",boolean.class),currentClock=field(clock,"clock",controller);
            Method small=method(controller,"getSmallClock"),large=method(controller,"getLargeClock"),view=method(face,"getView");
            Probe captureClock=(owner,args)->{
                Object ownerClock=currentClock.get(owner);
                if(preview.getBoolean(owner)||ownerClock==null)return;
                View smallView=(View)view.invoke(small.invoke(ownerClock)),largeView=(View)view.invoke(large.invoke(ownerClock));
                if(!content.eligible(smallView)&&!content.eligible(largeView))return;
                content.clockOwner=new WeakReference<>(owner);
                content.capture(0,smallView);content.capture(1,largeView);
            };
            content.after(clockDoze(clock),(owner,args)->captureClock.inspect(args.length==2?args[0]:owner,args));
            content.after(method(clock,"setClock",controller),(owner,args)->{
                if(content.clockOwner.get()==owner)content.clearClock();
                captureClock.inspect(owner,args);
            });
            Class<?> notifications=type(loader,"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutController");
            Field stack=field(notifications,"mView",type(loader,"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"));
            content.after(method(notifications,"updateAlpha"),(owner,args)->{
                View child=(View)stack.get(owner);
                if(content.eligible(child))content.capture(2,child);
            });

            content.add(method(ViewGroup.class,"drawChild",Canvas.class,View.class,long.class),new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    Canvas canvas=null;int saved=-1;
                    if(content.enabled&&Looper.myLooper()==Looper.getMainLooper())try{
                        View child=(View)p.args[1];ViewGroup parent=(ViewGroup)p.thisObject;
                        boolean group=content.group(child,parent);
                        if(group||content.matches(child,parent)){
                            content.refresh();boolean eligible=content.eligible(child);
                            if(eligible&&(!group&&content.clipping||content.wakeHidden&&(group||content.clock(child)))){canvas=(Canvas)p.args[0];saved=canvas.save();canvas.clipRect(0,0,0,0);}
                            else if(eligible&&!group){int alpha=content.fadeAlpha(parent);if(alpha<255){canvas=(Canvas)p.args[0];saved=canvas.saveLayerAlpha(0,0,parent.getWidth(),parent.getHeight(),alpha);}}
                        }
                        if(saved>=0)p.setObjectExtra("openalive.content.canvas",saved);
                    }catch(Throwable failure){if(saved>=0)try{canvas.restoreToCount(saved);}catch(Throwable ignored){}content.fail(failure);}
                }
                protected void afterHookedMethod(MethodHookParam p){
                    Object saved=p.getObjectExtra("openalive.content.canvas");
                    if(saved!=null)try{((Canvas)p.args[0]).restoreToCount((Integer)saved);}catch(Throwable failure){content.fail(failure);}
                }
            });
            content.enabled=true;content.log("ALIVE_CONTENT_READY bounded clock and sleep exact children");
        }catch(Throwable failure){content.fail(failure);}
        return ()->{
            if(Looper.myLooper()!=Looper.getMainLooper()){content.main.post(content::safeRefresh);return;}
            content.safeRefresh();
        };
    }

    private interface Probe {void inspect(Object owner,Object[] args)throws Throwable;}
    private static final class Content {
        final Handler main=new Handler(Looper.getMainLooper());
        final Supplier<String> visual;
        final BooleanSupplier fade,wakeContent;
        final Predicate<View> sameRoot;
        final Consumer<String> logger;
        long fadeStart,fadeEnd;
        final List<XC_MethodHook.Unhook> hooks=new ArrayList<>();
        final List<WeakReference<View>> targets=new ArrayList<>();
        WeakReference<Object> clockOwner=new WeakReference<>(null);
        Class<?> keyguardRoot;
        WeakReference<View> exitGroup=new WeakReference<>(null);
        volatile boolean enabled;
        String current;
        boolean clipping,wakeHidden;
        Content(Supplier<String> visual,BooleanSupplier fade,BooleanSupplier wakeContent,Predicate<View> sameRoot,Consumer<String> log){
            this.visual=visual;this.fade=fade;this.wakeContent=wakeContent;this.sameRoot=sameRoot;this.logger=log;
            for(int i=0;i<3;i++)targets.add(new WeakReference<>(null));
        }
        void add(Method method,XC_MethodHook hook)throws Throwable {
            AospAmbientAccess.deoptimize(method);hooks.add(AospAmbientAccess.hook(method,hook));
        }
        void after(Method method,Probe probe)throws Throwable {
            add(method,new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable()||!enabled||Looper.myLooper()!=Looper.getMainLooper())return;
                try{probe.inspect(p.thisObject,p.args);safeRefresh();}catch(Throwable failure){fail(failure);}
            }});
        }
        boolean eligible(View child){
            return child!=null&&child.isAttachedToWindow()&&child.getDisplay()!=null
                    &&child.getDisplay().getDisplayId()==Display.DEFAULT_DISPLAY&&sameRoot.test(child);
        }
        boolean baseParent(View child)throws ReflectiveOperationException {
            if(!(child.getParent() instanceof ViewGroup))return false;ViewGroup parent=(ViewGroup)child.getParent();
            for(Class<?> owner=parent.getClass();owner!=null;owner=owner.getSuperclass())try {
                owner.getDeclaredMethod("drawChild",Canvas.class,View.class,long.class);
                return owner==ViewGroup.class; // An unknown override may bypass base; leave this target completely native.
            }catch(NoSuchMethodException ignored){}
            return false;
        }
        void capture(int index,View child)throws ReflectiveOperationException {
            View old=targets.get(index).get();
            View candidate=eligible(child)&&baseParent(child)?child:null;
            if(old==candidate)return;
            invalidate(old);targets.set(index,new WeakReference<>(candidate));invalidate(candidate);
        }
        void clearClock(){for(int i=0;i<2;i++){invalidate(targets.get(i).get());targets.set(i,new WeakReference<>(null));}}
        boolean matches(View child,ViewGroup parent)throws ReflectiveOperationException {
            for(WeakReference<View> target:targets)if(target.get()==child)return child.getParent()==parent&&baseParent(child);
            return false;
        }
        boolean group(View child,ViewGroup parent)throws ReflectiveOperationException {
            if(keyguardRoot==null||!keyguardRoot.isInstance(child)||child.getParent()!=parent||!eligible(child)||!baseParent(child))return false;
            View old=exitGroup.get();
            if(old!=child){invalidate(old);exitGroup=new WeakReference<>(child);invalidate(child);log("ALIVE_EXIT_GROUP_CAPTURED");}
            return true;
        }
        boolean clock(View child){return targets.get(0).get()==child||targets.get(1).get()==child;}
        void refresh(){
            boolean nextClock=enabled&&wakeContent.getAsBoolean();
            if(wakeHidden!=nextClock){
                wakeHidden=nextClock;
                // Re-record the native clock/parent display lists, even when sleep clipping is unchanged.
                for(int i=0;i<2;i++)invalidate(targets.get(i).get());
                invalidate(exitGroup.get());
                log("ALIVE_WAKE_CONTENT hidden="+wakeHidden+" group="+(exitGroup.get()!=null));
            }
            String ready=enabled?visual.get():null;
            boolean next=ready!=null;
            if(!next&&!fade.getAsBoolean()&&fadeEnd!=0){
                fadeStart=fadeEnd=0;for(WeakReference<View> target:targets)invalidate(target.get());
            }
            if(next==clipping&&java.util.Objects.equals(current,ready))return;
            String previous=current;current=ready;
            // Sleep release fades back in; wake content clipping is independent of this sleep fade.
            long now=SystemClock.uptimeMillis();
            if(clipping&&!next&&fade.getAsBoolean()){fadeStart=now;fadeEnd=now+FADE_MS;}else{fadeStart=fadeEnd=0;}
            clipping=next;
            for(WeakReference<View> target:targets)invalidate(target.get());
            log("ALIVE_CONTENT clip="+clipping+" ep="+(ready==null?previous:ready));
        }
        void safeRefresh(){try{refresh();}catch(Throwable failure){fail(failure);}}
        int fadeAlpha(ViewGroup parent){
            long now=SystemClock.uptimeMillis();
            if(fadeEnd==0||now>=fadeEnd){fadeStart=fadeEnd=0;return 255;}
            parent.postInvalidateOnAnimation();
            return Math.max(0,Math.min(255,(int)(255*(now-fadeStart)/FADE_MS)));
        }
        void fail(Throwable failure){
            enabled=false;clipping=wakeHidden=false;fadeStart=fadeEnd=0;
            for(XC_MethodHook.Unhook hook:hooks)try{hook.unhook();}catch(Throwable ignored){}
            hooks.clear();for(WeakReference<View> target:targets)invalidate(target.get());invalidate(exitGroup.get());
            log("ALIVE_CONTENT_UNAVAILABLE "+failure.getClass().getSimpleName());
        }
        void invalidate(View child){
            if(child==null)return;
            try{
                child.invalidate();
                if(child.getParent() instanceof View)((View)child.getParent()).invalidate();
            }catch(Throwable ignored){/* Failure cleanup cannot escape into native drawing or Host cancellation. */}
        }
        void log(String message){try{logger.accept(message);}catch(Throwable ignored){}}
    }
    private static Class<?> type(ClassLoader loader,String name)throws ClassNotFoundException{return Class.forName(name,false,loader);}
    private static Field field(Class<?> owner,String name,Class<?> expected)throws ReflectiveOperationException {
        Field field=owner.getDeclaredField(name);if(field.getType()!=expected)throw new NoSuchFieldException(name);
        field.setAccessible(true);return field;
    }
    private static Method method(Class<?> owner,String name,Class<?>...args)throws ReflectiveOperationException {
        Method method=owner.getDeclaredMethod(name,args);method.setAccessible(true);return method;
    }
    /**
     * Clock doze entry: the static R8 bridge {@code access$handleDoze(controller,amount)} on older
     * SystemUI, or QPR2's instance {@code handleDoze(amount)} once the bridge is inlined away.
     * Two arguments therefore mean (controller, amount); one means receiver + amount.
     */
    static Method clockDoze(Class<?> clock)throws ReflectiveOperationException {
        Method doze;
        try{doze=method(clock,"access$handleDoze",clock,float.class);}
        catch(NoSuchMethodException inlined){doze=method(clock,"handleDoze",float.class);}
        boolean bridge=doze.getParameterCount()==2;
        if(java.lang.reflect.Modifier.isStatic(doze.getModifiers())!=bridge||doze.getReturnType()!=void.class)
            throw new NoSuchMethodException("ClockEventController handleDoze shape");
        return doze;
    }
}
