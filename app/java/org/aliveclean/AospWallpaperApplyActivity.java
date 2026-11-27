package org.aliveclean;

import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;

/** Complete an explicit application request when the platform has no component-preview Activity. */
public final class AospWallpaperApplyActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ComponentName component;
    private boolean finished,nativePicker;
    private boolean reliable;
    private int oldHome,oldLock;
    static boolean open(Activity activity,ComponentName component,int request){
        Intent change=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        if(Build.VERSION.SDK_INT<34||RootBridge.colorOs(activity)
            ||!activity.getPackageManager().queryIntentActivities(change,android.content.pm.PackageManager.MATCH_ALL).isEmpty())
            return WallpaperPicker.open(activity,component,request);
        activity.startActivityForResult(new Intent(activity,AospWallpaperApplyActivity.class)
            .putExtra(AospWallpaperProtocol.EXTRA_COMPONENT,component),request);
        return true;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){finish();return;}
        component=getIntent().getParcelableExtra(AospWallpaperProtocol.EXTRA_COMPONENT);
        if(!AppliedWallpaper.supported(component)){finish();return;}
        TextView message=new TextView(this);message.setText("正在应用壁纸…");message.setPadding(32,32,32,32);setContentView(message);
        WallpaperManager manager=WallpaperManager.getInstance(this);
        oldHome=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);oldLock=manager.getWallpaperId(WallpaperManager.FLAG_LOCK);
        ResultReceiver reply=new ResultReceiver(handler){
            @Override protected void onReceiveResult(int code,Bundle data){
                if(finished||nativePicker)return;
                if(code==RESULT_OK)confirm(SystemClock.uptimeMillis()+2000);
                else fallback();
            }
        };
        Intent intent=new Intent(AospWallpaperProtocol.ACTION).setPackage("android")
            .putExtra(AospWallpaperProtocol.EXTRA_COMPONENT,component).putExtra(AospWallpaperProtocol.EXTRA_RESULT,reply);
        try{sendBroadcast(intent,null,BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
            handler.postDelayed(()->{if(!finished&&!nativePicker)fallback();},3000);
        }catch(RuntimeException failure){fallback();}
    }
    private void confirm(long deadline){
        if(finished||nativePicker)return;
        try{
            WallpaperManager manager=WallpaperManager.getInstance(this);
            WallpaperInfo home=manager.getWallpaperInfo();WallpaperInfo lock=AppliedWallpaper.lock(manager);
            if(home!=null&&lock!=null&&component.equals(home.getComponent())&&component.equals(lock.getComponent())){
                finished=true;handler.removeCallbacksAndMessages(null);setResult(RESULT_OK);finish();return;
            }
        }catch(RuntimeException ignored){}
        if(SystemClock.uptimeMillis()<deadline)handler.postDelayed(()->confirm(deadline),100);
        else fallback();
    }
    private void fallback(){
        if(finished||nativePicker)return;
        nativePicker=true;handler.removeCallbacksAndMessages(null);
        try{reliable=WallpaperPicker.open(this,component,1);}catch(RuntimeException unavailable){finish();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=1||finished)return;
        try{if(WallpaperPicker.applied(WallpaperManager.getInstance(this),component,result,reliable,oldHome,oldLock))setResult(RESULT_OK);}
        catch(RuntimeException ignored){}
        finished=true;finish();
    }
    @Override public void onDestroy(){finished=true;handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
