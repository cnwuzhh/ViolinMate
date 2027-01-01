package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-sw800dp-w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DuetViewTest {
    private final DuetView view=new DuetView(RuntimeEnvironment.getApplication());
    private static Duet study(int count){
        MusicXml.Song song=new MusicXml.Song();song.beats=4;song.unit=4;song.fifths=1;
        int[] bars=new int[count+1];List<Duet.Event> events=new ArrayList<>();
        List<int[]> violin=new ArrayList<>();
        for(int b=0;b<count;b++){
            bars[b+1]=bars[b]+48;
            for(int i=0;i<16;i++){
                int tick=bars[b]+3*i;
                if(i==0){
                    events.add(new Duet.Event(tick,48,64,0,b==0,false,false));
                    events.add(new Duet.Event(tick,48,67,0,false,false,false));
                    events.add(new Duet.Event(tick,48,72,0,false,false,false));
                }
                if(i%2==0)events.add(new Duet.Event(tick,6,43+i/2,1,false,false,i%8!=6));
                int pitch=i==0?64:i==1?65:i==2?66:i==3?0:69;
                events.add(new Duet.Event(tick,3,pitch,2,false,i>=4&&i<=8,i%4!=3));
                violin.add(new int[]{pitch,3,0,-1,0,0,0});
            }
        }
        song.notes=violin.toArray(new int[0][]);return new Duet(song,0,bars,events);
    }
    private static Object field(Object o,String name)throws Exception{
        Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }
    private float scale()throws Exception{return (Float)field(view,"scale");}
    private List<?> columns()throws Exception{return (List<?>)field(view,"columns");}
    private List<?> rows()throws Exception{return (List<?>)field(view,"rows");}
    private Object chord(int index,int staff)throws Exception{return ((Object[])field(columns().get(index),"staff"))[staff];}
    private List<?> heads(int index,int staff)throws Exception{return (List<?>)field(chord(index,staff),"heads");}
    private ScoreData.Note first(int index,int staff)throws Exception{return (ScoreData.Note)heads(index,staff).get(0);}
    private void size(int w,int h){
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        view.layout(0,0,w,h);
    }
    private Bitmap draw(){
        Bitmap b=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);canvas.translate(0,-view.getScrollY());view.draw(canvas);return b;
    }
    private void touch(int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(0,0,action,x,y,0);view.onTouchEvent(e);e.recycle();
    }
    private void tap(float x,float y){touch(MotionEvent.ACTION_DOWN,x,y);touch(MotionEvent.ACTION_UP,x,y);}
    @Test public void concurrentHeadsShareOnsetButClefsHaveSeparateSpellings()throws Exception{
        Duet d=study(3);view.bind(d,2,ScoreView.AUTO);size(1280,656);
        assertEquals(48,columns().size());assertEquals(3,heads(0,0).size());
        assertEquals(0,first(0,0).step); // E4, treble bottom
        assertEquals(0,first(0,1).step); // G2, bass bottom
        assertEquals(0,first(0,2).step); // E4, violin
        assertEquals(2,first(1,2).accidental);assertEquals(1,first(2,2).accidental);
        assertEquals(0,first(3,2).pitch);assertEquals(Boolean.TRUE,field(chord(5,2),"linked"));
        for(int staff=1;staff<=2;staff++)assertEquals(field(chord(0,0),"x"),field(chord(0,staff),"x"));
        view.bind(d,1,ScoreView.AUTO);size(1280,656);assertEquals(24,columns().size());assertNull(chord(0,2));
        view.bind(d,3,ScoreView.AUTO);size(1280,656);assertNull(chord(0,1));assertEquals(0,first(0,2).step);
        assertEquals(0,((float[])field(rows().get(0),"staff"))[0],0f);
        assertTrue(40*scale()<=50.01f);
    }
    @Test public void rangeExclusiveAndCursorCanMoveInsideOneLongNote()throws Exception{
        Duet d=study(6);view.bind(d,2,0);size(1280,656);view.position(-1);view.range(0,6);
        int x=Math.round((Float)field(columns().get(1),"x")*scale());
        int end=Math.round((Float)field(columns().get(2),"x")*scale());
        int y=Math.round((Float)field(view,"origin")+(((float[])field(rows().get(0),"staff"))[0]+5)*scale());
        Bitmap b=draw();assertEquals(0xffecf7f3,b.getPixel(x,y));assertEquals(0xffffffff,b.getPixel(end,y));b.recycle();
        view.range(-1,-1);view.position(0);Bitmap first=draw();view.position(1);Bitmap second=draw();
        assertFalse(first.sameAs(second));assertEquals(0xffd7f3eb,second.getPixel(end,y));first.recycle();second.recycle();
        view.position(48);Bitmap next=draw();assertEquals(0xffffffff,next.getPixel(x,y));next.recycle();
    }
    @Test public void exactSeekingAcrossAllStavesAndNoTapOnScroll()throws Exception{
        Duet d=study(24);view.setPadding(11,9,13,7);view.bind(d,2,0);size(1280,656);
        List<Integer> taps=new ArrayList<>();view.onSeek=taps::add;
        float x=11+(Float)field(columns().get(4),"x")*scale();
        for(float y:(float[])field(rows().get(0),"staff"))tap(x,9+(y+20)*scale());
        assertEquals(Arrays.asList(12,12,12),taps);
        touch(MotionEvent.ACTION_DOWN,x,430);touch(MotionEvent.ACTION_MOVE,x,230);touch(MotionEvent.ACTION_UP,x,230);
        assertEquals(3,taps.size());assertEquals(200,view.getScrollY());
        view.position(3);assertEquals(200,view.getScrollY()); // don't fight manual reading within the same line
        view.position(d.length()-1);assertTrue(view.getScrollY()>200);
        Object last=rows().get(rows().size()-1);
        float y=((float[])field(last,"staff"))[2]*scale()+9-view.getScrollY();
        tap(11+(Float)field(columns().get(columns().size()-1),"x")*scale(),y);
        assertEquals(Integer.valueOf(d.length()-3),taps.get(3));
        view.position(0);assertEquals(0,view.getScrollY());view.bind(null,2,0);size(1280,656);draw().recycle();
        assertTrue(rows().isEmpty());
    }
    @Test public void densityModesAndReflowKeepAllOnsetsAndTheFiftyDpCap()throws Exception{
        Duet d=study(32);int previous=Integer.MAX_VALUE;
        for(int mode:new int[]{ScoreView.ROOMY,ScoreView.AUTO,ScoreView.COMPACT,ScoreView.DENSE}){
            view.bind(d,2,mode);size(1280,656);assertTrue(40*scale()<=50.01f);
            assertTrue(rows().size()<=previous);previous=rows().size();
        }
        view.position(d.length()-1);int y=view.getScrollY();size(640,680);assertTrue(view.getScrollY()>y);
        assertEquals(32*16,columns().size());
    }
    @Test @Config(qualifiers="en-sw320dp-w320dp-h640dp-port-xhdpi")
    public void narrowScreenAndLargeIntervalsNeverLoseBeats()throws Exception{
        Duet d=study(5);d.violin.fifths=-7;view.bind(d,2,ScoreView.ROOMY);size(480,452);
        assertTrue(rows().size()>5);int time=0;
        for(Object row:rows()){
            assertEquals(time,field(row,"startTick"));time=(Integer)field(row,"endTick");
            assertTrue((Float)field(row,"right")*scale()<=480);
            float height=(Float)field(row,"bottom")-(Float)field(row,"top");assertTrue(height*scale()<=452.1f);
            view.position(time-1);draw().recycle();
        }
        assertEquals(d.length(),time);
    }
}
