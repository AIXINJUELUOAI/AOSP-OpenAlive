// SPDX-License-Identifier: Apache-2.0
package org.aliveclean;

import android.app.BroadcastOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Process;
import java.util.function.Consumer;

/** Explicit, sender-attributed delivery; unlike wallpaper commands this does not require a wallpaperTarget window. */
public final class AospHandoffTransport {
    static final String ACTION_LAYOUT="org.aliveclean.aosp.CLOCK_LAYOUT";
    private static final String ACTION="org.aliveclean.aosp.HANDOFF";
    private static final String SYSTEM_UI="com.android.systemui";
    private AospHandoffTransport() {}
    public static final class Envelope { final String action;final Bundle extras;Envelope(String a,Bundle b){action=a;extras=b;} }
    static boolean acceptsSender(int ownUid,int expected,int sent,String sentPackage){
        return expected>=0&&expected/100000==ownUid/100000&&sent==expected&&SYSTEM_UI.equals(sentPackage);
    }
    public static void send(Context context,String action,Bundle extras){
        Intent intent=new Intent(ACTION).setPackage("org.aliveclean").addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra("command",action).putExtra("payload",extras);
        context.sendBroadcast(intent,null,identityOptions());
    }
    static Bundle identityOptions(){
        BroadcastOptions options=BroadcastOptions.makeBasic();try{BroadcastOptions.class.getMethod("setShareIdentityEnabled",boolean.class).invoke(options,true);}catch(Exception unavailable){throw new IllegalStateException(unavailable);}
        return options.toBundle();
    }
    static int sentUid(BroadcastReceiver r){try{return (Integer)BroadcastReceiver.class.getMethod("getSentFromUid").invoke(r);}catch(Exception unknown){return -1;}}
    static String sentPackage(BroadcastReceiver r){try{return (String)BroadcastReceiver.class.getMethod("getSentFromPackage").invoke(r);}catch(Exception unknown){return null;}}
    public static BroadcastReceiver install(Context context,Consumer<Envelope> receive){
        final int expected;
        try{expected=context.getPackageManager().getApplicationInfo(SYSTEM_UI,0).uid;}
        catch(android.content.pm.PackageManager.NameNotFoundException absent){return null;}
        if(expected/100000!=Process.myUid()/100000)return null;
        BroadcastReceiver receiver=new BroadcastReceiver(){
            @Override public void onReceive(Context ignored,Intent intent){
                if(!acceptsSender(Process.myUid(),expected,sentUid(this),sentPackage(this))||!ACTION.equals(intent.getAction()))return;
                try{
                    String command=intent.getStringExtra("command");
                    if(!AospSleepHandoff.ACTION_PREPARE.equals(command)&&!AospSleepHandoff.ACTION_PREPARE_WAKE.equals(command)
                            &&!AospSleepHandoff.ACTION_CANCEL.equals(command)&&!ACTION_LAYOUT.equals(command))return;
                    Bundle extras=intent.getBundleExtra("payload");
                    if(extras!=null)receive.accept(new Envelope(command,extras));
                }catch(RuntimeException malformed){/* An invalid message never changes the Engine's current episode. */}
            }
        };
        context.registerReceiver(receiver,new IntentFilter(ACTION),Context.RECEIVER_EXPORTED);
        return receiver;
    }
}
