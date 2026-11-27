// SPDX-License-Identifier: Apache-2.0
// Direct Boot publication follows NativeComplements 320a35c; see assets/licenses/nativecomplements.
package org.aliveclean;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import android.util.AtomicFile;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.MessageDigest;
import java.util.*;

/** Publish only the selected scene and its immutable user assets before first unlock. */
final class AppliedSceneStore {
    private static final String READY="direct_boot_ready";
    static Context runtime(Context c){return c.isDeviceProtectedStorage()?c:c.createDeviceProtectedStorageContext();}
    private static Context credential(Context c){
        Context source=c.isDeviceProtectedStorage()?c.getApplicationContext():c;
        if(source==null||source.isDeviceProtectedStorage())throw new IllegalStateException("Credential context unavailable");
        return source;
    }
    static boolean unlocked(Context c){UserManager u=c.getSystemService(UserManager.class);return u!=null&&u.isUserUnlocked();}
    static boolean ready(Context c){return runtime(c).getSharedPreferences(SceneOptions.APPLIED,0).getBoolean(READY,false);}
    static SharedPreferences preferences(Context c){
        if(ready(c)||!unlocked(c))return runtime(c).getSharedPreferences(SceneOptions.APPLIED,0);
        return credential(c).getSharedPreferences(SceneOptions.APPLIED,0);
    }
    /** Upgrade migration never touches CE data until this user is unlocked. */
    static synchronized boolean prepare(Context c)throws IOException {
        if(ready(c))return true;
        if(!unlocked(c))return false;
        SharedPreferences old=credential(c).getSharedPreferences(SceneOptions.APPLIED,0);
        if(old.getAll().isEmpty())return false;
        return publish(c,new SceneOptions(old));
    }
    static synchronized boolean publish(Context c,SceneOptions snapshot)throws IOException {
        if(!unlocked(c))throw new IOException("Unlock before applying wallpaper");
        Context source=credential(c),target=runtime(c);
        for(String name:resources(snapshot)){
            File from=child(source.getFilesDir(),name),to=child(target.getFilesDir(),name);
            if(!from.exists()&&name.equals("photo"))continue; // Existing built-in fallback has no private file.
            if(!Files.isRegularFile(from.toPath(),LinkOption.NOFOLLOW_LINKS)||from.length()<1||from.length()>256L*1024*1024)
                throw new IOException("Invalid applied wallpaper asset");
            if(to.exists()){
                if(!Files.isRegularFile(to.toPath(),LinkOption.NOFOLLOW_LINKS)||!Arrays.equals(hash(from),hash(to)))
                    throw new IOException("Applied asset name changed; select the image again");
                continue;
            }
            AtomicFile copy=new AtomicFile(to);FileOutputStream out=null;
            try{
                out=copy.startWrite();try(InputStream in=new FileInputStream(from)){byte[] bytes=new byte[32768];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);}
                out.getFD().sync();copy.finishWrite(out);out=null;
            }catch(IOException failure){if(out!=null)copy.failWrite(out);throw failure;}
            if(!Arrays.equals(hash(from),hash(to)))throw new IOException("Applied asset copy mismatch");
        }
        // All assets exist before the one complete preference transaction is announced.
        return snapshot.edit(target.getSharedPreferences(SceneOptions.APPLIED,0)).putBoolean(READY,true).commit();
    }
    private static Set<String> resources(SceneOptions s){
        Set<String> names=new LinkedHashSet<>();
        if(s.cosmic!=0)return names; // The dynamic-wallpaper assets are inside the installed APK.
        if(s.vivo!=null){
            names.addAll(s.vivo.photos);names.addAll(s.vivo.rasterVideos);
            names.add(s.vivo.paint);names.add(s.vivo.subject);names.add(s.vivo.video);names.add(s.vivo.videoFirstFrame);
            names.remove("");return names;
        }
        names.add(s.photo);if(!s.followLock)names.add(s.homePhoto);if(s.pairedFrame())names.add(s.framePhoto);return names;
    }
    private static File child(File parent,String name)throws IOException {
        if(name==null||!name.matches("[A-Za-z0-9._-]+")||name.equals(".")||name.equals(".."))throw new IOException("Invalid asset name");
        File file=new File(parent,name);
        if(!file.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile()))throw new IOException("Asset outside private directory");
        return file;
    }
    private static byte[] hash(File file)throws IOException {
        try{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}return digest.digest();}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
}
