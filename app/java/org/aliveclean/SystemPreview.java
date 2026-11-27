package org.aliveclean;

import android.content.*;
import android.os.SystemClock;
import android.provider.Settings;

/** System previews use the applied scene; only an explicit editor apply owns a short draft lease. */
final class SystemPreview {
    static final String NAME="scene.system-preview";
    static void begin(Context context){
        SharedPreferences target=context.getSharedPreferences(NAME,0);
        new SceneOptions(context.getSharedPreferences(SceneOptions.DRAFT,0)).edit(target)
            .putLong("preview_until",SystemClock.uptimeMillis()+120000)
            .putInt("preview_boot",Settings.Global.getInt(context.getContentResolver(),"boot_count",-1)).commit();
    }
    static void end(Context context){context.getSharedPreferences(NAME,0).edit().remove("preview_until").apply();}
    static String source(Context context,boolean preview){
        if(preview&&AppliedSceneStore.unlocked(context)){
            SharedPreferences p=context.getSharedPreferences(NAME,0);long now=SystemClock.uptimeMillis(),until=p.getLong("preview_until",0);
            if(until>now&&until-now<=120000&&p.getInt("preview_boot",-2)==Settings.Global.getInt(context.getContentResolver(),"boot_count",-1))return NAME;
        }
        return SceneOptions.APPLIED;
    }
    private SystemPreview(){}
}
