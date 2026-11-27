// SPDX-License-Identifier: Apache-2.0
// Adapted from NativeComplements 163e5c9; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.content.Context;
import android.content.ComponentCallbacks;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.provider.Settings;
import android.graphics.Canvas;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Consumer;

/** One native sleep episode; no authentication, power, input or global scrim state is replaced. */
public final class AospSleepHandoff {
    public static final String ACTION_PREPARE="org.aliveclean.aosp.PREPARE_SLEEP";
    public static final String ACTION_CANCEL="org.aliveclean.aosp.CANCEL_SLEEP";
    public static final String ACTION_PREPARE_WAKE="org.aliveclean.aosp.PREPARE_WAKE";
    public static final int REPLY_CODE=IBinder.FIRST_CALL_TRANSACTION;
    private static final String DESCRIPTOR="org.aliveclean.aosp.SleepReply";
    private static final long MAX_MS=7800,WAKE_MS=2500;
    /** Upper bound for hiding clock/notifications; Alive's collapse endpoint normally releases earlier. */
    private static final long CONTENT_MS=2000,CONTENT_AFTER_READY_MS=250;
    private AospSleepHandoff() {}

    public static final class Request {
        public final long expires;
        public final String token;
        public final boolean waking;
        private final IBinder reply;
        private final int display;
        private Request(long expires,String token,IBinder reply,int display,boolean waking){this.expires=expires;this.token=token;this.reply=reply;this.display=display;this.waking=waking;}
        public boolean expired(){return SystemClock.uptimeMillis()>=expires;}
        /** Call only after this visible Engine's valid Surface has successfully swapped its sleep frame. */
        public void ready(){send(1);}
        /** Only after this episode's real endpoint buffer has swapped successfully. */
        public void finished(){send(2);}
        public void cancel(){send(0);}
        private void send(int state){
            if(expired()||!reply.isBinderAlive())return;
            Parcel data=Parcel.obtain();
            try{data.writeInterfaceToken(DESCRIPTOR);data.writeString(token);data.writeInt(display);data.writeInt(state);
                reply.transact(REPLY_CODE,data,null,IBinder.FLAG_ONEWAY);
            }catch(RemoteException|RuntimeException ignored){}finally{data.recycle();}
        }
    }
    public static Request parse(String action,Bundle extras,int displayId){
        boolean waking=ACTION_PREPARE_WAKE.equals(action);
        if((!ACTION_PREPARE.equals(action)&&!waking)||extras==null||displayId!=Display.DEFAULT_DISPLAY)return null;
        try{
            long expires=extras.getLong("expires"),now=SystemClock.uptimeMillis();
            String token=extras.getString("token");IBinder reply=extras.getBinder("reply");
            return expires>now&&expires-now<=(waking?WAKE_MS:MAX_MS)&&token!=null&&token.length()==36&&reply!=null
                ?new Request(expires,token,reply,displayId,waking):null;
        }catch(RuntimeException unknown){return null;}
    }

