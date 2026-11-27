# Run the actual private Host gates; fixtures supply only Android state and reflection fields.
from pathlib import Path
import os,subprocess
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/unlock-decoration-check';OUT.mkdir(parents=True,exist_ok=True)
JAVA=Path(os.environ['JAVA_HOME'])/'bin';EXE='.exe' if os.name=='nt' else ''
SDK=Path(os.environ['ANDROID_HOME']);android=SDK/'platforms/android-35/android.jar'
release=ROOT/'build/release';xposed=release/'xposed-api-82.jar'
production=OUT/'production';production.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,[android,xposed,release/'classes']))
subprocess.run([str(JAVA/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-cp',cp,'-d',str(production),str(ROOT/'app/java/org/aliveclean/AospSleepHandoff.java'),str(ROOT/'app/java/org/aliveclean/AospVisualContent.java')],check=True)
FILES={
'android/os/Looper.java':'package android.os;public class Looper {static final Looper MAIN=new Looper();public static Looper myLooper(){return MAIN;}public static Looper getMainLooper(){return MAIN;}}',
'android/os/SystemClock.java':'package android.os;public class SystemClock {public static long now=1000;public static long uptimeMillis(){return now;}}',
'android/os/Handler.java':'package android.os;public class Handler {public int posts;public long delay;public boolean post(Runnable r){posts++;return true;}public boolean postDelayed(Runnable r,long d){delay=d;return true;}public void removeCallbacks(Runnable r){}}',
'android/os/Process.java':'package android.os;public class Process {public static int myUid(){return 1000;}}',
'android/os/PowerManager.java':'package android.os;public class PowerManager {public boolean interactive=true;public boolean isInteractive(){return interactive;}}',
'android/content/Context.java':'package android.content;public class Context {public android.os.PowerManager power=new android.os.PowerManager();public <T>T getSystemService(Class<T> c){return c.cast(power);}}',
'android/view/Display.java':'package android.view;public class Display {public static final int DEFAULT_DISPLAY=0,STATE_ON=2,STATE_DOZE=3;public int id,rotation,state=STATE_ON;public int getDisplayId(){return id;}public int getRotation(){return rotation;}public int getState(){return state;}}',
'android/view/View.java':'''package android.view;public class View {
 public boolean attached=true;public int width=1080,height=2400;public Display display=new Display();public android.content.Context context=new android.content.Context();public View root=this;
 public boolean isAttachedToWindow(){return attached;}public Display getDisplay(){return display;}public int getWidth(){return width;}public int getHeight(){return height;}public View getRootView(){return root;}public android.content.Context getContext(){return context;}
}''',
'org/aliveclean/UnlockDecorationTest.java':'''package org.aliveclean;
import java.lang.reflect.*;import java.lang.ref.WeakReference;import android.view.*;import android.os.*;
public class UnlockDecorationTest {
 public static class Guard {public boolean showing=true,occluded,going,fading,bouncer,expanded;}
 public static class Interactor {public Object repository=new Object();}
 public static class Depth {public Interactor interactor=new Interactor();}
 public static class Listener {public Depth depth=new Depth();}
 public static class Owner {public View view=new View();public Guard guard=new Guard(),state=new Guard();public Listener listener=new Listener();public int flags=123;}
 static class Selection implements AospSleepHandoff.Selection {Object current;public Object token(Object r){return current;}public int uid(Object r){return 10123;}public void changes(Runnable r){}}
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("decoration "+checks);}
 static Class<?> host;static Object h;static Owner owner=new Owner();static Selection selection=new Selection();
 static Field field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static void set(String n,Object v)throws Exception{field(host,n).set(h,v);}
 static boolean call(String n)throws Exception{Method m=host.getDeclaredMethod(n);m.setAccessible(true);return (Boolean)m.invoke(h);}
 public static void main(String[] args)throws Exception {
  host=Class.forName("org.aliveclean.AospSleepHandoff$Host");Field u=field(sun.misc.Unsafe.class,"theUnsafe");h=((sun.misc.Unsafe)u.get(null)).allocateInstance(host);
  Object token=new AospSystemUi.MatchToken(new Object(),null,new Object(),10123,7,-1);selection.current=token;
  set("selection",selection);set("identity",token);set("window",new WeakReference<Object>(owner));set("root",field(Owner.class,"view"));
  set("keyguard",field(Owner.class,"guard"));set("state",field(Owner.class,"state"));
  for(String n:new String[]{"showing","occluded","going","fading","bouncer"})set(n,field(Guard.class,n));
  set("stateShowing",field(Guard.class,"showing"));set("stateOccluded",field(Guard.class,"occluded"));set("stateGoing",field(Guard.class,"going"));set("stateBouncer",field(Guard.class,"bouncer"));set("stateExpanded",field(Guard.class,"expanded"));
  set("depth",field(Owner.class,"listener"));set("depthOwner",field(Listener.class,"depth"));set("wallpapers",field(Depth.class,"interactor"));set("repository",field(Interactor.class,"repository"));
  set("enabled",true);set("active",true);set("waking",true);set("ready",true);set("expires",3500L);set("width",1080);set("height",2400);set("rotation",0);
  Handler main=new Handler();set("main",main);
  check(call("visualSafe"));check(call("rippleSafe"));
  owner.guard.going=true;check(!call("visualSafe"));check(call("rippleSafe"));
  owner.state.showing=false;owner.guard.showing=false;owner.guard.fading=true;owner.state.going=true;check(!call("visualSafe"));check(call("rippleSafe"));
  Method layout=host.getDeclaredMethod("beforeLayout",Object.class);layout.setAccessible(true);layout.invoke(h,owner);check(main.posts==0);check(owner.flags==123);
  owner.view.display.rotation=1;check(!call("rippleSafe"));check(!call("visualSafe"));layout.invoke(h,owner);check(main.posts==1);owner.view.display.rotation=0;
  owner.view.width=2400;check(!call("rippleSafe"));owner.view.width=1080;
  owner.view.display.id=1;check(!call("rippleSafe"));owner.view.display.id=0;
  owner.view.attached=false;check(!call("rippleSafe"));owner.view.attached=true;
  owner.view.context.power.interactive=false;check(!call("rippleSafe"));owner.view.context.power.interactive=true;
  owner.view.display.state=1;check(!call("rippleSafe"));owner.view.display.state=Display.STATE_ON;
  owner.guard.bouncer=true;check(!call("rippleSafe"));owner.guard.bouncer=false;
  owner.state.bouncer=true;check(!call("rippleSafe"));owner.state.bouncer=false;
  owner.guard.occluded=true;check(!call("rippleSafe"));owner.guard.occluded=false;
  owner.state.occluded=true;check(!call("rippleSafe"));owner.state.occluded=false;
  selection.current=new AospSystemUi.MatchToken(new Object(),null,new Object(),10123,7,-1);check(!call("rippleSafe"));selection.current=token;
  SystemClock.now=3499;check(call("rippleSafe"));SystemClock.now=3500;check(!call("rippleSafe"));SystemClock.now=1000;
  set("active",false);check(!call("rippleSafe"));set("active",true);set("enabled",false);check(!call("rippleSafe"));
  set("enabled",true);set("active",false);set("wakeContentRoot",new WeakReference<View>(null));
  int[] repaints={0};set("wakeContentRelease",(Runnable)()->{});set("contentRefresh",(Runnable)()->repaints[0]++);
  Method arm=host.getDeclaredMethod("armWakeContent");arm.setAccessible(true);arm.invoke(h);
  check(main.delay==2500);check(field(host,"wakeContentUntil").getLong(h)==3500);check(call("wakeContentHidden"));
  // Ending visual takeover and rotating back into an app must not re-expose the outgoing clock.
  owner.view.display.rotation=1;owner.view.width=2400;owner.view.height=1080;
  check(!call("visualSafe"));check(call("wakeContentHidden"));
  owner.guard.showing=owner.state.showing=true;owner.guard.going=owner.guard.fading=owner.state.going=false;
  check(!call("wakeContentHidden")); // A fully shown lockscreen keeps its system clock.
  owner.guard.going=true;check(call("wakeContentHidden"));
  owner.state.showing=false;owner.state.expanded=true;check(!call("wakeContentHidden"));
  owner.state.expanded=false;check(call("wakeContentHidden"));
  set("stateExpanded",null);check(!call("wakeContentHidden"));set("stateExpanded",field(Guard.class,"expanded"));check(call("wakeContentHidden"));
  owner.state.showing=true;
  owner.guard.bouncer=true;check(!call("wakeContentHidden"));owner.guard.bouncer=false;
  owner.state.bouncer=true;check(!call("wakeContentHidden"));owner.state.bouncer=false;
  selection.current=new AospSystemUi.MatchToken(new Object(),null,new Object(),10123,7,-1);check(!call("wakeContentHidden"));selection.current=token;
  owner.view.root=new View();check(!call("wakeContentHidden"));owner.view.root=owner.view;
  owner.view.attached=false;check(!call("wakeContentHidden"));owner.view.attached=true;
  owner.view.display.id=1;check(!call("wakeContentHidden"));owner.view.display.id=0;
  owner.view.context.power.interactive=false;check(!call("wakeContentHidden"));owner.view.context.power.interactive=true;
  owner.view.display.state=3;check(!call("wakeContentHidden"));owner.view.display.state=Display.STATE_ON;
  SystemClock.now=3499;check(call("wakeContentHidden"));SystemClock.now=3500;check(!call("wakeContentHidden"));SystemClock.now=1000;
  set("enabled",false);check(!call("wakeContentHidden"));set("enabled",true);
  selection.current=new AospSystemUi.MatchToken(new Object(),null,new Object(),110123,7,-1);arm.invoke(h);check(!call("wakeContentHidden"));
  check(field(host,"wakeContentUntil").getLong(h)==0);
  selection.current=token;arm.invoke(h);check(call("wakeContentHidden"));int before=repaints[0];
  Method release=host.getDeclaredMethod("clearWakeContent");release.setAccessible(true);release.invoke(h);
  check(!call("wakeContentHidden"));check(field(host,"wakeContentUntil").getLong(h)==0);check(repaints[0]>before);
  System.out.println("DIRECT_UNLOCK_DECORATION_OK checks="+checks);
 }
}'''}
sources=[]
for name,body in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');sources.append(p)
fixture=OUT/'fixture';fixture.mkdir(exist_ok=True)
cp=os.pathsep.join(map(str,[production,release/'classes',android,xposed]))
subprocess.run([str(JAVA/('javac'+EXE)),'-encoding','UTF-8','-cp',cp,'-d',str(fixture),*map(str,sources)],check=True)
subprocess.run([str(JAVA/('java'+EXE)),'-cp',str(fixture)+os.pathsep+cp,'org.aliveclean.UnlockDecorationTest'],check=True)
