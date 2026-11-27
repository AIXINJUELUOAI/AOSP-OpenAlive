# Verify independent texture tracks use one awake session rather than replaying after unlock.
from pathlib import Path
import os,subprocess
ROOT=Path(__file__).resolve().parents[1];OUT=ROOT/'build/texture-session-check'
JAVA=Path(os.environ['JAVA_HOME'])/'bin';EXE='.exe' if os.name=='nt' else ''
FILES={
'org/aliveclean/SceneMotion.java':'''package org.aliveclean;import java.util.*;
class SceneMotion {static final int GLASS=13,MASK=23;static final List<SceneMotion> created=new ArrayList<>();
 final float[] values=new float[60];int mode,changes;boolean active;
 SceneMotion(int w,int h,int mode,int a,int l,int home){this.mode=mode;created.add(this);}
 void change(int next){if(next!=mode){changes++;active=true;mode=next;}}void preserveMode(int next){mode=next;}
 void pause(boolean b){}void finish(){active=false;}boolean transitionActive(){return active;}void close(){}
}''',
'org/aliveclean/TextureSessionTest.java':'''package org.aliveclean;
public class TextureSessionTest {
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("texture session "+checks);}
 static void awake(){for(SceneMotion t:SceneMotion.created)check(t.mode!=0);}
 static int changes(){int n=0;for(SceneMotion t:SceneMotion.created)n+=t.changes;return n;}
 public static void main(String[] args){
  for(int lock=0;lock<6;lock++)for(int home=6;home<10;home++)for(int initial=0;initial<3;initial++){
   SceneMotion.created.clear();TextureMotion m=new TextureMotion(1080,2400,initial,lock,home);
   if(initial!=0)awake();
   m.change(0,false);for(SceneMotion t:SceneMotion.created)check(t.mode==0);check(!m.active());
   m.change(1,true);awake();m.finish();int n=changes();
   m.change(2,true);awake();check(changes()==n);check(!m.active());
   m.change(1,true);awake();check(changes()==n);check(!m.active());
   m.change(0,true);for(SceneMotion t:SceneMotion.created)check(t.mode==0);
   m.finish();check(!m.active());m.change(1,true);m.change(2,false);check(!m.active());m.close();
  }
  System.out.println("TEXTURE_WAKE_SESSION_OK checks="+checks);
 }
}'''}
paths=[]
for name,source in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');paths.append(p)
classes=OUT/'classes';classes.mkdir(parents=True,exist_ok=True)
paths.append(ROOT/'app/java/org/aliveclean/TextureMotion.java')
subprocess.run([str(JAVA/('javac'+EXE)),'-encoding','UTF-8','-source','8','-target','8','-d',str(classes),*map(str,paths)],check=True)
subprocess.run([str(JAVA/('java'+EXE)),'-cp',str(classes),'org.aliveclean.TextureSessionTest'],check=True)