    interface Selection {
        Object token(Object repository);
        int uid(Object repository);
        void changes(Runnable listener);
    }
    static void install(ClassLoader loader,Selection selection,Consumer<String> log){
        List<XC_MethodHook.Unhook> hooks=new ArrayList<>(); Host host=null;
        try{
            host=new Host(loader,selection,log);final Host h=host;
            for(Method method:new Method[]{h.layout,h.draw,h.sleep,h.wake,h.sleepAnimations,h.startAnimation,h.shouldPlay})AospAmbientAccess.deoptimize(method);
            hooks.add(AospAmbientAccess.hook(h.layout,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){try{h.captureWindow(p.thisObject);h.beforeLayout(p.thisObject);}catch(Exception e){h.cancel("layout-failed");}}
                protected void afterHookedMethod(MethodHookParam p){h.afterLayout(p.thisObject);h.contentRefresh.run();}
            }));
            hooks.add(AospAmbientAccess.hook(h.draw,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){
                    try{
                        View view=(View)p.thisObject;if(h.sameRoot(view))h.scrim=new WeakReference<>(view);
                        boolean clip=h.enabled&&h.ready&&h.visualSafe()&&h.sameRoot(view);
                        if(clip&&h.waking&&h.contentDone&&h.revealAmount.getFloat(view)>=1f)clip=false;
                        if(clip){Canvas c=(Canvas)p.args[0];p.setObjectExtra("openalive.canvas",c.save());c.clipRect(0,0,0,0);h.visual=true;}
                    }catch(Exception e){h.cancel("draw-unknown");}
                }
                protected void afterHookedMethod(MethodHookParam p){Object saved=p.getObjectExtra("openalive.canvas");if(saved!=null)((Canvas)p.args[0]).restoreToCount((Integer)saved);}
            }));
            hooks.add(AospAmbientAccess.hook(h.sleep,new XC_MethodHook(){protected void beforeHookedMethod(MethodHookParam p){if(Looper.myLooper()==Looper.getMainLooper())h.begin();else h.main.post(h::begin);}}));
            hooks.add(AospAmbientAccess.hook(h.wake,new XC_MethodHook(){protected void beforeHookedMethod(MethodHookParam p){if(Looper.myLooper()==Looper.getMainLooper())h.wakingUp();else h.main.post(h::wakingUp);}}));
            hooks.add(AospAmbientAccess.hook(h.sleepAnimations,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){if(Looper.myLooper()!=Looper.getMainLooper())return;h.begin();p.setObjectExtra("scope",h.sleepScope.get());p.setObjectExtra("scoped",true);h.sleepScope.set(p.thisObject);}
                protected void afterHookedMethod(MethodHookParam p){if(p.getObjectExtra("scoped")==null)return;Object old=p.getObjectExtra("scope");if(old==null)h.sleepScope.remove();else h.sleepScope.set(old);}
            }));
            hooks.add(AospAmbientAccess.hook(h.startAnimation,new XC_MethodHook(){
                protected void beforeHookedMethod(MethodHookParam p){p.setObjectExtra("scope",h.admissionScope.get());try{if(h.sleepScope.get()!=null&&h.admissionSafe(p.thisObject))h.admissionScope.set(p.thisObject);else h.admissionScope.remove();}catch(Exception e){h.admissionScope.remove();}}
                protected void afterHookedMethod(MethodHookParam p){Object old=p.getObjectExtra("scope");if(old==null)h.admissionScope.remove();else h.admissionScope.set(old);}
            }));
            hooks.add(AospAmbientAccess.hook(h.shouldPlay,new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam p){
                if(p.hasThrowable()||!Boolean.TRUE.equals(p.getResult())||h.admissionScope.get()!=p.thisObject)return;
                try{if(h.admissionSafe(p.thisObject))p.setResult(false);}catch(Exception ignored){}
            }}));
            h.enabled=true;selection.changes(()->h.main.post(h::selectionChanged));
            log.accept("OPENALIVE_HANDOFF_READY native window and first-swap scoped");
            // The original authentication/ripple animator still runs; only its decorative draw is
            // clipped while our selected wallpaper owns a real, acknowledged transition frame.
            try{
                Method ripple=type(loader,"com.android.systemui.biometrics.AuthRippleView").getDeclaredMethod("onDraw",Canvas.class);
                AospAmbientAccess.deoptimize(ripple);
                hooks.add(AospAmbientAccess.hook(ripple,new XC_MethodHook(){
                    protected void beforeHookedMethod(MethodHookParam p){
                        try{View view=(View)p.thisObject;if(h.enabled&&h.ready&&h.rippleSafe()&&h.sameRoot(view)){
                            Canvas canvas=(Canvas)p.args[0];p.setObjectExtra("openalive.ripple.canvas",canvas.save());canvas.clipRect(0,0,0,0);
                        }}catch(Exception ignored){}
                    }
                    protected void afterHookedMethod(MethodHookParam p){Object saved=p.getObjectExtra("openalive.ripple.canvas");if(saved!=null)((Canvas)p.args[0]).restoreToCount((Integer)saved);}
                }));
                log.accept("OPENALIVE_HANDOFF_RIPPLE_READY");
            }catch(Throwable failure){log.accept("OPENALIVE_HANDOFF_RIPPLE_UNAVAILABLE "+failure);}
            h.contentRefresh=AospVisualContent.install(loader,h::contentEpisode,h::contentFade,h::wakeContentHidden,h::traceRoot,log);
        }catch(Throwable failure){if(host!=null){host.enabled=false;host.cancel("install-failed");}for(XC_MethodHook.Unhook hook:hooks)try{hook.unhook();}catch(Throwable ignored){}log.accept("OPENALIVE_HANDOFF_UNAVAILABLE "+failure);}
    }

    private static final class Host {
        final Handler main=new Handler(Looper.getMainLooper());
        final Selection selection;final Consumer<String> log;
        final Field root,params,state,keyguard,showing,occluded,going,fading,bouncer,depth,wallpapers,repository;
        final Field stateShowing,stateOccluded,stateBouncer,stateGoing,stateExpanded;
        volatile Field depthOwner,dynamicDepthOwner;
        volatile Class<?> dynamicDepthType;
        Class<?> blur;
        final Method layout,apply,draw,sleep,wake,sleepAnimations,startAnimation,shouldPlay,lazyGet;
        final Field nativeWindow,nativeScrim,nativePlaying,nativeAnimator,nativeDecision,animations,revealAmount;
        final ThreadLocal<Object> sleepScope=new ThreadLocal<>(),admissionScope=new ThreadLocal<>();
        WeakReference<Object> window=new WeakReference<>(null);
        WeakReference<View> scrim=new WeakReference<>(null);
        boolean enabled,active,ready,visual,restoring,sleepSignalled,wakeSignalled,resent,waking,contentDone,contentLatched,inherited;
        long contentUntil,wakeContentUntil;
        AospSystemUi.MatchToken wakeContentIdentity;
        WeakReference<View> wakeContentRoot=new WeakReference<>(null);
        final Runnable wakeContentRelease=this::clearWakeContent;
        final Runnable contentRelease=()->this.contentRefresh.run();
        Runnable contentRefresh=()->{};
        IBinder response;
        DisplayManager displays;
        Context observedContext;
        final ContentObserver settingObserver=new ContentObserver(main){
            @Override public void onChange(boolean selfChange){cancel("AOD-setting");}
        };
        final BroadcastReceiver changes=new BroadcastReceiver(){
            public void onReceive(Context context,Intent intent){
                if(Intent.ACTION_WALLPAPER_CHANGED.equals(intent.getAction())||"android.intent.action.USER_SWITCHED".equals(intent.getAction()))cancel("wallpaper-user");
            }
        };
        final ComponentCallbacks configuration=new ComponentCallbacks(){
            public void onConfigurationChanged(Configuration value){checkDisplay();}
            public void onLowMemory(){}
        };
        int rotation,width,height;
        final AospRotationHandoff rotationHandoff=new AospRotationHandoff();
        boolean rotationWaiting;
        final Runnable rotationRetry=this::retryRotation;
        void retryRotation(){
            if(!active||!rotationWaiting)return;
            try{if(visualSafe()){
                rotationWaiting=false;log.accept("ALIVE_HANDOFF_ROTATION_RESUME ep="+episode());refresh();
            }else if(!waitForRotation())cancel("rotation-state");}
            catch(ReflectiveOperationException|RuntimeException unknown){cancel("rotation-unknown");}
        }
        boolean waitForRotation()throws ReflectiveOperationException {
            View value=view();Display d=value==null?null:value.getDisplay();
            if(d!=null&&d.getDisplayId()==0){int next=d.getRotation();rotationHandoff.changed(rotation,next,SystemClock.uptimeMillis());rotation=next;}
            if(!rotationHandoff.canWait(SystemClock.uptimeMillis(),waking,safe(false,false,true)))return false;
            if(!rotationWaiting)log.accept("ALIVE_HANDOFF_ROTATION_WAIT ep="+episode());
            rotationWaiting=true;main.removeCallbacks(rotationRetry);main.postDelayed(rotationRetry,16);return true;
        }
        final DisplayManager.DisplayListener displayListener=new DisplayManager.DisplayListener(){
            public void onDisplayAdded(int id){}
            public void onDisplayRemoved(int id){if(id==Display.DEFAULT_DISPLAY)cancel("display-removed");}
            public void onDisplayChanged(int id){
                if(id!=Display.DEFAULT_DISPLAY||!active)return;
                try{
                    View value=view();Display display=value==null?null:value.getDisplay();
                    if(display==null||(display.getState()!=Display.STATE_ON&&display.getState()!=Display.STATE_DOZE))cancel("display-config");
                    else checkDisplay();
                }catch(RuntimeException|ReflectiveOperationException unknown){cancel("display-unknown");}
            }
        };
        void checkDisplay(){
            if(!active)return;
            try{View value=view();Display d=value==null?null:value.getDisplay();
                if(d==null||d.getDisplayId()!=0||!PortraitGeometry.sameDisplay(width,height,value.getWidth(),value.getHeight())){cancel("display-size");return;}
                if(waking&&!AospRotationHandoff.wakeStable(rotation,width,height,d.getRotation(),value.getWidth(),value.getHeight())){cancel("wake-display-config");return;}
                rotationHandoff.changed(rotation,d.getRotation(),SystemClock.uptimeMillis());rotation=d.getRotation();width=value.getWidth();height=value.getHeight();
            }catch(ReflectiveOperationException|RuntimeException unknown){cancel("display-unknown");}
        }
        boolean layoutPending;int layoutOriginal;
        int clipEdges;boolean clipKnown,lastClip;
        volatile String traceId;
        String episode(){return traceId==null?"none":traceId;}
        String traceEpisode(){
            // Host visual callbacks are main-thread only; no cross-thread reflection or settings polling.
            if(Looper.myLooper()!=Looper.getMainLooper()||!enabled||!active||nonce==null||SystemClock.uptimeMillis()>=expires)return null;
            try{
                Object owner=window.get();View value=view();
                if(owner==null||value==null||!value.isAttachedToWindow()||value.getDisplay()==null
                        ||value.getDisplay().getDisplayId()!=Display.DEFAULT_DISPLAY)return null;
                Object token=selection.token(repo(owner));
                return identity instanceof AospSystemUi.MatchToken&&token instanceof AospSystemUi.MatchToken&&((AospSystemUi.MatchToken)identity).same((AospSystemUi.MatchToken)token)?episode():null;
            }catch(ReflectiveOperationException|RuntimeException unknown){return null;}
        }
        boolean traceRoot(View value){
            try{return value!=null&&sameRoot(value);}catch(IllegalAccessException|RuntimeException unknown){return false;}
        }
        void traceClip(View value,boolean clip){
            try{
                if(clipEdges>=8||traceEpisode()==null||!traceRoot(value)||clipKnown&&clip==lastClip)return;
                clipKnown=true;lastClip=clip;clipEdges++;
                log.accept("ALIVE_TRACE ep="+episode()+" clip="+clip+" ready="+ready+" visual="+visual);
            }catch(RuntimeException ignored){/* Diagnostics never alter the draw path. */}
        }
        volatile String nonce;
        long expires;Object identity;int uid;
        final Runnable timeout=()->cancel("timeout");
        final View.OnAttachStateChangeListener attached=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){}
            public void onViewDetachedFromWindow(View view){cancel("detach");}
        };
        Host(ClassLoader loader,Selection selection,Consumer<String> log)throws ReflectiveOperationException {
            this.selection=selection;this.log=log;
            Class<?> owner=type(loader,"com.android.systemui.shade.NotificationShadeWindowControllerImpl");
            Class<?> windowState=type(loader,"com.android.systemui.shade.NotificationShadeWindowState");
            // LineageOS 24.0 declares ViewGroup; PixelOS narrows the field to WindowRootView.
            root=assignable(owner,"mWindowRootView",View.class);
            params=field(owner,"mLpChanged",WindowManager.LayoutParams.class);
            state=field(owner,"mCurrentState",windowState);
            keyguard=field(owner,"mKeyguardStateController",type(loader,"com.android.systemui.statusbar.policy.KeyguardStateController"));
            Class<?> keyguardImpl=type(loader,"com.android.systemui.statusbar.policy.KeyguardStateControllerImpl");
            showing=field(keyguardImpl,"mShowing",boolean.class);occluded=field(keyguardImpl,"mOccluded",boolean.class);
            going=field(keyguardImpl,"mKeyguardGoingAway",boolean.class);fading=field(keyguardImpl,"mKeyguardFadingAway",boolean.class);
            // QPR2 removed the field; the window-state bouncerShowing check below remains authoritative.
            bouncer=optionalField(keyguardImpl,"mPrimaryBouncerShowing",boolean.class);
            stateShowing=field(windowState,"keyguardShowing",boolean.class);
            stateExpanded=optionalField(windowState,"shadeOrQsExpanded",boolean.class);stateOccluded=field(windowState,"keyguardOccluded",boolean.class);
            stateBouncer=field(windowState,"bouncerShowing",boolean.class);stateGoing=field(windowState,"keyguardGoingAway",boolean.class);
            blur=type(loader,"com.android.systemui.statusbar.NotificationShadeDepthController");
            // AOSP/LineageOS declares Consumer; some PixelOS builds narrow it to a lambda class.
            depth=assignable(owner,"mScrimsVisibilityListener",java.util.function.Consumer.class);
            Class<?> interactor=type(loader,"com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor");
            wallpapers=field(blur,"wallpaperInteractor",interactor);
            // LineageOS 24.0 declares the interface type; PixelOS narrows it to the implementation.
            repository=AospSystemUi.repositoryField(loader,interactor,"wallpaperRepository");
            layout=owner.getDeclaredMethod("applyWindowLayoutParams");apply=owner.getDeclaredMethod("apply",windowState);
            draw=type(loader,"com.android.systemui.statusbar.LightRevealScrim").getDeclaredMethod("onDraw",Canvas.class);
            revealAmount=field(draw.getDeclaringClass(),"revealAmount",float.class);
            // Anonymous-class numbering differs between PixelOS and LineageOS/R8 builds.
            // Discover the IKeyguardService.Stub implementation by its two verified methods.
            Class<?> service=null;
            for(int index=1;index<=32&&service==null;index++){
                try{
                    Class<?> candidate=type(loader,"com.android.systemui.keyguard.KeyguardService$"+index);
                    Method going=candidate.getDeclaredMethod("onStartedGoingToSleep",int.class);
                    Method waking=candidate.getDeclaredMethod("onStartedWakingUp",int.class,boolean.class);
                    if(going.getReturnType()==void.class&&waking.getReturnType()==void.class)service=candidate;
                }catch(ClassNotFoundException|NoSuchMethodException absent){}
            }
            if(service==null)throw new NoSuchMethodException("KeyguardService binder methods");
            sleep=service.getDeclaredMethod("onStartedGoingToSleep",int.class);wake=service.getDeclaredMethod("onStartedWakingUp",int.class,boolean.class);
            Class<?> controller=type(loader,"com.android.systemui.statusbar.phone.ScreenOffAnimationController");
            Class<?> unlocked=type(loader,"com.android.systemui.statusbar.phone.UnlockedScreenOffAnimationController");
            sleepAnimations=controller.getDeclaredMethod("onStartedGoingToSleep");
            animations=field(controller,"animations",java.util.List.class);
            startAnimation=unlocked.getDeclaredMethod("startAnimation");shouldPlay=unlocked.getDeclaredMethod("shouldPlayUnlockedScreenOffAnimation");
            // QPR2 drives the shade through an interactor; then the reveal scrim's root identity binds the window.
            nativeWindow=optionalField(unlocked,"notifShadeWindowControllerLazy",type(loader,"dagger.Lazy"));
            nativeScrim=field(unlocked,"lightRevealScrim",draw.getDeclaringClass());
            nativePlaying=field(unlocked,"lightRevealAnimationPlaying",boolean.class);
            nativeAnimator=field(unlocked,"lightRevealAnimator",android.animation.ValueAnimator.class);
            nativeDecision=field(unlocked,"decidedToAnimateGoingToSleep",Boolean.class);
            lazyGet=nativeWindow==null?null:nativeWindow.getType().getDeclaredMethod("get");if(lazyGet!=null)lazyGet.setAccessible(true);
            for(Method method:new Method[]{layout,apply,draw,sleep,wake,sleepAnimations}){method.setAccessible(true);if(method.getReturnType()!=void.class)throw new NoSuchMethodException("handoff ABI");}
            for(Method method:new Method[]{startAnimation,shouldPlay}){method.setAccessible(true);if(method.getReturnType()!=boolean.class)throw new NoSuchMethodException("admission ABI");}
            // DepthAnimation listener is exact to this native window; no global singleton guessed from a different display.
            // The field may be Consumer (LineageOS) or a narrowed lambda class (PixelOS). Resolve the
            // captured controller from the actual instance class at capture time.
            try{depthOwner=field(depth.getType(),"this$0",blur);}
            catch(ReflectiveOperationException interfaceShape){depthOwner=null;}
        }
        Object repo(Object owner)throws ReflectiveOperationException {
            Object listener=depth.get(owner);if(listener==null)return null;
            Field ownerField=depthOwner;
            if(ownerField==null){
                Class<?> type=listener.getClass();
                if(type!=dynamicDepthType){
                    dynamicDepthType=type;
                    try{dynamicDepthOwner=field(type,"this$0",blur);}
                    catch(ReflectiveOperationException unknown){dynamicDepthOwner=null;}
                }
                ownerField=dynamicDepthOwner;
            }
            if(ownerField==null)return null;
            Object ownerBlur=ownerField.get(listener);
            return ownerBlur==null?null:repository.get(wallpapers.get(ownerBlur));
        }
        void captureWindow(Object owner)throws IllegalAccessException {
            View candidate=(View)root.get(owner);
            if(candidate!=null&&candidate.getDisplay()!=null&&candidate.getDisplay().getDisplayId()==Display.DEFAULT_DISPLAY)
                window=new WeakReference<>(owner);
        }
        View view()throws IllegalAccessException {Object owner=window.get();return owner==null?null:(View)root.get(owner);}
        boolean sameRoot(View candidate)throws IllegalAccessException {
            View rootView=view();return rootView!=null&&candidate.isAttachedToWindow()&&candidate.getRootView()==rootView.getRootView();
        }
        boolean admissionSafe(Object animation)throws ReflectiveOperationException {
            if(Looper.myLooper()!=Looper.getMainLooper()||!enabled||!active||SystemClock.uptimeMillis()>=expires)return false;
            Object owner=window.get(),controller=sleepScope.get();View value=view();
            if(owner==null||controller==null||value==null||!value.isAttachedToWindow()||value.getDisplay()==null
                    ||value.getDisplay().getDisplayId()!=Display.DEFAULT_DISPLAY||value.getDisplay().getState()!=Display.STATE_ON)return false;
            if(!((List<?>)animations.get(controller)).contains(animation)||nativeWindow!=null&&lazyGet.invoke(nativeWindow.get(animation))!=owner)return false;
            View reveal=(View)nativeScrim.get(animation);if(reveal==null||!sameRoot(reveal))return false;
            if(nativePlaying.getBoolean(animation)||((android.animation.ValueAnimator)nativeAnimator.get(animation)).isStarted()
                    ||nativeDecision.get(animation)!=null)return false;
            PowerManager power=value.getContext().getSystemService(PowerManager.class);
            if(power==null||power.isInteractive())return false;
            Object token=selection.token(repo(owner));
            if(!(identity instanceof AospSystemUi.MatchToken)||!(token instanceof AospSystemUi.MatchToken)||!((AospSystemUi.MatchToken)identity).same((AospSystemUi.MatchToken)token))return false;
            Object guard=keyguard.get(owner),snapshot=state.get(owner);
            return !occluded.getBoolean(guard)&&!going.getBoolean(guard)&&!fading.getBoolean(guard)&&!(bouncer!=null&&bouncer.getBoolean(guard))
                &&!stateOccluded.getBoolean(snapshot)&&!stateBouncer.getBoolean(snapshot)&&!stateGoing.getBoolean(snapshot);
        }
        String contentEpisode(){
            // Clock/notifications are withheld only for the collapse itself, bounded by CONTENT_MS.
            // Once admitted, a transient state read cannot flash them back for a frame mid-episode.
            if(!active||waking||contentDone||SystemClock.uptimeMillis()>=contentUntil)return null;
            if(contentLatched)return episode();
            try{if(safe(false,false)){contentLatched=true;return episode();}}
            catch(ReflectiveOperationException|RuntimeException unknown){/* native */}
            return null;
        }
        /** Sleep content fades back in; outgoing wake content uses its own bounded draw guard. */
        boolean contentFade(){return active&&!waking;}
        boolean wakeOnKeyguard(Object owner)throws ReflectiveOperationException {
            Object guard=keyguard.get(owner),snapshot=state.get(owner);
            return showing.getBoolean(guard)&&stateShowing.getBoolean(snapshot)
                &&!going.getBoolean(guard)&&!fading.getBoolean(guard)&&!stateGoing.getBoolean(snapshot);
        }
        boolean leavingKeyguard(Object owner)throws ReflectiveOperationException {
            Object guard=keyguard.get(owner),snapshot=state.get(owner);
            return going.getBoolean(guard)||fading.getBoolean(guard)||stateGoing.getBoolean(snapshot);
        }
        // Only AuthRippleView may retain decorative clipping through authenticated keyguard exit.
        // Window/reveal ownership still ends immediately; native clock layout is never changed.
        boolean rippleSafe()throws ReflectiveOperationException {return waking?safe(true,false,false,true):visualSafe();}
        boolean visualSafe()throws ReflectiveOperationException {return safe(waking,false);}
        boolean safe()throws ReflectiveOperationException {return !waking&&safe(false);}
        boolean safe(boolean awake)throws ReflectiveOperationException {return safe(awake,!awake);}
        boolean safe(boolean awake,boolean requireShowing)throws ReflectiveOperationException {return safe(awake,requireShowing,false);}
        boolean safe(boolean awake,boolean requireShowing,boolean allowOcclusionWait)throws ReflectiveOperationException {
            return safe(awake,requireShowing,allowOcclusionWait,false);
        }
        boolean safe(boolean awake,boolean requireShowing,boolean allowOcclusionWait,boolean decoration)throws ReflectiveOperationException {
            if(Looper.myLooper()!=Looper.getMainLooper())return false;
            Object owner=window.get();View view=view();
            if(!enabled||!active||SystemClock.uptimeMillis()>=expires||owner==null||view==null||!view.isAttachedToWindow())return false;
            Display display=view.getDisplay();
            if(display==null||display.getDisplayId()!=Display.DEFAULT_DISPLAY||(display.getState()!=Display.STATE_ON&&display.getState()!=Display.STATE_DOZE))return false;
            // Check at draw time too; display callbacks can arrive after the first rotated UI frame.
            if(awake&&(!AospRotationHandoff.wakeStable(rotation,width,height,display.getRotation(),view.getWidth(),view.getHeight())||!decoration&&!wakeOnKeyguard(owner)))return false;
            PowerManager power=view.getContext().getSystemService(PowerManager.class);
            if(power==null||power.isInteractive()!=awake||awake&&display.getState()!=Display.STATE_ON)return false;
            Object now=selection.token(repo(owner));
            if(!(identity instanceof AospSystemUi.MatchToken)||!(now instanceof AospSystemUi.MatchToken)||!((AospSystemUi.MatchToken)identity).same((AospSystemUi.MatchToken)now))return false;
            Object guard=keyguard.get(owner),snapshot=state.get(owner);
            if((!allowOcclusionWait&&(occluded.getBoolean(guard)||stateOccluded.getBoolean(snapshot)))||bouncer!=null&&bouncer.getBoolean(guard)||stateBouncer.getBoolean(snapshot))return false;
            // Wake clips only a decorative reveal, never keyguard/input. Actual authenticated going/fading remains native.
            if(!awake&&(going.getBoolean(guard)||fading.getBoolean(guard)||stateGoing.getBoolean(snapshot)))return false;
            return !requireShowing||showing.getBoolean(guard)&&stateShowing.getBoolean(snapshot);
        }
        void armWakeContent(){
            clearWakeContent();
            try{
                Object owner=window.get();View value=view();Object token=owner==null?null:selection.token(repo(owner));
                if(!enabled||value==null||!value.isAttachedToWindow()||value.getDisplay()==null
                        ||value.getDisplay().getDisplayId()!=Display.DEFAULT_DISPLAY||!(token instanceof AospSystemUi.MatchToken))return;
                AospSystemUi.MatchToken match=(AospSystemUi.MatchToken)token;
                if(match.uid<0||match.uid/100000!=android.os.Process.myUid()/100000)return;
                wakeContentIdentity=match;wakeContentRoot=new WeakReference<>(value.getRootView());
                wakeContentUntil=SystemClock.uptimeMillis()+WAKE_MS;main.postDelayed(wakeContentRelease,WAKE_MS);
            }catch(ReflectiveOperationException|RuntimeException unknown){wakeContentUntil=0;}
        }
        void clearWakeContent(){
            main.removeCallbacks(wakeContentRelease);wakeContentUntil=0;wakeContentIdentity=null;wakeContentRoot.clear();contentRefresh.run();
        }
        boolean wakeContentHidden(){
            if(Looper.myLooper()!=Looper.getMainLooper()||!enabled||wakeContentIdentity==null||SystemClock.uptimeMillis()>=wakeContentUntil)return false;
            try{
                Object owner=window.get();View value=view();Display d=value==null?null:value.getDisplay();
                if(owner==null||value==null||!value.isAttachedToWindow()||value.getRootView()!=wakeContentRoot.get()
                        ||d==null||d.getDisplayId()!=Display.DEFAULT_DISPLAY||d.getState()!=Display.STATE_ON)return false;
                PowerManager power=value.getContext().getSystemService(PowerManager.class);
                if(power==null||!power.isInteractive())return false;
                Object token=selection.token(repo(owner));
                if(!(token instanceof AospSystemUi.MatchToken)||!wakeContentIdentity.same((AospSystemUi.MatchToken)token))return false;
                Object guard=keyguard.get(owner),snapshot=state.get(owner);
                if(bouncer!=null&&bouncer.getBoolean(guard)||stateBouncer.getBoolean(snapshot))return false;
                // The shared notification container can also serve an unlocked notification shade.
                if(!stateShowing.getBoolean(snapshot)&&(stateExpanded==null||stateExpanded.getBoolean(snapshot)))return false;
                // Only the verified outgoing keyguard content is withheld. Rotation ends window takeover,
                // but must not expose AOD/status content over the resumed application.
                return leavingKeyguard(owner)||!showing.getBoolean(guard)||!stateShowing.getBoolean(snapshot);
            }catch(ReflectiveOperationException|RuntimeException unknown){return false;}
        }
        void wakingUp(){
            if(wakeSignalled)return;
            armWakeContent();
            // Alive's AMBIENT frame is already on screen: keep the black reveal scrim withheld from the
            // first wake frame instead of letting the native circle reveal run until a new wake swap.
            boolean inherit=active&&!waking&&ready&&visual;
            wakeSignalled=true;cancel("wake");sleepSignalled=false;begin(true);
            if(inherit&&active&&waking&&!ready){
                ready=true;inherited=true;refresh();log.accept("ALIVE_HANDOFF_WAKE_INHERIT ep="+episode());
            }
        }
        void begin(){
            if(!enabled||sleepSignalled)return;
            clearWakeContent();
            wakeSignalled=false;
            if(active)cancel("new-sleep");
            sleepSignalled=true;begin(false);
        }
        void begin(boolean awake){
            if(!enabled||active)return;
            try{
                Object owner=window.get();View view=view();if(owner==null||view==null||view.getDisplay()==null||view.getDisplay().getDisplayId()!=0)return;
                if(awake&&!wakeOnKeyguard(owner)&&!leavingKeyguard(owner))return;
                Object repo=repo(owner);Object token=selection.token(repo);int expected=selection.uid(repo);
                if(token==null||expected<0||expected/100000!=android.os.Process.myUid()/100000)return;
                identity=token;uid=expected;nonce=UUID.randomUUID().toString();expires=SystemClock.uptimeMillis()+(awake?WAKE_MS:MAX_MS);active=true;ready=false;resent=false;waking=awake;contentDone=false;
                contentLatched=false;contentUntil=awake?0:SystemClock.uptimeMillis()+CONTENT_MS;
                main.removeCallbacks(contentRelease);if(!awake)main.postDelayed(contentRelease,CONTENT_MS);
                traceId=UUID.randomUUID().toString().substring(0,8);clipEdges=0;clipKnown=false;
                rotation=view.getDisplay().getRotation();width=view.getWidth();height=view.getHeight();
                displays=view.getContext().getSystemService(DisplayManager.class);
                if(displays!=null)displays.registerDisplayListener(displayListener,main);
                observedContext=view.getContext();observedContext.registerComponentCallbacks(configuration);
                IntentFilter filter=new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED);filter.addAction("android.intent.action.USER_SWITCHED");
                observedContext.registerReceiver(changes,filter,Context.RECEIVER_EXPORTED);
                observedContext.getContentResolver().registerContentObserver(Settings.Secure.getUriFor("doze_always_on"),false,settingObserver);
                view.addOnAttachStateChangeListener(attached);main.postDelayed(timeout,awake?WAKE_MS:MAX_MS);
                String episode=nonce;int expectedUid=uid;
                response=new Binder(){
                    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
                        if(code!=REPLY_CODE||Binder.getCallingUid()!=expectedUid)return false;
                        try{
                            data.enforceInterface(DESCRIPTOR);String value=data.readString();int display=data.readInt(),status=data.readInt();data.enforceNoDataAvail();
                            if(!Objects.equals(episode,value)||!Objects.equals(nonce,value)||display!=0)return false;
                            main.post(()->ack(value,status));return true;
                        }catch(RuntimeException malformed){return false;}
                    }
                };
                send(awake?ACTION_PREPARE_WAKE:ACTION_PREPARE,response);
                if(!awake){
                    // Push the wallpaper flag now instead of waiting for keyguard SHOW to relayout the window.
                    try{layout.invoke(owner);}catch(ReflectiveOperationException|RuntimeException unknown){log.accept("ALIVE_HANDOFF_EARLY_LAYOUT_FAILED");}
                }
                refresh();log.accept("ALIVE_HANDOFF_PREPARE waking="+waking+" expires="+expires+" ep="+episode());
            }catch(ReflectiveOperationException|RuntimeException unknown){cancel("begin-failed");}
        }
        void beforeLayout(Object owner)throws ReflectiveOperationException {
            if(restoring||!active||owner!=window.get())return;
            if(waking){if(ready&&!visualSafe()&&!rippleSafe())cancelLater("wake-state");return;}
            // From the sleep signal on, request the wallpaper before keyguard reports showing: otherwise the
            // shade window comes up ~30-50ms before the wallpaper and that gap is a black frame.
            if(safe(false,false)){
                WindowManager.LayoutParams value=(WindowManager.LayoutParams)params.get(owner);
                layoutOriginal=value.flags;layoutPending=true;value.flags|=WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER;
                View overlay=scrim.get();if(ready&&overlay!=null)overlay.invalidate();
            }else if(visual&&!visualSafe())cancelLater("state");
        }
        void afterLayout(Object owner){
            if(!layoutPending)return;
            layoutPending=false;
            try{
                ((WindowManager.LayoutParams)params.get(owner)).flags=layoutOriginal;
                if(active&&!resent){
                    resent=true;String token=nonce;
                    main.post(()->{
                        if(!active||!Objects.equals(nonce,token))return;
                        try{if(safe())send(ACTION_PREPARE,response);}catch(ReflectiveOperationException|RuntimeException unknown){cancel("resend-failed");}
                    });
                }
            }catch(IllegalAccessException|RuntimeException unknown){enabled=false;log.accept("ALIVE_HANDOFF_LAYOUT_RESET_FAILED");}
        }
        void ack(String token,int status){
            if(!active||!Objects.equals(nonce,token))return;
            // Wallpaper hidden by an app taking over the unlock: the native unlock-to-app reveal resumes
            // (same choice as OpenAlive on ColorOS; Alive does not animate into apps).
            if(status==0){cancel("engine-cancel");return;}
            try{
                if(SystemClock.uptimeMillis()>=expires){cancel("unsafe-ack");return;}
                if(status==2&&ready){
                    contentDone=true;
                    if(waking){
                        View reveal=scrim.get();
                        if(reveal!=null)reveal.invalidate();
                        return;
                    }
                    contentRefresh.run();log.accept("ALIVE_HANDOFF_FINISHED waking=false ep="+episode());return;
                }
                if(status!=1){cancel("unsafe-ack");return;}
                if(ready)return; // Repeated ACKs cannot re-open completed content output.
                ready=true;View value=scrim.get();if(value!=null)value.invalidate();
                if(!waking){
                    // Clock/notifications come back right as Alive starts, not after its whole collapse.
                    long release=SystemClock.uptimeMillis()+CONTENT_AFTER_READY_MS;
                    if(release<contentUntil){contentUntil=release;main.removeCallbacks(contentRelease);main.postDelayed(contentRelease,CONTENT_AFTER_READY_MS);}
                }
                refresh();log.accept("ALIVE_HANDOFF_FIRST_SWAP waking="+waking+" safe="+visualSafe()+" ep="+episode());
            }catch(ReflectiveOperationException|RuntimeException unknown){cancel("ack-failed");}
        }
        void selectionChanged(){
            contentRefresh.run();
            if(!active)return;
            try{
                Object token=selection.token(repo(window.get()));
                if(!(identity instanceof AospSystemUi.MatchToken)||!(token instanceof AospSystemUi.MatchToken)||!((AospSystemUi.MatchToken)identity).same((AospSystemUi.MatchToken)token))cancel("selection");
            }catch(ReflectiveOperationException|RuntimeException unknown){cancel("selection-failed");}
        }
        void send(String action,IBinder reply)throws ReflectiveOperationException {
            View view=view();if(view==null)return;
            Bundle extras=new Bundle();extras.putLong("expires",expires);extras.putString("token",nonce);if(reply!=null)extras.putBinder("reply",reply);
            AospHandoffTransport.send(view.getContext(),action,extras);
        }
        void refresh(){
            Object owner=window.get();if(owner==null)return;
            try{apply.invoke(owner,state.get(owner));}catch(ReflectiveOperationException|RuntimeException unknown){
                enabled=false;log.accept("ALIVE_HANDOFF_RESTORE_FAILED disabled "+unknown.getClass().getSimpleName());
            }
            View value=scrim.get();if(value!=null)value.invalidate();
            contentRefresh.run();
        }
        void cancelLater(String reason){
            String pending=nonce;
            main.post(()->{
                if(!active||!Objects.equals(nonce,pending))return;
                if("state".equals(reason)||"wake-state".equals(reason))try{
                    // The queued cancellation may outlive the layout state which requested it.
                    if(visualSafe()||waking&&ready&&rippleSafe()){refresh();return;}
                    if(waitForRotation())return;
                    Object owner=window.get(),guard=owner==null?null:keyguard.get(owner),snapshot=owner==null?null:state.get(owner);
                    if(guard!=null&&snapshot!=null){View v=view();Display d=v==null?null:v.getDisplay();PowerManager power=v==null?null:v.getContext().getSystemService(PowerManager.class);log.accept("ALIVE_HANDOFF_STATE display="+(d==null?-1:d.getState())+" attached="+(v!=null&&v.isAttachedToWindow())+" interactive="+(power!=null&&power.isInteractive())+" base="+safe(false,false,true)+" occluded="+occluded.getBoolean(guard)+"/"+stateOccluded.getBoolean(snapshot)+" bouncer="+(bouncer!=null&&bouncer.getBoolean(guard))+"/"+stateBouncer.getBoolean(snapshot)+" departing="+going.getBoolean(guard)+"/"+fading.getBoolean(guard)+"/"+stateGoing.getBoolean(snapshot)+" ep="+episode());}
                }catch(ReflectiveOperationException|RuntimeException ignored){}
                cancel(reason);
            });
        }
        void cancel(String reason){
            if(Looper.myLooper()!=Looper.getMainLooper()){main.post(()->cancel(reason));return;}
            if(!enabled||"AOD-setting".equals(reason)||"wallpaper-user".equals(reason)||"selection".equals(reason)
                    ||"selection-failed".equals(reason)||"display-removed".equals(reason)||"detach".equals(reason))clearWakeContent();
            String ended=episode();traceId=null;
            boolean was=active;active=false;ready=false;visual=false;main.removeCallbacks(timeout);main.removeCallbacks(rotationRetry);rotationWaiting=false;rotationHandoff.clear();
            main.removeCallbacks(contentRelease);contentLatched=false;contentUntil=0;inherited=false;
            if(displays!=null){displays.unregisterDisplayListener(displayListener);displays=null;}
            if(observedContext!=null){
                observedContext.unregisterComponentCallbacks(configuration);
                try{observedContext.unregisterReceiver(changes);}catch(IllegalArgumentException ignored){}
                observedContext.getContentResolver().unregisterContentObserver(settingObserver);observedContext=null;
            }
            try{View view=view();if(view!=null)view.removeOnAttachStateChangeListener(attached);if(was)send(ACTION_CANCEL,null);}catch(ReflectiveOperationException|RuntimeException ignored){}
            if(was){restoring=true;try{refresh();}finally{restoring=false;}log.accept("ALIVE_HANDOFF_END "+reason+" ep="+ended);}
            identity=null;nonce=null;response=null;traceId=null;
        }
    }
    private static Class<?> type(ClassLoader loader,String name)throws ClassNotFoundException{return Class.forName(name,false,loader);}
    private static Field field(Class<?> owner,String name,Class<?> type)throws ReflectiveOperationException {
        Field field=owner.getDeclaredField(name);field.setAccessible(true);if(field.getType()!=type)throw new NoSuchFieldException(name);return field;
    }
    /** Accepts a concrete field type that is assignable to the expected interface/superclass. */
    private static Field assignable(Class<?> owner,String name,Class<?> expected)throws ReflectiveOperationException {
        Field field=owner.getDeclaredField(name);field.setAccessible(true);
        if(!expected.isAssignableFrom(field.getType()))throw new NoSuchFieldException(name);return field;
    }
    /** Absent on newer SystemUI (null); a present member must still have the exact type. */
    static Field optionalField(Class<?> owner,String name,Class<?> type)throws ReflectiveOperationException {
        try{owner.getDeclaredField(name);}catch(NoSuchFieldException absent){return null;}
        return field(owner,name,type);
    }
}
