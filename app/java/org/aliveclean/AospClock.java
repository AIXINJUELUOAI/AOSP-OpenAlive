package org.aliveclean;

import android.app.KeyguardManager;
import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import de.robv.android.xposed.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;

/** Reuse the reference AOD face inside the existing native window; awake clocks stay native. */
final class AospClock {
    static void install(ClassLoader loader,AospSystemUi.Access access,Consumer<String> log){
        List<XC_MethodHook.Unhook> hooks=new ArrayList<>();
        final Host host=new Host(access,log);
        try{
            Class<?> owner=AospSystemUi.type(loader,"com.android.keyguard.ClockEventController");
            Class<?> controller=AospSystemUi.type(loader,"com.android.systemui.plugins.keyguard.ui.clocks.ClockController");
            Class<?> face=AospSystemUi.type(loader,"com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController");
            Field preview=AospSystemUi.field(owner,"isPreview",boolean.class),clock=AospSystemUi.field(owner,"clock",controller);
            Method small=controller.getDeclaredMethod("getSmallClock"),large=controller.getDeclaredMethod("getLargeClock"),view=face.getDeclaredMethod("getView");
            Method doze;
            try{doze=owner.getDeclaredMethod("access$handleDoze",owner,float.class);}catch(NoSuchMethodException inlined){doze=owner.getDeclaredMethod("handleDoze",float.class);}
            final boolean bridge=doze.getParameterCount()==2;
            if(Modifier.isStatic(doze.getModifiers())!=bridge||doze.getReturnType()!=void.class)throw new NoSuchMethodException("clock doze ABI");
            final Method dozeMethod=doze;
            for(Method m:new Method[]{small,large,view,doze})m.setAccessible(true);
            XC_MethodHook capture=new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable())return;
                try{
                    Object instance=dozeMethod.equals(p.method)&&bridge?p.args[0]:p.thisObject;
                    if(preview.getBoolean(instance))return;Object current=clock.get(instance);
                    if(current==null){host.clear();return;}
                    View a=(View)view.invoke(small.invoke(current)),b=(View)view.invoke(large.invoke(current));
                    if(a==null||b==null||a.getRootView()!=b.getRootView()||!(a.getRootView() instanceof ViewGroup))return;
                    if(dozeMethod.equals(p.method))host.amount=((Number)p.args[bridge?1:0]).floatValue();
                    host.bind((ViewGroup)a.getRootView(),a,b);host.refresh();
                }catch(Exception unknown){host.clear();log.accept("OpenAlive AOSP clock capture: "+unknown.getClass().getSimpleName());}
            }};
            Method set=owner.getDeclaredMethod("setClock",controller);
            AospAmbientAccess.deoptimize(doze);AospAmbientAccess.deoptimize(set);
            hooks.add(AospAmbientAccess.hook(doze,capture));hooks.add(AospAmbientAccess.hook(set,capture));
            access.changes(()->host.main.post(host::refresh));
            log.accept("OpenAlive AOSP clock installed");
        }catch(Throwable failure){host.clear();for(XC_MethodHook.Unhook hook:hooks)hook.unhook();log.accept("OpenAlive AOSP clock unavailable: "+failure);}
    }
    private static final class Host {
        final Handler main=new Handler(Looper.getMainLooper());final AospSystemUi.Access access;final Consumer<String> log;
        final AodClockHost face=new AodClockHost();WeakReference<ViewGroup> root=new WeakReference<>(null);
        View small,large;float amount;Context observed;DisplayManager displays;
        Host(AospSystemUi.Access a,Consumer<String> l){access=a;log=l;}
        final ViewTreeObserver.OnPreDrawListener predraw=()->{refresh();return true;};
        final View.OnAttachStateChangeListener attachment=new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){clear();}};
        final DisplayManager.DisplayListener display=new DisplayManager.DisplayListener(){public void onDisplayAdded(int id){}public void onDisplayRemoved(int id){if(id==0)clear();}public void onDisplayChanged(int id){if(id==0)refresh();}};
        final BroadcastReceiver events=new BroadcastReceiver(){public void onReceive(Context c,Intent i){refresh();}};
        final android.database.ContentObserver setting=new android.database.ContentObserver(main){public void onChange(boolean self){refresh();}};
        void bind(ViewGroup value,View a,View b){
            if(value.getDisplay()==null||value.getDisplay().getDisplayId()!=0||!value.isAttachedToWindow())return;
            if(root.get()!=value){
                clear();root=new WeakReference<>(value);observed=value.getContext();
                try{
                    displays=observed.getSystemService(DisplayManager.class);displays.registerDisplayListener(display,main);
                    IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_WALLPAPER_CHANGED);f.addAction("android.intent.action.USER_SWITCHED");
                    observed.registerReceiver(events,f,Context.RECEIVER_EXPORTED);
                    observed.getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor("doze_always_on"),false,setting);
                    value.getViewTreeObserver().addOnPreDrawListener(predraw);value.addOnAttachStateChangeListener(attachment);
                }catch(RuntimeException failure){clear();throw failure;}
            }
            small=a;large=b;
        }
        void refresh(){
            if(Looper.myLooper()!=Looper.getMainLooper()){main.post(this::refresh);return;}
            ViewGroup value=root.get();boolean own=false;
            try{
                if(value!=null&&value.isAttachedToWindow()&&small!=null&&large!=null&&value.getDisplay()!=null&&value.getDisplay().getDisplayId()==0){
                    int state=value.getDisplay().getState();Context c=value.getContext();
                    own=amount>0&&!c.getSystemService(PowerManager.class).isInteractive()&&c.getSystemService(KeyguardManager.class).isKeyguardLocked()
                        &&(state==Display.STATE_ON||state==Display.STATE_DOZE||state==Display.STATE_DOZE_SUSPEND)
                        &&android.provider.Settings.Secure.getInt(c.getContentResolver(),"doze_always_on",-1)==1&&access.selectedForCurrentUser();
                }
                if(own){if(!face.same(value,small,large)||!face.ownsClock())face.show(value,small,large);face.tick(System.currentTimeMillis());}
                else if(face.shown())face.hide();
            }catch(RuntimeException failure){face.hide();log.accept("OpenAlive AOSP clock restored: "+failure.getClass().getSimpleName());}
        }
        void clear(){
            face.hide();ViewGroup old=root.get();root.clear();small=large=null;
            if(old!=null){if(old.getViewTreeObserver().isAlive())old.getViewTreeObserver().removeOnPreDrawListener(predraw);old.removeOnAttachStateChangeListener(attachment);}
            if(displays!=null){displays.unregisterDisplayListener(display);displays=null;}
            if(observed!=null){try{observed.unregisterReceiver(events);}catch(IllegalArgumentException ignored){}observed.getContentResolver().unregisterContentObserver(setting);observed=null;}
        }
    }
}
