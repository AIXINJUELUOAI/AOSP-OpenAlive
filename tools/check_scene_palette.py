# Exercise production createScene registration before GPU/vendor boundaries, without device data.
from pathlib import Path
import os,subprocess
ROOT=Path(__file__).resolve().parents[1];OUT=ROOT/'build/scene-palette-check'
JAVA=Path(os.environ['JAVA_HOME'])/'bin';EXE='.exe' if os.name=='nt' else ''
SDK=Path(os.environ['ANDROID_HOME']);release=ROOT/'build/release'
FILES={
'android/app/WallpaperColors.java':'package android.app;public class WallpaperColors {}',
'org/aliveclean/PortraitSurface.java':'''package org.aliveclean;import java.util.function.Consumer;import android.app.WallpaperColors;
class PortraitSurface {int calls;long revision;Consumer<WallpaperColors> callback;void colors(long r,Consumer<WallpaperColors> c){calls++;revision=r;callback=c;}}''',
'org/aliveclean/NativeScene.java':'''package org.aliveclean;class NativeScene {static long create(int w,int h,int m,int a,int l,int home){throw new IllegalStateException("fixture GPU boundary");}}''',
'org/aliveclean/VivoEngineRuntime.java':'''package org.aliveclean;class VivoEngineRuntime {static java.util.concurrent.Future<VivoEngineRuntime> prepare(android.content.Context c){throw new IllegalStateException("fixture vendor boundary");}}''',
'org/aliveclean/ScenePaletteTest.java':'''package org.aliveclean;
import java.lang.reflect.*;import java.util.function.BiConsumer;import android.app.WallpaperColors;
public class ScenePaletteTest {
 static sun.misc.Unsafe unsafe;static int checks;static SceneOptions delivered;static WallpaperColors published;
 static void check(boolean b){checks++;if(!b)throw new AssertionError("scene palette "+checks);}
 static Field field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static void sample(int cosmic,int aod,int vivo,boolean preview,boolean relay)throws Exception {
  RenderLoop loop=(RenderLoop)unsafe.allocateInstance(RenderLoop.class);SceneOptions options=(SceneOptions)unsafe.allocateInstance(SceneOptions.class);
  field(SceneOptions.class,"revision").setLong(options,1000+checks);field(SceneOptions.class,"cosmic").setInt(options,cosmic);field(SceneOptions.class,"aod").setInt(options,aod);
  if(vivo!=0){VivoOptions v=(VivoOptions)unsafe.allocateInstance(VivoOptions.class);v.family=vivo;field(SceneOptions.class,"vivo").set(options,v);}
  PortraitSurface output=new PortraitSurface();if(relay)field(RenderLoop.class,"output").set(loop,output);field(RenderLoop.class,"preview").setBoolean(loop,preview);
  field(RenderLoop.class,"colorListener").set(loop,(BiConsumer<SceneOptions,WallpaperColors>)(o,c)->{delivered=o;published=c;});
  Method create=RenderLoop.class.getDeclaredMethod("createScene",SceneOptions.class);create.setAccessible(true);
  try{create.invoke(loop,options);throw new AssertionError("GPU boundary not reached");}catch(InvocationTargetException expected){check(expected.getCause()!=null);}
  if(preview||!relay){check(output.calls==0);return;}
  check(output.calls==1);check(output.revision==options.revision);check(output.callback!=null);
  WallpaperColors color=new WallpaperColors();output.callback.accept(color);check(delivered==options);check(published==color);
 }
 public static void main(String[] args)throws Exception {
  Field f=field(sun.misc.Unsafe.class,"theUnsafe");unsafe=(sun.misc.Unsafe)f.get(null);
  for(int aod:new int[]{0,1,2,3,4,5,101})sample(0,aod,0,false,true);
  for(int cosmic:new int[]{11,12,13,14,15,16,17,18,201,202,203,204,205,301,302,303,401,402,403,501,502,503})sample(cosmic,0,0,false,true);
  for(int vivo=1;vivo<=3;vivo++)sample(0,0,vivo,false,true);
  sample(0,0,0,true,true);sample(15,0,0,true,true);sample(0,0,0,false,false);
  System.out.println("ALL_SCENE_PALETTE_REGISTRATION_OK checks="+checks);
 }
}'''}
paths=[]
for name,body in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(p)
classes=OUT/'classes';classes.mkdir(parents=True,exist_ok=True)
cp=os.pathsep.join(map(str,[release/'classes',SDK/'platforms/android-35/android.jar',release/'xposed-api-82.jar']))
subprocess.run([str(JAVA/('javac'+EXE)),'-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,paths)],check=True)
subprocess.run([str(JAVA/('java'+EXE)),'-cp',str(classes)+os.pathsep+cp,'org.aliveclean.ScenePaletteTest'],check=True)
