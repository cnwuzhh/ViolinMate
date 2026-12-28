package org.violinmate;

import android.content.Context;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="sw800dp-w1200dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class EditSessionTest {
    private Context ctx;
    private ScoreView v;
    private int holds,taps;
    private ScoreView reopen(){
        ScoreView next=new ScoreView(ctx);
        next.load("edit",new int[]{62,64,66,67,69,71,73,74});
        return next;
    }
    @Before public void setup(){ctx=RuntimeEnvironment.getApplication();v=reopen();layout();}
    private void layout(){
        v.measure(View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));
        v.layout(0,0,1200,800);
    }
    private void event(int action,float x,float y){
        MotionEvent event=MotionEvent.obtain(0,10,action,x,y,0);v.onTouchEvent(event);event.recycle();
    }
    private void waitForHold(){shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getLongPressTimeout()+10L,TimeUnit.MILLISECONDS);}
    @Test public void stagedRotationUndoRedoAndSave(){
        v.select(2);v.range(1,4);v.beginSession();v.edit("insert");v.setValue("pitch",72);v.setValue("finger",3);
        assertEquals(8,reopen().size());assertTrue(v.dirty());v.edit("undo");
        v=reopen();assertTrue(v.hasDraft());assertEquals(8,v.size());v.beginSession();v.beginSession();
        assertEquals(9,v.size());assertEquals(72,v.target());assertEquals(5,v.rangeEnd());assertTrue(v.canRedo());
        v.edit("undo");v.edit("undo");assertFalse(v.canUndo());assertFalse(v.dirty());assertEquals(2,v.index());assertEquals(4,v.rangeEnd());
        v.edit("redo");v.edit("redo");v.edit("redo");assertFalse(v.canRedo());assertEquals(3,v.selected()[3]);
        v.edit("undo");v.setValue("bow",-1);assertFalse(v.canRedo());v.endSession(true);
        assertFalse(v.inSession());assertFalse(v.hasDraft());assertArrayEquals(v.fullNotes()[3],reopen().fullNotes()[3]);
    }
    @Test public void cancelRestoresSelectionMeterAndRange(){
        v.select(3);v.range(2,7);v.beginSession();v.edit("delete");v.meter(3,8,-2);v.select(1);v.edit("rest");
        v=reopen();v.beginSession();assertEquals(3,v.beats());v.endSession(false);
        assertEquals(8,v.size());assertEquals(4,v.beats());assertEquals(3,v.index());assertEquals(2,v.rangeStart());assertEquals(7,v.rangeEnd());
        assertFalse(v.dirty());assertFalse(reopen().hasDraft());assertFalse(v.canRedo());assertFalse(v.canUndo());
    }
    @Test public void directValuesBarsAndAutoBow(){
        v.beginSession();assertEquals(1,v.barNumber(4));v.selectBar(1);assertEquals(4,v.index());
        v.setValue("pitch",70);v.setValue("finger",4);v.setValue("bow",-1);v.setValue("position",6);v.setValue("region",4);v.setValue("ticks",6);
        assertArrayEquals(new int[]{70,6,-1,4,0,6,4},v.selected());
        int[] copy=v.selected();copy[0]=42;assertEquals(70,v.target());v.connect(1,2);v.select(3);v.setValue("pitch",0);
        v.autoBow(1,5,-1);int[][] notes=v.fullNotes();assertEquals(0,notes[0][2]);assertEquals(-1,notes[1][2]);assertEquals(0,notes[2][2]);
        assertEquals(0,notes[3][2]);assertEquals(1,notes[4][2]);assertEquals(-1,notes[5][2]);assertEquals(0,notes[6][2]);
        v.edit("undo");assertEquals(-1,v.fullNotes()[4][2]);v.edit("redo");assertEquals(1,v.fullNotes()[4][2]);
    }
    @Test public void lockedPracticeAllowsHoldThenDrag(){
        v.allowPitch(false);v.select(2);float x=v.noteX(),y=v.noteY();v.select(0);
        v.longNote=()->{holds++;assertEquals(2,v.index());v.beginSession();v.allowPitch(true);};v.setOnClickListener(w->taps++);
        event(0,x,y);event(2,x,y-30);waitForHold();event(1,x,y-30);assertEquals(0,holds);assertEquals(66,v.fullNotes()[2][0]);
        event(0,x,y);waitForHold();event(1,x,y);assertEquals(1,holds);assertEquals(0,taps);
        event(0,x,y);event(2,x,y-25);event(1,x,y-25);assertTrue(v.target()>66);assertTrue(v.dirty());
        v.endSession(false);assertEquals(66,v.target());
    }
    @Test public void noHoldAfterOtherGesturesAndInkRoundTrip()throws Exception{
        v.longNote=()->holds++;float x=v.noteX(),y=v.noteY();
        event(0,x,y);event(1,x,y);waitForHold();event(0,x,y);event(3,x,y);waitForHold();
        event(0,x,y);event(MotionEvent.ACTION_POINTER_DOWN,x,y);waitForHold();event(1,x,y);
        v.beginSession();v.ink(true);event(0,x,y);waitForHold();event(2,x+14,y+10);event(1,x+16,y+14);
        assertEquals(0,holds);assertTrue(v.dirty());v.edit("undo");assertFalse(v.dirty());v.edit("redo");v.endSession(true);
        assertEquals(1,ScoreData.decode(ctx.getSharedPreferences("violin_score_v1",0).getString("edit",null)).ink.size());
    }
    @Test public void coordinatesHonorScrollAndFocus(){
        int[] song=new int[240];java.util.Arrays.fill(song,69);v.load(null,song);layout();v.select(239);
        assertTrue(v.getScrollY()>0);assertTrue(v.noteY()>0&&v.noteY()<v.getHeight());float y=v.noteY();
        v.scrollBy(0,-12);assertEquals(y+12,v.noteY(),.01f);v.focus(20,23);v.select(21);layout();
        assertTrue(v.noteY()>0&&v.noteY()<v.getHeight());assertTrue(v.noteX()>0&&v.noteX()<v.getWidth());
    }
}
