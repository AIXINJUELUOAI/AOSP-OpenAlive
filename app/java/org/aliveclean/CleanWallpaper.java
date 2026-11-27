package org.aliveclean;

import android.app.KeyguardManager;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.*;
import android.os.Bundle;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public final class CleanWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine(){return new SceneEngine();}
    final class SceneEngine extends Engine implements SceneChannel.Listener {
        RenderLoop renderer;
        PortraitSurface portrait;
        android.view.Surface portraitInput;
        int surfaceGeneration,portraitWidth,portraitHeight;
        boolean hasSurface;

        private WallpaperColors colors,pendingColors;
        private long colorsRevision=-1;
        private boolean destroyed;
        private long pendingColorRevision=-1;
        @Override public WallpaperColors onComputeColors(){return colors;}
        private boolean current(SceneOptions snapshot){return !destroyed&&snapshot.revision==AppliedSceneStore.preferences(CleanWallpaper.this).getLong("applied_revision",0);}
        private void publishColors(SceneOptions snapshot,WallpaperColors value){
            if(isPreview()||!current(snapshot))return;
            if(value.equals(colors)){pendingColors=null;if(colorsRevision!=snapshot.revision){colorsRevision=snapshot.revision;WallpaperPaletteCache.save(CleanWallpaper.this,"clean:"+snapshot.revision,value);}return;}
            if(snapshot.revision==pendingColorRevision&&value.equals(pendingColors))return;
            final boolean first=colors==null||colorsRevision!=snapshot.revision;pendingColors=value;pendingColorRevision=snapshot.revision;
            Runnable notify=()->{
                if(!current(snapshot)||pendingColors!=value||pendingColorRevision!=snapshot.revision)return;
                pendingColors=null;if(!value.equals(colors)){colors=value;colorsRevision=snapshot.revision;WallpaperPaletteCache.save(CleanWallpaper.this,"clean:"+snapshot.revision,value);notifyColorsChanged();}
            };
            android.view.Display display=engineDisplay();
            if(aosp&&(wallpaperVisible||first)&&engineDisplayId()==0&&display!=null&&display.getState()==android.view.Display.STATE_ON
                &&(getWallpaperFlags()&WallpaperManager.FLAG_SYSTEM)!=0
                &&getSystemService(android.os.PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked()
                &&(first||AospColorDelivery.consumeManual(snapshot)))AospColorDelivery.beforeNotify(CleanWallpaper.this,platformHandler,value,notify);
            else notify.run();
        }
        boolean ambient;
        boolean aosp;
        int alwaysOn=-1,lastScene=1;
        BroadcastReceiver handoffReceiver;
        AospSleepHandoff.Request handoff;
        final Runnable handoffExpired=()->{clearHandoff();update();refreshVisibility();};
        private void clearHandoff(){AospSleepHandoff.Request old=handoff;handoff=null;platformHandler.removeCallbacks(handoffExpired);if(renderer!=null)renderer.clearHandoff();if(old!=null)old.cancel();}
        private void acceptHandoff(String action,Bundle extras){
            if(AospHandoffTransport.ACTION_LAYOUT.equals(action)){region(AospClockTracker.region(extras));return;}
            if(AospSleepHandoff.ACTION_CANCEL.equals(action)){
                if(handoff!=null&&extras!=null&&handoff.token.equals(extras.getString("token")))clearHandoff();
                update();refreshVisibility();return;
            }
            AospSleepHandoff.Request next=AospSleepHandoff.parse(action,extras,engineDisplayId());
            if(next==null||isPreview()||alwaysOn!=1||!getSurfaceHolder().getSurface().isValid())return;
            if(handoff!=null&&handoff.token.equals(next.token))return;
            clearHandoff();handoff=next;platformHandler.postDelayed(handoffExpired,Math.max(1,next.expires-android.os.SystemClock.uptimeMillis()));
            update();refreshVisibility();recheck();
        }
        private boolean handoffReady(AospSleepHandoff.Request value){
            if(handoff!=value||value.expired()||alwaysOn!=1||!wallpaperVisible||engineDisplayId()!=0||!getSurfaceHolder().getSurface().isValid())return false;
            android.view.Display d=engineDisplay();boolean interactive=getSystemService(android.os.PowerManager.class).isInteractive();
            return d!=null&&(value.waking?interactive&&d.getState()==android.view.Display.STATE_ON:
                !interactive&&(d.getState()==android.view.Display.STATE_ON||d.getState()==android.view.Display.STATE_DOZE));
        }
        private void prepareHandoff(){
            final AospSleepHandoff.Request value=handoff;if(value==null||!handoffReady(value))return;
            int target=value.waking?(getSystemService(KeyguardManager.class).isKeyguardLocked()?1:2):0;
            renderer.handoff(value,target,()->platformHandler.post(()->{if(handoffReady(value))value.ready();}),
                ()->platformHandler.post(()->{if(handoffReady(value))value.finished();}));
        }
        final android.os.Handler platformHandler=new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable reconcile=()->{update();refreshVisibility();};
        private void recheck(){
            platformHandler.removeCallbacks(reconcile);
            for(int delay:new int[]{100,300,600,1000})platformHandler.postDelayed(reconcile,delay);
        }
        final SceneState scenesState=new SceneState();
        final AospScenePolicy.Events nativeEvents=new AospScenePolicy.Events();
        boolean regionObserverRegistered,receivedLayout;
        boolean wallpaperVisible,renderVisible;
        int lastDisplayState=android.view.Display.STATE_UNKNOWN;
        boolean dimObserverRegistered;
        final android.database.ContentObserver dimSetting=new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())){
            @Override public void onChange(boolean selfChange){readWallpaperDim();update();refreshVisibility();}
        };
        android.hardware.display.DisplayManager displayManager;
        final android.hardware.display.DisplayManager.DisplayListener displays=new android.hardware.display.DisplayManager.DisplayListener(){
            public void onDisplayAdded(int id){refreshVisibility();}
            public void onDisplayRemoved(int id){refreshVisibility();}
            public void onDisplayChanged(int id){if(id==engineDisplayId()){if(portrait!=null){android.view.Display d=engineDisplay();if(d!=null)portrait.rotation(d.getRotation());}update();refreshVisibility();}}
        };
        final android.database.ContentObserver area=new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())){
            @Override public void onChange(boolean selfChange){readOfficialRegion();}
        };
        final BroadcastReceiver state=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent intent){
            if(aosp){if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()))nativeEvents.sleep();else if(Intent.ACTION_SCREEN_ON.equals(intent.getAction()))nativeEvents.wake();else if(Intent.ACTION_USER_PRESENT.equals(intent.getAction()))nativeEvents.unlock();}
            if(Intent.ACTION_CONFIGURATION_CHANGED.equals(intent.getAction()))readWallpaperDim();if(Intent.ACTION_USER_UNLOCKED.equals(intent.getAction()))renderer.reload();update();refreshVisibility();if(aosp)recheck();}};
        final BroadcastReceiver scenes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent intent){
            if(isPreview())return;
            if(ColorOsBridge.ACTION_LAYOUT.equals(intent.getAction())){
                if(intent.getIntExtra("version",0)!=1)return;
                AodRegion region=AodRegion.create(intent.getIntExtra("display",-1),intent.getIntExtra("width",0),intent.getIntExtra("height",0),intent.getIntExtra("left",0),intent.getIntExtra("top",0),intent.getIntExtra("right",0),intent.getIntExtra("bottom",0));
                region(region);
                return;
            }
            if(!ColorOsBridge.ACTION.equals(intent.getAction()))return;
            int next=intent.getIntExtra("mode",-1);
            if(next>=0&&next<=2)scene(next,intent.getBooleanExtra("animate",true),intent.getLongExtra("time",android.os.SystemClock.uptimeMillis()),intent.getIntExtra("phase",0),intent.getLongExtra("clock_wake",0),intent.getFloatExtra("vivo_night_level",Float.NaN),intent.getFloatExtra("vivo_aod_mask",Float.NaN));
        }};
        @Override public void onCreate(SurfaceHolder holder){
            super.onCreate(holder);new Thread(()->{try{AppliedSceneStore.prepare(CleanWallpaper.this);}catch(java.io.IOException failure){android.util.Log.w("AliveClean","Boot scene unavailable",failure);}},"AliveScenePrepare").start();
            aosp=!RootBridge.colorOs(CleanWallpaper.this);renderer=new RenderLoop(CleanWallpaper.this,SystemPreview.source(CleanWallpaper.this,isPreview()),isPreview());
            SceneOptions applied=new SceneOptions(AppliedSceneStore.preferences(CleanWallpaper.this));colorsRevision=applied.revision;colors=WallpaperPaletteCache.load(CleanWallpaper.this,"clean:"+applied.revision);
            renderer.onColors((snapshot,value)->platformHandler.post(()->publishColors(snapshot,value)));
            android.view.Display initialDisplay=engineDisplay();
            if(!isPreview()&&initialDisplay!=null&&initialDisplay.getDisplayId()==0){android.view.Display.Mode m=initialDisplay.getMode();if(m.getPhysicalWidth()<m.getPhysicalHeight()){android.graphics.Point p=new android.graphics.Point();initialDisplay.getRealSize(p);portrait=new PortraitSurface(p.x,p.y);renderer.presentedBy(portrait);}}
            readWallpaperDim();
            if(aosp&&!isPreview()&&android.os.Build.VERSION.SDK_INT>=34)try{handoffReceiver=AospHandoffTransport.install(CleanWallpaper.this,e->acceptHandoff(e.action,e.extras));}catch(RuntimeException e){android.util.Log.w("AliveClean","AOSP handoff receiver unavailable",e);}
            try{getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor("oplus_customize_settings_dark_wallpaper"),false,dimSetting);dimObserverRegistered=true;
                if(aosp)getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor("doze_always_on"),false,dimSetting);}
            catch(RuntimeException error){android.util.Log.w("AliveClean","Wallpaper dim observer unavailable",error);}
            renderer.visible(false);
            displayManager=getSystemService(android.hardware.display.DisplayManager.class);
            displayManager.registerDisplayListener(displays,new android.os.Handler(android.os.Looper.getMainLooper()));
            if(!isPreview())SceneChannel.add(this);
            IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);f.addAction(Intent.ACTION_USER_UNLOCKED);
            IntentFilter bridge=new IntentFilter(ColorOsBridge.ACTION);
            bridge.addAction(ColorOsBridge.ACTION_LAYOUT);
            // ColorOS SystemUI has its own UID. Allow that signed system sender explicitly,
            // without exposing wallpaper state changes to ordinary third-party applications.
            if(android.os.Build.VERSION.SDK_INT>=33){
                registerReceiver(state,f,Context.RECEIVER_NOT_EXPORTED);
                registerReceiver(scenes,bridge,ColorOsBridge.SENDER_PERMISSION,null,Context.RECEIVER_EXPORTED);
            }else{
                registerReceiver(state,f);
                registerReceiver(scenes,bridge,ColorOsBridge.SENDER_PERMISSION,null);
            }
            if(!isPreview())try{
                getContentResolver().registerContentObserver(android.provider.Settings.System.getUriFor("alive_wallpaper_position"),false,area);
                regionObserverRegistered=true;
            }catch(RuntimeException error){android.util.Log.w("AliveClean","AOD region observer unavailable",error);}
            setTouchEventsEnabled(true);{if(Diagnostics.TRACE)android.util.Log.i("AliveClean","Wallpaper engine created preview="+isPreview());}
        }
        @Override public void scene(int next,boolean animate,long time,int phase,long clockToken,float nightLevel,float aodMask){
            boolean changed=scenesState.accept(next,time,phase);
            if(changed){ambient=next==0;renderer.mode(next,animate,nightLevel,aodMask);}
            refreshVisibility();
            if(scenesState.mode()==next&&engineDisplayId()==android.view.Display.DEFAULT_DISPLAY)renderer.clockTransition(clockToken);
            {if(Diagnostics.TRACE)android.util.Log.i("AliveClean","Scene mode="+next+" changed="+changed+" animate="+animate+" phase="+phase+" delayMs="+(android.os.SystemClock.uptimeMillis()-time));}
        }
        @Override public void region(AodRegion region){
            int display=engineDisplayId();
            if(region!=null&&region.displayId==display){receivedLayout=true;renderer.aodRegion(region,display);}
        }
        @Override public void backdrop(boolean covered){if(!isPreview()&&engineDisplayId()==android.view.Display.DEFAULT_DISPLAY)renderer.backdrop(covered);}
        @Override public void disconnected(){renderer.backdrop(false);scenesState.disconnect();update();}
        private android.view.Display engineDisplay(){
            if(android.os.Build.VERSION.SDK_INT>=30)return getDisplayContext().getDisplay();
            return getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
        }
        private int engineDisplayId(){android.view.Display display=engineDisplay();return display==null?-1:display.getDisplayId();}
        private void readOfficialRegion(){
            if(aosp||isPreview()||renderer==null||receivedLayout)return;
            try{
                android.view.Display display=engineDisplay();
                // Flyme's legacy setting contains no display identity; use it only on the main display.
                if(display==null||display.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY)return;
                android.graphics.Point size=new android.graphics.Point();display.getRealSize(size);
                AodRegion region=AodRegion.parse(display.getDisplayId(),size.x,size.y,android.provider.Settings.System.getString(getContentResolver(),"alive_wallpaper_position"));
                if(region!=null)renderer.aodRegion(region,display.getDisplayId());
            }catch(RuntimeException error){android.util.Log.w("AliveClean","AOD region unavailable",error);}
        }
        private void update(){
            KeyguardManager keyguard=getSystemService(KeyguardManager.class);
            if(!aosp){renderer.mode(isPreview()?1:scenesState.fallback(ambient,keyguard.isKeyguardLocked()));return;}
            try{alwaysOn=android.provider.Settings.Secure.getInt(getContentResolver(),"doze_always_on",-1);}
            catch(RuntimeException unknown){alwaysOn=-1;}
            boolean interactive=getSystemService(android.os.PowerManager.class).isInteractive();
            int next=nativeEvents.target(isPreview(),alwaysOn,interactive,ambient,keyguard.isKeyguardLocked());
            if(handoff!=null&&(handoff.expired()||alwaysOn!=1||engineDisplayId()!=0||handoff.waking&&!interactive))clearHandoff();
            if(handoff!=null&&!handoff.waking&&!interactive)next=0;
            renderer.mode(next,AospScenePolicy.animate(alwaysOn,lastScene,next));lastScene=next;
        }
        private void readWallpaperDim(){
            boolean night=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
            boolean dim=false;
            try{dim=night&&android.provider.Settings.Secure.getInt(getContentResolver(),"oplus_customize_settings_dark_wallpaper",0)==1;}
            catch(RuntimeException error){android.util.Log.w("AliveClean","Wallpaper dim setting unavailable",error);}
            renderer.vivoDarkWallpaper(dim);
        }
        @Override public void onSurfaceChanged(SurfaceHolder h,int format,int w,int height){
            super.onSurfaceChanged(h,format,w,height);hasSurface=true;int generation=++surfaceGeneration;update();
            if(portrait==null){renderer.attach(h.getSurface(),w,height);readOfficialRegion();return;}
            android.view.Display display=engineDisplay();portrait.attach(h.getSurface(),w,height,display==null?0:display.getRotation(),input->{
                if(destroyed||!hasSurface||surfaceGeneration!=generation)return;
                if(input==null){clearHandoff();PortraitSurface failed=portrait;portrait=null;portraitInput=null;renderer.fallback(h.getSurface(),w,height,failed);return;}
                if(portraitInput!=input.surface){portraitInput=input.surface;portraitWidth=input.width;portraitHeight=input.height;renderer.attach(input.surface,input.width,input.height);}
                renderer.outputAvailable(true);readOfficialRegion();refreshVisibility();
            });
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder holder){
            if(portrait!=null){long start=android.os.SystemClock.uptimeMillis();boolean drawn=portrait.redraw(120);if(handoff!=null)android.util.Log.i("AliveClean","ALIVE_REDRAW submitted="+drawn+" waitMs="+(android.os.SystemClock.uptimeMillis()-start)+" display="+engineDisplayId());}
        }
        private void refreshVisibility(){
            android.view.Display display=engineDisplay();
            int state=display==null?android.view.Display.STATE_UNKNOWN:display.getState();
            boolean next=wallpaperVisible&&state!=android.view.Display.STATE_UNKNOWN&&state!=android.view.Display.STATE_OFF;
            if(aosp){
                boolean interactive=getSystemService(android.os.PowerManager.class).isInteractive();
                next=AospScenePolicy.drawable(isPreview(),alwaysOn,wallpaperVisible,interactive,ambient,
                    state==android.view.Display.STATE_ON,
                    state==android.view.Display.STATE_DOZE||state==android.view.Display.STATE_DOZE_SUSPEND,
                    handoff!=null&&!handoff.waking&&handoffReady(handoff));

                renderer.displaySuspended(state==android.view.Display.STATE_DOZE_SUSPEND);
            }
            boolean displayChanged=state!=lastDisplayState;
            lastDisplayState=state;
            if(next!=renderVisible){renderVisible=next;renderer.visible(next);}
            else if(next&&displayChanged)renderer.resumeDisplay();
            if(aosp&&next)prepareHandoff();
        }
        @Override public void onVisibilityChanged(boolean visible){{if(Diagnostics.TRACE)android.util.Log.i("AliveClean","Wallpaper visible="+visible);}wallpaperVisible=visible;if(visible)update();refreshVisibility();if(aosp&&visible)recheck();}
        // Framework @SystemApi callback: absent from the public SDK's stubs.
        public void onAmbientModeChanged(boolean inAmbientMode,long duration){ambient=inAmbientMode;{if(Diagnostics.TRACE)android.util.Log.i("AliveClean","Ambient="+ambient);}update();refreshVisibility();}
        @Override public Bundle onCommand(String action,int x,int y,int z,Bundle extras,boolean resultRequested){
            {if(Diagnostics.TRACE)android.util.Log.i("AliveClean","Wallpaper command="+action+" authority="+scenesState.authoritative());}
            if(aosp){nativeEvents.command(action);update();refreshVisibility();recheck();return super.onCommand(action,x,y,z,extras,resultRequested);}
            if(scenesState.authoritative())return super.onCommand(action,x,y,z,extras,resultRequested);
            boolean animate=extras==null||!extras.getBoolean("action_alive_animator_end",false);
            if("action_alive_aod".equals(action)){ambient=true;renderer.mode(0,animate);}
            else if("action_alive_lock".equals(action)||"android.wallpaper.keyguard_locked".equals(action)){ambient=false;renderer.mode(1,animate);}
            else if("action_alive_launcher".equals(action)||"android.wallpaper.keyguard_going_away".equals(action)){ambient=false;renderer.mode(2,animate);}
            return super.onCommand(action,x,y,z,extras,resultRequested);
        }
        @Override public void onTouchEvent(android.view.MotionEvent event){
            android.graphics.Rect frame=getSurfaceHolder().getSurfaceFrame();
            if(renderer!=null&&frame.width()>0&&frame.height()>0){
                float x=event.getX()/frame.width(),y=event.getY()/frame.height();android.view.Display d=engineDisplay();
                if(portrait!=null&&d!=null&&portraitWidth>0&&portraitHeight>0){x=(x-.5f)*PortraitGeometry.scaleX(frame.width(),frame.height(),portraitWidth,portraitHeight,d.getRotation())+.5f;y=(y-.5f)*PortraitGeometry.scaleY(frame.width(),frame.height(),portraitWidth,portraitHeight,d.getRotation())+.5f;float px=PortraitGeometry.x(x,y,d.getRotation()),py=PortraitGeometry.y(x,y,d.getRotation());x=px;y=py;}
                renderer.touch(event.getActionMasked(),x,y);
            }
        }
        @Override public void onSurfaceDestroyed(SurfaceHolder h){hasSurface=false;surfaceGeneration++;if(portrait!=null){renderer.outputAvailable(false);portrait.detach();}else{clearHandoff();renderer.detach();}super.onSurfaceDestroyed(h);}
        @Override public void onDestroy(){destroyed=true;pendingColors=null;clearHandoff();if(handoffReceiver!=null)unregisterReceiver(handoffReceiver);platformHandler.removeCallbacksAndMessages(null);SceneChannel.remove(this);displayManager.unregisterDisplayListener(displays);unregisterReceiver(state);unregisterReceiver(scenes);if(regionObserverRegistered)getContentResolver().unregisterContentObserver(area);if(dimObserverRegistered)getContentResolver().unregisterContentObserver(dimSetting);renderer.close();super.onDestroy();}
    }
}
