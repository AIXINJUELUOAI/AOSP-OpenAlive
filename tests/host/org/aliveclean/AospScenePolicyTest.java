package org.aliveclean;
public final class AospScenePolicyTest {
    public static void main(String[] args){
        int checks=0;
        for(int setting:new int[]{-1,0,1,2})for(boolean interactive:new boolean[]{false,true})
            for(boolean ambient:new boolean[]{false,true})for(boolean locked:new boolean[]{false,true}){
                int target=AospScenePolicy.target(false,setting,interactive,ambient,locked);
                if(target!=(setting==1&&(!interactive||ambient)?0:locked?1:2))throw new AssertionError("scene");
                if(AospScenePolicy.target(true,setting,interactive,ambient,locked)!=1)throw new AssertionError("preview");
                if(AospScenePolicy.drawable(false,setting,false,interactive,ambient,true,true))throw new AssertionError("hidden");
                if(AospScenePolicy.drawable(false,setting,true,interactive,ambient,false,true)!=(setting==1&&ambient))throw new AssertionError("doze");
                if(AospScenePolicy.drawable(false,setting,true,interactive,ambient,true,false)!=interactive)throw new AssertionError("on");
                if(AospScenePolicy.drawable(false,setting,true,interactive,ambient,false,false))throw new AssertionError("off");
                for(int previous=0;previous<3;previous++)for(int next=0;next<3;next++)
                    if(AospScenePolicy.animate(setting,previous,next)!=(setting==1||previous!=0&&next!=0))throw new AssertionError("animation");
                checks+=15;
            }
        System.out.println("AOSP_SCENE_OK checks="+checks);
    }
}
