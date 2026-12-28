package org.violinmate;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAudioRecord;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="zh-w360dp-h740dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class TunerTest {
    private static final class ToneSpy extends Player {
        int midi,reference;
        @Override public void tone(ScoreView v,int pitch,int ref){midi=pitch;reference=ref;}
        @Override public void stop(){midi=0;}
    }
    private static <T extends View> T find(View v,Class<T> type,String text){
        if(type.isInstance(v)&&(text==null||text.contentEquals(((Button)v).getText())))return type.cast(v);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                T child=find(group.getChildAt(i),type,text);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private static Button key(AlertDialog dialog,String text){
        Button b=find(dialog.getWindow().getDecorView(),Button.class,text);
        assertNotNull(text,b);return b;
    }
    private static void idle(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private static Main activity(){return Robolectric.buildActivity(Main.class).setup().get();}
    private static void assertMeter(TunerView meter,String text){
        String description=meter.getContentDescription().toString();assertTrue(description,description.contains(text));
    }

    @Test public void openStringsAndInclusiveZones(){
        TunerView meter=new TunerView(activity());
        for(int string:new int[]{55,62,69,76}){
            double hz=SampleBank.frequency(string,442);
            meter.update(hz,0,442);assertEquals(string,meter.target());assertMeter(meter,"已对准中心");
        }
        meter.update(350,0,440);assertEquals(62,meter.target());
        meter.update(420,0,440);assertEquals(69,meter.target());
        meter.update(440,55,440);assertEquals(55,meter.target());assertMeter(meter,"+1400.0");assertMeter(meter,"偏高");
        assertEquals(1f/3,TunerView.fraction(-5),.00001f);assertEquals(2f/3,TunerView.fraction(5),.00001f);
        assertEquals(0,TunerView.fraction(-60),0);assertEquals(1,TunerView.fraction(60),0);
        meter.layout(0,0,320,206);
        Canvas canvas=new Canvas(Bitmap.createBitmap(320,206,Bitmap.Config.ARGB_8888));
        for(int sign:new int[]{-1,1})for(double amount:new double[]{1,1.2,5,5.1,15,48}){
            meter.update(440*Math.pow(2,sign*amount/1200),69,440);
            assertMeter(meter,amount<=1?"已对准中心":amount<=5?"音准良好":sign>0?"偏高":"偏低");
            if(amount==48)assertMeter(meter,"48.0");meter.draw(canvas);
        }
        meter.update(0,0,440);assertMeter(meter,"等待琴声");meter.update(-1,0,440);assertMeter(meter,"不可用");
    }

    @Test public void phoneControlsAndToneWithoutRecording(){exerciseDialog(340,700);}
    @Test @Config(qualifiers="zh-w720dp-h320dp-land-mdpi")
    public void landscapeControlsAndToneWithoutRecording(){exerciseDialog(700,300);}
    private void exerciseDialog(int width,int height){
        Main a=activity();ToneSpy player=new ToneSpy();AtomicInteger reference=new AtomicInteger();
        AlertDialog d=TunerDialog.show(a,new ScoreView(a),player,new Listener(),443,reference::set);
        assertTrue(d.isShowing());View root=d.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.AT_MOST));
        root.layout(0,0,width,root.getMeasuredHeight());
        TunerView meter=find(root,TunerView.class,null);assertNotNull(meter);assertTrue(meter.getWidth()>225);
        assertTrue(key(d,"自动").isSelected());assertTrue(key(d,"开启麦克风").getHeight()>=44);
        key(d,"A = 443 Hz").performClick();assertEquals(440,reference.get());
        key(d,"E").performClick();assertTrue(key(d,"E").isSelected());assertMeter(meter,"659.26 Hz");
        key(d,"播放标准音").performClick();assertEquals(76,player.midi);assertEquals(440,player.reference);
        assertFalse(key(d,"开启麦克风").isEnabled());idle(3500);assertEquals(0,player.midi);
        assertTrue(key(d,"开启麦克风").isEnabled());
        key(d,"播放标准音").performClick();d.dismiss();idle(3600);assertEquals(0,player.midi);assertFalse(d.isShowing());
    }

    /** Gate each read after the first full frame; avoid an unbounded mock recording loop. */
    private static final class FrameSource implements ShadowAudioRecord.AudioRecordSource {
        final CountDownLatch posted=new CountDownLatch(1),release=new CountDownLatch(1);
        boolean first=true;
        @Override public int readInShortArray(short[] x,int offset,int length,boolean blocking){
            if(first){
                first=false;
                for(int n=0;n<length;n++)x[offset+n]=(short)(6000*Math.sin(2*Math.PI*196*n/44100));
                return length;
            }
            posted.countDown();
            try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            return -1;
        }
    }
    @Test public void microphoneAndToneAreMutuallyExclusive() throws Exception {
        Main a=activity();ToneSpy player=new ToneSpy();Listener mic=new Listener();
        FrameSource first=new FrameSource(),second=new FrameSource();
        ShadowAudioRecord.setSource(first);
        AlertDialog d=TunerDialog.show(a,new ScoreView(a),player,mic,440,hz->{});
        View root=d.getWindow().getDecorView();TunerView meter=find(root,TunerView.class,null);
        ProgressBar level=find(root,ProgressBar.class,null);
        try{
            key(d,"开启麦克风").performClick();assertTrue(first.posted.await(3,TimeUnit.SECONDS));idle(1);
            assertEquals(55,meter.target());assertMeter(meter,"实测 196.");assertTrue(level.getProgress()>0);
            key(d,"播放标准音").performClick();assertEquals(55,player.midi);assertEquals(0,level.getProgress());
            ShadowAudioRecord.setSource(second);first.release.countDown();idle(3300);
            assertEquals(1,second.posted.getCount());idle(150);
            assertTrue(second.posted.await(3,TimeUnit.SECONDS));idle(1);assertTrue(level.getProgress()>0);
            key(d,"播放标准音").performClick();key(d,"停止收音").performClick();second.release.countDown();idle(3500);
            assertTrue(key(d,"开启麦克风").isEnabled());assertEquals(0,level.getProgress());
        }finally{
            d.dismiss();mic.stop();first.release.countDown();second.release.countDown();ShadowAudioRecord.clearSource();
        }
    }
}
