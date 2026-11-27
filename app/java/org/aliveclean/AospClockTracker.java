package org.aliveclean;

import android.app.*;
import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.util.function.Consumer;

/** Observe the native AOD clock's actual translations; never replace/move the clock itself. */
final class AospClockTracker {
    private View small,large,root;
    private java.util.function.BooleanSupplier eligible;
    private boolean ambient;
    private final Rect bounds=new Rect(),last=new Rect();
    private final Point size=new Point();
    private int lastWidth,lastHeight;
    private final ViewTreeObserver.OnPreDrawListener predraw=()->{measure();return true;};
    static void install(ClassLoader loader,java.util.function.BooleanSupplier eligible,Consumer<String> log){
        AospClockTracker tracker=new AospClockTracker();tracker.eligible=eligible;
        try{
            Class<?> event=Class.forName("com.android.keyguard.ClockEventController",false,loader);
            Class<?> clock=Class.forName("com.android.systemui.plugins.keyguard.ui.clocks.ClockController",false,loader);
            Class<?> face=Class.forName("com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController",false,loader);
            Field preview=event.getDeclaredField("isPreview"),current=event.getDeclaredField("clock");preview.setAccessible(true);current.setAccessible(true);
            Method small=clock.getMethod("getSmallClock"),large=clock.getMethod("getLargeClock"),view=face.getMethod("getView");
            java.util.function.Consumer<Object> capture=owner->{
                try{if(preview.getBoolean(owner))return;Object value=current.get(owner);if(value==null){tracker.detach();return;}
                    tracker.small=(View)view.invoke(small.invoke(value));tracker.large=(View)view.invoke(large.invoke(value));tracker.attach();
                }catch(Throwable failure){tracker.detach();}
            };
            Method replaced=event.getDeclaredMethod("setClock",clock);AospAmbientAccess.deoptimize(replaced);
            AospAmbientAccess.hook(replaced,new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam call){if(!call.hasThrowable()&&Looper.myLooper()==Looper.getMainLooper())capture.accept(call.thisObject);}});
            Method doze=AospVisualContent.clockDoze(event);AospAmbientAccess.deoptimize(doze);
            AospAmbientAccess.hook(doze,new XC_MethodHook(){protected void afterHookedMethod(MethodHookParam call){
                if(call.hasThrowable()||Looper.myLooper()!=Looper.getMainLooper())return;
                try{
                    Object owner=call.args.length==2?call.args[0]:call.thisObject;
                    if(preview.getBoolean(owner))return;
                    tracker.ambient=((Number)call.args[call.args.length-1]).floatValue()>=.999f;capture.accept(owner);
                }catch(Throwable failure){tracker.detach();}
            }});
            log.accept("OpenAlive native AOD clock displacement observer installed");
        }catch(Throwable failure){tracker.detach();log.accept("OpenAlive AOD clock observer unavailable: "+failure.getClass().getSimpleName());}
    }
    private void attach(){
        View candidate=large!=null&&large.isAttachedToWindow()?large:small;
        View next=ambient&&candidate!=null?candidate.getRootView():null;
        if(root!=next){detach();root=next;if(root!=null)root.getViewTreeObserver().addOnPreDrawListener(predraw);}
    }
    private void detach(){if(root!=null&&root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnPreDrawListener(predraw);root=null;last.setEmpty();}
    private View visible(){
        View best=null;for(View v:new View[]{large,small})if(v!=null&&v.isShown()&&v.getAlpha()>.01f&&!v.isLayoutRequested()&&v.getWidth()>0&&v.getHeight()>0&&(best==null||v.getAlpha()>best.getAlpha()))best=v;
        return best;
    }
    private void measure(){
        if(!ambient||root==null||!root.isAttachedToWindow())return;
        try{
            View clock=visible();Display display=root.getDisplay();if(clock==null||display==null||display.getDisplayId()!=0||(display.getState()!=Display.STATE_DOZE&&display.getState()!=Display.STATE_DOZE_SUSPEND)||!eligible.getAsBoolean())return;
            display.getRealSize(size);if(size.x>=size.y)return;
            int[] xy=new int[2];clock.getLocationOnScreen(xy);bounds.set(xy[0],xy[1],xy[0]+clock.getWidth(),xy[1]+clock.getHeight());
            if(AodRegion.create(0,size.x,size.y,bounds.left,bounds.top,bounds.right,bounds.bottom)==null)return;
            if(last.equals(bounds)&&lastWidth==size.x&&lastHeight==size.y)return;
            last.set(bounds);lastWidth=size.x;lastHeight=size.y;
            Bundle b=new Bundle();b.putInt("display",0);b.putInt("width",size.x);b.putInt("height",size.y);b.putInt("left",bounds.left);b.putInt("top",bounds.top);b.putInt("right",bounds.right);b.putInt("bottom",bounds.bottom);
            AospHandoffTransport.send(root.getContext(),AospHandoffTransport.ACTION_LAYOUT,b);
        }catch(RuntimeException unknown){/* Retain the last valid anchor during view/display replacement. */}
    }
    static AodRegion region(Bundle b){return b==null?null:AodRegion.create(b.getInt("display",-1),b.getInt("width"),b.getInt("height"),b.getInt("left"),b.getInt("top"),b.getInt("right"),b.getInt("bottom"));}
}
