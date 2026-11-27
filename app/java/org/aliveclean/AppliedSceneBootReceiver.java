// SPDX-License-Identifier: Apache-2.0
package org.aliveclean;

import android.content.*;

/** Migrate after an unlocked upgrade/boot; never selects or rebinds a wallpaper. */
public final class AppliedSceneBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        String action=intent.getAction();
        if(!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)&&!Intent.ACTION_BOOT_COMPLETED.equals(action)&&!Intent.ACTION_USER_UNLOCKED.equals(action))return;
        PendingResult pending=goAsync();
        new Thread(()->{try{AppliedSceneStore.prepare(context);}catch(Exception failure){android.util.Log.w("AliveClean","Applied scene preparation failed",failure);}finally{pending.finish();}},"AliveBootPrepare").start();
    }
}
