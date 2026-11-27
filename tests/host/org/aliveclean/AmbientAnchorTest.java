package org.aliveclean;
public final class AmbientAnchorTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 static void close(float a,float b){check(Math.abs(a-b)<.00001f);}
 static AodRegion rect(int x,int y){return AodRegion.create(0,1000,2000,x-30,y-40,x+30,y+40);}
 public static void main(String[] args){
  AmbientAnchor anchor=new AmbientAnchor();close(anchor.centerY(),.45f);
  check(anchor.update(rect(500,300),0,1000,2000));close(anchor.centerY(),.45f);
  check(anchor.update(rect(503,308),0,1000,2000));close(anchor.sceneX(),0);close(anchor.centerY(),.454f);
  check(!anchor.update(rect(600,900),1,1000,2000));close(anchor.centerY(),.454f);
  check(!anchor.update(rect(600,900),0,2000,1000));close(anchor.centerY(),.454f);
  for(int y=40;y<1960;y++){check(anchor.update(rect(500,y),0,1000,2000));check(anchor.centerY()>=.35f&&anchor.centerY()<=.65f);close(anchor.sceneY(),.5f-anchor.centerY());}
  anchor.update(rect(500,40),0,1000,2000);close(anchor.centerY(),.35f);anchor.update(rect(500,1500),0,1000,2000);close(anchor.centerY(),.65f);
  check(!anchor.update(null,0,1000,2000));
  // Follow the native path back to its origin; never generate a sweep through the full allowed range.
  anchor.update(rect(500,300),0,1000,2000);close(anchor.centerY(),.45f);
  for(int r=0;r<4;r++)for(float x:new float[]{0,.2f,.5f,1})for(float y:new float[]{0,.3f,.5f,1}){
   float u=PortraitGeometry.x(x,y,r),v=PortraitGeometry.y(x,y,r);int inverse=(4-r)%4;
   close(PortraitGeometry.x(u,v,inverse),x);close(PortraitGeometry.y(u,v,inverse),y);
  }
  close(PortraitGeometry.x(.2f,.3f,1),.7f);close(PortraitGeometry.y(.2f,.3f,1),.2f);
  check(PortraitGeometry.sameDisplay(1000,2000,2000,1000));check(PortraitGeometry.sameDisplay(1000,2000,1000,2000));check(!PortraitGeometry.sameDisplay(1000,2000,1000,2100));check(!PortraitGeometry.sameDisplay(0,0,1000,2000));
  for(int rotation=0;rotation<4;rotation++){
   int w=rotation%2==0?1000:2000,h=rotation%2==0?2000:1000;
   check(PortraitGeometry.compatible(w,h,rotation));check(!PortraitGeometry.compatible(h,w,rotation));
   close(PortraitGeometry.scaleX(w,h,1000,2000,rotation),1);close(PortraitGeometry.scaleY(w,h,1000,2000,rotation),1);
   // A larger wallpaper buffer may add scroll space; it must not stretch an orb into an ellipse.
   float sx=PortraitGeometry.scaleX(w*2,h,1000,2000,rotation),sy=PortraitGeometry.scaleY(w*2,h,1000,2000,rotation);
   close(w*2f/(sx*w),h/(sy*h));
  }
  AmbientAnchor horizontal=new AmbientAnchor();horizontal.update(rect(500,300),0,1000,2000);
  horizontal.update(rect(100,308),0,1000,2000);close(horizontal.sceneX(),0);
  horizontal.update(AodRegion.create(0,1000,2000,50,268,250,348),0,1000,2000);close(horizontal.sceneX(),0);close(horizontal.centerY(),.454f);
  horizontal.update(AodRegion.create(0,1000,2000,53,268,253,348),0,1000,2000);close(horizontal.sceneX(),0);
  System.out.println("AMBIENT_ANCHOR_PORTRAIT_OK checks="+checks);
 }
}
