package org.aliveclean;

import android.app.KeyguardManager;
import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.service.wallpaper.WallpaperService;
import android.view.*;
import java.io.File;
import java.util.*;

/** One original native player per service process, with explicit surface ownership. */
public class XiaomiWallpaper extends WallpaperService implements DisplayManager.DisplayListener {
    public static final class Earth extends XiaomiWallpaper {} public static final class Moon extends XiaomiWallpaper {}
    public static final class Mars extends XiaomiWallpaper {} public static final class Saturn extends XiaomiWallpaper {}
    public static final class Geometry extends XiaomiWallpaper {} public static final class Snowmountain extends XiaomiWallpaper {}
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayList<SceneEngine> engines=new ArrayList<>();
    private final SceneState scenes=new SceneState();
    private XiaomiPacks.Pack pack; private XiaomiPlayer.Runtime runtime; private XiaomiPlayer player;
    private SceneEngine owner; private DisplayManager displays; private boolean destroyed,ambient,ready,backdropCovered,pendingAod; private int land,mode=-1;
    private Runnable pendingLock,pendingAodTimeout;
    private int desktopAmplitude,desktopResponsiveness,offsetGeneration;
    private final Messenger client=new Messenger(new Handler(Looper.getMainLooper(),m->{
        if(m.sendingUid!=android.os.Process.myUid())return true;Bundle b=m.getData();
        if(m.what==1){int next=b.getInt("mode",-1);boolean changed=scenes.accept(next,b.getLong("time"),b.getInt("phase"));if(changed){ambient=next==0;setMode(next,!b.getBoolean("animate",true));}refresh();}
        else if(m.what==2&&pack!=null&&pack.id.equals(b.getString("family"))){land=b.getInt("land");send("Land_"+land);if(owner!=null)owner.requestColors();}
        else if(m.what==3){backdropCovered=false;scenes.disconnect();updateMode(false);refresh();}
        else if(m.what==4){desktopAmplitude=b.getInt("amplitude");desktopResponsiveness=b.getInt("responsiveness");offsetGeneration++;sendOffset();}
        else if(m.what==5){backdropCovered=b.getBoolean("covered");refresh();}return true;
    }));
    private final BroadcastReceiver screen=new BroadcastReceiver(){public void onReceive(Context c,Intent i){
        if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))ambient=true;
        else if(Intent.ACTION_SCREEN_ON.equals(i.getAction())||Intent.ACTION_USER_PRESENT.equals(i.getAction()))ambient=false;
        if(player!=null)try{player.calendarChanged();}catch(Exception e){failure(e);}
        updateMode(false);refresh();
    }};
    @Override public void onCreate(){super.onCreate();displays=getSystemService(DisplayManager.class);displays.registerDisplayListener(this,main);
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_DATE_CHANGED);filter.addAction(Intent.ACTION_TIME_CHANGED);filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,filter);
        new Thread(()->{try{
            XiaomiPacks.Pack p=XiaomiPacks.get(this,getClass().getSimpleName().toLowerCase(Locale.ROOT));File file=XiaomiPacks.find(this,p);
            int saved=XiaomiPacks.land(this,p);XiaomiPlayer.Runtime loaded=XiaomiPlayer.prepare(this,p.id,file,p.digest);
            main.post(()->{if(destroyed)return;pack=p;land=saved;runtime=loaded;
                Bundle b=new Bundle();b.putBinder("client",client.getBinder());try{XiaomiState.call(this,"subscribe",b);}catch(RuntimeException e){failure(e);}select();});
        }catch(Exception e){failure(e);}},"XiaomiWallpaperLoad").start();
    }
    @Override public Engine onCreateEngine(){return new SceneEngine();}
    private void select(){
        SceneEngine next=null;for(SceneEngine e:engines)if(e.surface&&(next==null||e.visible&&!next.visible||e.visible&&e.isPreview()))next=e;
        if(next==null){if(owner==null||owner.portrait==null||owner.input==null||!engines.contains(owner)){owner=null;offsetGeneration++;}refresh();return;}boolean changed=next!=owner;if(changed)offsetGeneration++;owner=next;
        if(runtime==null)return;
        try{
            if(player==null){player=new XiaomiPlayer(runtime,next.renderHolder(),next.getDisplayContext());player.whenFailed(this::failure);changed=true;}
            if(changed)attach();else refresh();
        }catch(Exception e){failure(e);}
    }
    private void attach(){if(player==null||owner==null||!owner.surface)return;try{
        SurfaceHolder holder=owner.renderHolder();player.surface(holder);android.graphics.Rect r=holder.getSurfaceFrame();Display display=owner.display();
        player.surfaceChanged(r.width(),r.height(),display==null?60:display.getRefreshRate());
        boolean show=canRun();player.running(show);
        player.send((getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES?"Night":"Day");
        player.initialize(land,owner.isPreview());
        player.whenReady(()->{if(destroyed||owner==null||!owner.surface)return;ready=true;updateMode(true);owner.requestColors();sendOffset();refresh();});
    }catch(Exception e){failure(e);}}
    private void send(String event){if(player!=null&&ready)try{player.send(event);}catch(Exception e){failure(e);}}
    private void updateMode(boolean force){if(owner==null)return;int next=owner.isPreview()?1:scenes.fallback(ambient,getSystemService(KeyguardManager.class).isKeyguardLocked());setMode(next,force);}
    private void clearPendingAod(){pendingAod=false;if(pendingAodTimeout!=null){main.removeCallbacks(pendingAodTimeout);pendingAodTimeout=null;}}
    private void setMode(int next,boolean force){
        if(next<0||next>2)return;
        if(next!=1&&pendingLock!=null){main.removeCallbacks(pendingLock);pendingLock=null;}
        if(next!=0||force)clearPendingAod();
        if(!force&&mode==next)return;
        if(owner!=null&&owner.portrait!=null)owner.portrait.scene(next,!force);
        boolean waking=next==1&&(mode==0||pendingLock!=null)&&owner!=null&&!owner.isPreview();mode=next;
        if(waking){
            if(pendingLock!=null)return;
            // Xiaomi screenOn also waits 100 ms and discards the candidate
            // after authentication. Touch-to-wake can precede fingerprint
            // success; sending Lock immediately bends a direct AOD->Desk path.
            pendingLock=()->{
                pendingLock=null;if(destroyed||mode!=1||owner==null||!owner.surface)return;
                if(!scenes.authoritative()&&!getSystemService(KeyguardManager.class).isKeyguardLocked())return;
                send(force?"ForceLock":"Lock");
            };
            main.postDelayed(pendingLock,100);return;
        }
        if(mode==0&&!force&&!canRun()){
            pendingAod=true;
            pendingAodTimeout=()->{pendingAodTimeout=null;if(pendingAod&&!destroyed&&mode==0){pendingAod=false;send("ForceAOD");}};
            main.postDelayed(pendingAodTimeout,900);
            return;
        }
        send((force?new String[]{"ForceAOD","ForceLock","ForceLand"}:new String[]{"AOD","Lock","Desk"})[mode]);
    }
    private boolean canRun(){if(owner==null||!owner.surface||!owner.visible||(!owner.isPreview()&&backdropCovered))return false;Display d=owner.display();if(d==null)return false;return d.getState()!=Display.STATE_OFF&&d.getState()!=Display.STATE_UNKNOWN;}
    private void refresh(){if(player==null)return;try{boolean show=canRun();if(owner!=null&&owner.portrait!=null)owner.portrait.visible(show);player.running(show);if(show&&pendingAod&&mode==0){clearPendingAod();send("AOD");}}catch(Exception e){failure(e);}}
    private void sendOffset(){if(owner!=null&&owner.offset>=0)send("Offset_"+XiaomiDesktopMotion.offset(owner.offset,desktopAmplitude));}
    private void queueOffset(SceneEngine engine,float value){
        // Keep intermediate samples; debouncing to the final page loses motion.
        // Invalidate queued samples when controls or the surface owner change.
        refresh();
        int generation=offsetGeneration;float adjusted=XiaomiDesktopMotion.offset(value,desktopAmplitude);
        main.postDelayed(()->{if(generation==offsetGeneration&&!destroyed&&owner==engine&&engine.surface&&engine.visible&&canRun())send("Offset_"+adjusted);},XiaomiDesktopMotion.delay(desktopResponsiveness));
    }
    private void failure(Throwable e){android.util.Log.e("OpenAliveXiaomi","Wallpaper runtime",e);}
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args){
        super.dump(fd,out,args);
        out.println("Xiaomi family="+(pack==null?"loading":pack.id)+" ready="+ready+" running="+(player!=null&&player.isRunning())+" mode="+mode+" land="+land+" pendingLock="+(pendingLock!=null));
        if(player!=null)out.println("  player "+player.status());
        for(SceneEngine e:engines){Display d=e.display();out.println("  owner="+(e==owner)+" preview="+e.isPreview()+" surface="+e.surface+" visible="+e.visible+" display="+(d==null?-1:d.getState())+" offset="+e.offset);}
    }
    public void onDisplayAdded(int id){refresh();}public void onDisplayRemoved(int id){refresh();}public void onDisplayChanged(int id){for(SceneEngine engine:engines)if(engine.portrait!=null&&engine.display()!=null&&engine.display().getDisplayId()==id)engine.portrait.rotation(engine.display().getRotation());updateMode(false);refresh();}
    @Override public void onConfigurationChanged(android.content.res.Configuration c){super.onConfigurationChanged(c);if(owner!=null)owner.requestColors();send((c.uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES?"Night":"Day");}
    final class SceneEngine extends Engine {
        boolean surface,visible;float offset=-1;
        PortraitSurface portrait;PortraitSurface.Input input;SurfaceHolder renderedHolder;int generation;
        BroadcastReceiver layoutReceiver,colorLayout;
        final AmbientAnchor anchor=new AmbientAnchor();
        android.app.WallpaperColors colors;
        String paletteKey,colorsKey;
        @Override public android.app.WallpaperColors onComputeColors(){return colors;}
        void publishColors(String key,android.app.WallpaperColors value){
            if(destroyed||!engines.contains(this)||!key.equals(paletteKey)||value.equals(colors)&&key.equals(colorsKey))return;
            boolean first=colors==null||!key.equals(colorsKey);colors=value;colorsKey=key;WallpaperPaletteCache.save(XiaomiWallpaper.this,key,value);
            Runnable notify=()->{if(!destroyed&&engines.contains(this)&&key.equals(paletteKey))notifyColorsChanged();};
            if(first&&(getWallpaperFlags()&android.app.WallpaperManager.FLAG_SYSTEM)!=0&&getSystemService(PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked()&&!RootBridge.colorOs(XiaomiWallpaper.this))AospColorDelivery.beforeNotify(XiaomiWallpaper.this,main,value,notify);else notify.run();
        }
        void requestColors(){
            if(portrait==null||pack==null||isPreview())return;
            String key="xiaomi:"+pack.id+":"+land+":"+(getResources().getConfiguration().uiMode&48);paletteKey=key;
            android.app.WallpaperColors cached=WallpaperPaletteCache.load(XiaomiWallpaper.this,key);if(cached!=null)publishColors(key,cached);
            portrait.colors(key.hashCode(),value->main.post(()->publishColors(key,value)));
        }
        SurfaceHolder renderHolder(){return renderedHolder==null?getSurfaceHolder():renderedHolder;}
        void region(AodRegion area){if(input!=null&&anchor.update(area,0,input.width,input.height))portrait.offset(anchor.sceneX(),anchor.sceneY());}

        Display display(){return Build.VERSION.SDK_INT>=30?getDisplayContext().getDisplay():displays.getDisplay(Display.DEFAULT_DISPLAY);}
        @Override public void onCreate(SurfaceHolder h){super.onCreate(h);engines.add(this);setOffsetNotificationsEnabled(true);
            Display d=display();if(!isPreview()&&d!=null&&d.getDisplayId()==0&&d.getMode().getPhysicalWidth()<d.getMode().getPhysicalHeight()){
                android.graphics.Point size=new android.graphics.Point();d.getRealSize(size);portrait=new PortraitSurface(size.x,size.y);portrait.offset(0,.5f-AmbientAnchor.DEFAULT_Y);
                if(!RootBridge.colorOs(XiaomiWallpaper.this)){
                    if(Build.VERSION.SDK_INT>=34)layoutReceiver=AospHandoffTransport.install(XiaomiWallpaper.this,e->{if(AospHandoffTransport.ACTION_LAYOUT.equals(e.action))region(AospClockTracker.region(e.extras));});
                }else{
                    colorLayout=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(ColorOsBridge.ACTION_LAYOUT.equals(i.getAction())&&i.getIntExtra("version",0)==1)region(AospClockTracker.region(i.getExtras()));}};
                    if(Build.VERSION.SDK_INT>=33)registerReceiver(colorLayout,new IntentFilter(ColorOsBridge.ACTION_LAYOUT),ColorOsBridge.SENDER_PERMISSION,null,Context.RECEIVER_EXPORTED);
                    else registerReceiver(colorLayout,new IntentFilter(ColorOsBridge.ACTION_LAYOUT),ColorOsBridge.SENDER_PERMISSION,null);
                }
            }
        }
        @Override public void onSurfaceChanged(SurfaceHolder h,int f,int w,int height){super.onSurfaceChanged(h,f,w,height);
            if(portrait==null){surface=true;boolean same=owner==this;select();if(same)attach();return;}
            int token=++generation;Display d=display();portrait.attach(h.getSurface(),w,height,d==null?0:d.getRotation(),value->{
                if(token!=generation||!engines.contains(this))return;
                if(value==null){
                    PortraitSurface failed=portrait;portrait=null;input=null;renderedHolder=null;
                    if(owner==this&&player!=null)try{player.running(false);player.surfaceDestroyed();}catch(Exception failure){failure(failure);}
                    surface=true;boolean same=owner==this;select();if(same)attach();if(failed!=null)failed.close();return;
                }
                boolean first=input==null||input.surface!=value.surface;input=value;renderedHolder=PortraitSurface.holder(h,value);surface=true;
                if(first||owner!=this){boolean same=owner==this;select();if(same)attach();}else refresh();
            });
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder h){if(portrait!=null)portrait.redraw(120);}
        @Override public void onSurfaceDestroyed(SurfaceHolder h){generation++;if(portrait!=null){surface=false;portrait.detach();refresh();super.onSurfaceDestroyed(h);return;}surface=false;if(owner==this&&player!=null)try{player.surfaceDestroyed();}catch(Exception e){failure(e);}select();super.onSurfaceDestroyed(h);}
        @Override public void onVisibilityChanged(boolean value){visible=value;select();updateMode(false);refresh();}
        @Override public void onOffsetsChanged(float x,float y,float xs,float ys,int xp,int yp){float value=((int)(Math.max(0,Math.min(1,x))*1000f))/10f;if(offset==value)return;offset=value;if(owner==this)queueOffset(this,value);}
        public void onAmbientModeChanged(boolean value,long duration){ambient=value;updateMode(false);refresh();}
        @Override public Bundle onCommand(String action,int x,int y,int z,Bundle extras,boolean result){
            if(!scenes.authoritative()){
                if("android.wallpaper.goingtosleep".equals(action)){ambient=true;setMode(0,false);}
                else if("android.wallpaper.wakingup".equals(action)){ambient=false;setMode(1,false);}
                else if("android.wallpaper.keyguardgoingaway".equals(action)){ambient=false;setMode(2,false);}
            }
            return super.onCommand(action,x,y,z,extras,result);
        }
        @Override public void onDestroy(){generation++;if(layoutReceiver!=null)unregisterReceiver(layoutReceiver);if(colorLayout!=null)unregisterReceiver(colorLayout);engines.remove(this);surface=false;visible=false;select();if(portrait!=null)portrait.close();super.onDestroy();}
    }
    @Override public void onDestroy(){destroyed=true;displays.unregisterDisplayListener(this);unregisterReceiver(screen);
        main.removeCallbacksAndMessages(null);
        Bundle b=new Bundle();b.putBinder("client",client.getBinder());try{XiaomiState.call(this,"unsubscribe",b);}catch(RuntimeException ignored){}
        try{if(player!=null)player.close();}catch(Exception e){failure(e);}
        // Match Xiaomi's one-shot Snow Mountain process lifecycle after nDestroy.
        if("snowmountain".equalsIgnoreCase(getClass().getSimpleName()))android.os.Process.killProcess(android.os.Process.myPid());
        super.onDestroy();
    }
}
