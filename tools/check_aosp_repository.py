# Exercise the production repository accessor against the three verified host ABI shapes.
# These JVM fixtures validate reflection and selection gates, not ROM/device behavior.
# Historical inputs: NativeComplements a2e9d739 (LOS24), 9cadafa6 (PixelUI QPR2).
from pathlib import Path
import os, subprocess
ROOT = Path(__file__).resolve().parents[1]
JAVA = Path(os.environ['JAVA_HOME']) / 'bin'
EXE = '.exe' if os.name == 'nt' else ''

def run_case(label, mode, interface, qpr2):
    out = ROOT / 'build/aosp-repository-check' / label
    files = {}
    def add(name, body):
        package, simple = name.rsplit('.', 1)
        files[name.replace('.', '/') + '.java'] = 'package ' + package + ';' + body
    add('android.content.pm.UserInfo', 'public class UserInfo {public int id;}')
    add('android.content.pm.ApplicationInfo', 'public class ApplicationInfo {public int uid=10123;}')
    add('android.content.pm.PackageManager', 'public class PackageManager {public ApplicationInfo getApplicationInfoAsUser(String p,int f,int u){return new ApplicationInfo();}}')
    add('android.content.Context', 'public class Context {public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}}')
    add('android.os.Process', 'public class Process {public static int myUid(){return 1000;}}')
    add('android.app.WallpaperInfo', 'public class WallpaperInfo {public boolean supportsAmbientMode(){return true;}public String getServiceName(){return "org.aliveclean.CleanWallpaper";}}')
    add('android.app.WallpaperManager', 'public class WallpaperManager {public static final int FLAG_LOCK=2,FLAG_SYSTEM=1;public int id=7;public WallpaperInfo getWallpaperInfo(int w,int u){return w==2?null:new WallpaperInfo();}public int getWallpaperIdForUser(int w,int u){return w==2?-1:id;}}')
    add('kotlin.coroutines.CoroutineContext', 'public interface CoroutineContext {}')
    add('kotlinx.coroutines.CoroutineScope', 'public interface CoroutineScope {}')
    add('kotlinx.coroutines.CoroutineDispatcher', 'public class CoroutineDispatcher implements kotlin.coroutines.CoroutineContext {}')
    add('kotlin.jvm.functions.Function5', 'public interface Function5 {Object invoke(Object a,Object b,Object c,Object d,Object e);}')
    add('kotlinx.coroutines.flow.Flow', 'public interface Flow {}')
    add('kotlinx.coroutines.flow.StateFlow', 'public interface StateFlow extends Flow {Object getValue();}')
    add('kotlinx.coroutines.flow.ReadonlyStateFlow', 'public class ReadonlyStateFlow implements StateFlow {public Object value;public Object getValue(){return value;}}')
    add('kotlinx.coroutines.flow.Combined', 'public class Combined implements Flow {public static kotlin.jvm.functions.Function5 transform;}')
    combine = 'public static Combined combine(Flow a,Flow b,Flow c,Flow d,kotlin.jvm.functions.Function5 f){Combined.transform=f;return new Combined();}'
    flowon = 'public static Flow flowOn(Flow f,kotlin.coroutines.CoroutineContext c){return f;}'
    if qpr2:
        add('kotlinx.coroutines.flow.FlowKt__ZipKt', 'public class FlowKt__ZipKt {'+combine+'}')
        add('kotlinx.coroutines.flow.FlowKt__ContextKt', 'public class FlowKt__ContextKt {'+flowon+'}')
    else:
        add('kotlinx.coroutines.flow.FlowKt', 'public class FlowKt {'+combine+flowon+'}')
    base = 'com.android.systemui.'
    add(base+'broadcast.BroadcastDispatcher', 'public class BroadcastDispatcher {}')
    add(base+'common.ui.domain.interactor.ConfigurationInteractor', 'public interface ConfigurationInteractor {}')
    add(base+'common.ui.domain.interactor.ConfigurationInteractorImpl', 'public class ConfigurationInteractorImpl implements ConfigurationInteractor {}')
    signature = ['int d,int u,String n','int d,String n,int u','String n,int d,int u'][mode]
    add(base+'util.settings.UserSettingsProxy', 'public class UserSettingsProxy {public int enabled=1;public int getIntForUser('+signature+'){if(d!=0||u!=0||!n.equals("doze_always_on"))throw new IllegalArgumentException();return enabled;}}')
    add(base+'util.settings.SecureSettings', 'public class SecureSettings extends UserSettingsProxy {}')
    add(base+'user.data.repository.UserRepository', 'public interface UserRepository {}')
    add(base+'user.data.repository.UserRepositoryImpl', 'public class UserRepositoryImpl implements UserRepository {public kotlinx.coroutines.flow.ReadonlyStateFlow selectedUser=new kotlinx.coroutines.flow.ReadonlyStateFlow();}')
    add(base+'user.data.model.SelectionStatus', 'public enum SelectionStatus {SELECTION_COMPLETE,IN_PROGRESS}')
    add(base+'user.data.model.SelectedUserModel', 'public class SelectedUserModel {public android.content.pm.UserInfo userInfo=new android.content.pm.UserInfo();public SelectionStatus selectionStatus=SelectionStatus.SELECTION_COMPLETE;}')
    repo = base+'wallpapers.data.repository.'
    add(repo+'WallpaperRepository', 'public interface WallpaperRepository {}')
    config = base+'common.ui.domain.interactor.ConfigurationInteractor'+('' if interface else 'Impl')
    lock = 'public kotlinx.coroutines.flow.Flow wallpaperChanged=new kotlinx.coroutines.flow.Combined();' if qpr2 else 'public kotlinx.coroutines.flow.ReadonlyStateFlow lockscreenWallpaperInfo=new kotlinx.coroutines.flow.ReadonlyStateFlow();'
    add(repo+'WallpaperRepositoryImpl', 'public class WallpaperRepositoryImpl implements WallpaperRepository {'+lock+'''
public kotlinx.coroutines.flow.Flow wallpaperSupportsAmbientMode=new kotlinx.coroutines.flow.Combined();
public kotlinx.coroutines.flow.ReadonlyStateFlow wallpaperInfo=new kotlinx.coroutines.flow.ReadonlyStateFlow();
public com.android.systemui.util.settings.SecureSettings secureSettings=new com.android.systemui.util.settings.SecureSettings();
public android.app.WallpaperManager wallpaperManager=new android.app.WallpaperManager();
public kotlinx.coroutines.CoroutineDispatcher bgDispatcher=new kotlinx.coroutines.CoroutineDispatcher();
public WallpaperRepositoryImpl(kotlinx.coroutines.CoroutineScope a,kotlinx.coroutines.CoroutineDispatcher b,com.android.systemui.broadcast.BroadcastDispatcher c,com.android.systemui.user.data.repository.UserRepository d,android.app.WallpaperManager e,android.content.Context f,com.android.systemui.util.settings.SecureSettings g,'''+config+''' h){}
}''')
    add(base+'wallpapers.domain.interactor.WallpaperInteractor', 'public class WallpaperInteractor {public '+repo+('WallpaperRepository' if interface else 'WallpaperRepositoryImpl')+' wallpaperRepository;}')
    add('de.robv.android.xposed.XC_MethodHook', 'public class XC_MethodHook {protected void afterHookedMethod(MethodHookParam p)throws Throwable {}public static class MethodHookParam {public Object thisObject;public Object[] args;public boolean hasThrowable(){return false;}}}')
    add('de.robv.android.xposed.XposedBridge', 'public class XposedBridge {public static void log(String s){}}')
    add('org.aliveclean.AospAmbientAccess', 'class AospAmbientAccess {static void deoptimize(java.lang.reflect.Member m){}static void hook(java.lang.reflect.Member m,de.robv.android.xposed.XC_MethodHook h){}}')
    add('org.aliveclean.AospSleepHandoff', 'class AospSleepHandoff {interface Selection {void changes(Runnable r);int uid(Object r);Object token(Object r);}static void install(ClassLoader l,Selection a,java.util.function.Consumer<String> c){}}')
    add('org.aliveclean.AospClockTracker', 'class AospClockTracker {static void install(ClassLoader l,java.util.function.BooleanSupplier a,java.util.function.Consumer<String> c){}}')
    add('org.aliveclean.AospDozeBlur', 'class AospDozeBlur {static void install(ClassLoader l,AospSystemUi.Access a,java.util.function.Consumer<String> c){}}')
    add('org.aliveclean.AospColorDelivery', 'class AospColorDelivery {static void install(ClassLoader l,java.util.function.Consumer<String> c){}static void connect(android.content.Context a,java.util.function.Consumer<String> c){}}')
    add('org.aliveclean.AppliedWallpaper', 'class AppliedWallpaper {static boolean own=true;static boolean ambient(android.app.WallpaperInfo i,boolean b){return own&&b;}}')
    add('org.aliveclean.RepositoryTest', '''
import com.android.systemui.wallpapers.data.repository.*;
import com.android.systemui.user.data.repository.*;
import com.android.systemui.user.data.model.*;
import kotlinx.coroutines.flow.*;
public class RepositoryTest {
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args)throws Exception {
  ClassLoader l=RepositoryTest.class.getClassLoader();AospSystemUi.Access a=new AospSystemUi.Access(l);
  check(a.settingMode=='''+str(mode)+''');check(a.lockIsState=='''+str(not qpr2).lower()+''');
  check(AospSystemUi.repositoryField(l,com.android.systemui.wallpapers.domain.interactor.WallpaperInteractor.class,"wallpaperRepository")!=null);
  WallpaperRepositoryImpl r=(WallpaperRepositoryImpl)a.constructor.newInstance(new Object[8]);
  UserRepositoryImpl users=new UserRepositoryImpl();SelectedUserModel model=new SelectedUserModel();users.selectedUser.value=model;
  Object home=new Object();r.wallpaperInfo.value=home;
  a.project(r,users,new android.content.Context());check(r.wallpaperSupportsAmbientMode instanceof Combined);
  Object lock=null;check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.TRUE);
  check(a.token(r)!=null);check(a.uid(r)==10123);check(a.clockEligible());check(a.ambientToken(r)!=null);
  AppliedWallpaper.own=false;check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.FALSE);check(a.token(r)==null);check(!a.clockEligible());
  AppliedWallpaper.own=true;r.secureSettings.enabled=0;check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.FALSE);
  r.secureSettings.enabled=1;model.selectionStatus=SelectionStatus.IN_PROGRESS;check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.FALSE);
  model.selectionStatus=SelectionStatus.SELECTION_COMPLETE;r.wallpaperManager.id=0;check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.FALSE);
  r.wallpaperManager.id=7;check(Combined.transform.invoke(false,lock,new Object(),model,null)==Boolean.FALSE);
  check(Combined.transform.invoke(false,lock,home,model,null)==Boolean.TRUE);users.selectedUser.value=new SelectedUserModel();check(a.token(r)==null);check(!a.clockEligible());
  System.out.println("REPOSITORY_ABI_OK '''+label+''' checks="+checks);
 }
}''')
    sources = []
    for name, source in files.items():
        p = out/'src'/name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(source, encoding='utf-8')
        sources.append(p)
    classes=out/'classes';classes.mkdir(parents=True,exist_ok=True)
    sources.append(ROOT/'app/java/org/aliveclean/AospSystemUi.java')
    subprocess.run([str(JAVA/('javac'+EXE)), '-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,sources)],check=True)
    subprocess.run([str(JAVA/('java'+EXE)),'-cp',str(classes),'org.aliveclean.RepositoryTest'],check=True)

for case in [('PixelOS',0,False,False),('LineageOS24',2,True,False),('PixelUI-QPR2',1,False,True)]:
    run_case(*case)
