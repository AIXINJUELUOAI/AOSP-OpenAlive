package org.aliveclean;

import android.app.WallpaperColors;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.*;
import android.util.Base64;

/** Small, private DE color metadata only; never a captured image or a system wallpaper replacement. */
final class WallpaperPaletteCache {
    private static SharedPreferences preferences(Context context,String key){
        String source=key.startsWith("xiaomi:")?key.split(":")[1]:"clean";
        return AppliedSceneStore.runtime(context).getSharedPreferences("wallpaper.palette."+source,0);
    }
    static WallpaperColors load(Context context,String key){
        try{SharedPreferences p=preferences(context,key);
        if(p.getInt("sdk",0)!=Build.VERSION.SDK_INT)return null;
        String value=p.getString(key,"");if(value.isEmpty())return null;
        Parcel parcel=Parcel.obtain();
        try{byte[] bytes=Base64.decode(value,Base64.NO_WRAP);if(bytes.length>32768)return null;parcel.unmarshall(bytes,0,bytes.length);parcel.setDataPosition(0);return WallpaperColors.CREATOR.createFromParcel(parcel);}
        catch(RuntimeException invalid){return null;}finally{parcel.recycle();}}catch(RuntimeException unavailable){return null;}
    }
    static void save(Context context,String key,WallpaperColors colors){
        Parcel parcel=Parcel.obtain();try{colors.writeToParcel(parcel,0);byte[] bytes=parcel.marshall();if(bytes.length<=32768)preferences(context,key).edit().clear().putInt("sdk",Build.VERSION.SDK_INT).putString(key,Base64.encodeToString(bytes,Base64.NO_WRAP)).apply();}catch(RuntimeException unavailable){android.util.Log.w("AliveClean","Palette cache unavailable",unavailable);}finally{parcel.recycle();}
    }
    private WallpaperPaletteCache(){}
}
