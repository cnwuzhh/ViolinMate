package org.violinmate;

import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="w1024dp-h768dp-land-mdpi")
public class DragTest {
    private Main activity;
    private ScoreView score;
    private View root;
    private float x,y;
    private Object field(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }
    private void layout() throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(768,View.MeasureSpec.EXACTLY));
        root.layout(0,0,1024,768);
        ScorePage page=(ScorePage)field(score,"page");float scale=(float)field(score,"scale");
        x=page.x(0)*scale;y=page.headY(0)*scale+(int)field(score,"canvasTop")-score.getScrollY();
    }
    @Before public void setup() throws Exception {
        activity=Robolectric.buildActivity(Main.class).setup().get();score=(ScoreView)field(activity,"score");
        root=(View)score.getParent().getParent();activity.open("study03");layout();
    }
    private void touch(int action,float px,float py){
        MotionEvent e=MotionEvent.obtain(0,20,action,px,py,0);score.onTouchEvent(e);e.recycle();
    }
    private void drag(float offset,int finish){
        touch(MotionEvent.ACTION_DOWN,x,y);touch(MotionEvent.ACTION_MOVE,x,y+offset/2);
        touch(MotionEvent.ACTION_MOVE,x,y+offset);touch(finish,x,y+offset);
    }
    @Test public void fullScreenAndLayers() throws Exception {
        assertFalse(activity.full);assertTrue(score.getHeight()<768);assertEquals(1024,score.getWidth());
        activity.fullscreen(true);layout();assertEquals(768,score.getHeight());
        touch(0,12,20);touch(1,12,20);layout();assertFalse(activity.full);assertTrue(score.getHeight()<768);
        activity.navigate(Studio.EDIT);layout();assertTrue(score.getWidth()<1024);
        activity.fold();layout();assertEquals(1024,score.getWidth());
    }
    @Test public void practiceOnlyAllowsExplicitEditing() throws Exception {
        drag(-20,MotionEvent.ACTION_UP);assertEquals(62,score.target());
        activity.quickEdit();layout();drag(-20,MotionEvent.ACTION_UP);assertEquals(66,score.target());
        score.blankTap.run();assertFalse(activity.quick);layout();drag(20,MotionEvent.ACTION_UP);assertEquals(66,score.target());
        activity.open("study03");assertEquals(66,score.target());
    }
    @Test public void keyAwarePitchAndSingleUndo() throws Exception {
        activity.navigate(Studio.EDIT);layout();
        int[] initial=score.fullNotes()[0];assertEquals(62,initial[0]);
        int generation=score.generation();drag(-20,MotionEvent.ACTION_UP);
        assertEquals(66,score.target()); // D to F sharp, given two sharps in the key
        assertEquals(generation+1,score.generation());
        assertArrayEquals(Arrays.copyOfRange(initial,1,7),Arrays.copyOfRange(score.fullNotes()[0],1,7));
        score.edit("undo");assertArrayEquals(initial,score.fullNotes()[0]);layout();
        drag(20,MotionEvent.ACTION_UP);assertEquals(59,score.target());
        activity.finishEdit(true,Studio.PRACTICE);activity.open("study03");assertEquals(59,score.target());
    }
    @Test public void cancellationAndLocks(){
        int revision=score.generation();drag(-20,MotionEvent.ACTION_CANCEL);assertEquals(62,score.target());
        drag(2,MotionEvent.ACTION_UP);assertEquals(revision,score.generation());
        score.allowPitch(false);drag(-20,MotionEvent.ACTION_UP);assertEquals(62,score.target());
        score.allowPitch(true);score.ink(true);drag(-20,MotionEvent.ACTION_UP);assertEquals(62,score.target());
        score.ink(false);score.edit("rest");drag(-20,MotionEvent.ACTION_UP);assertEquals(0,score.target());
    }
    @Test public void backgroundScrollNeverChangesPitch() throws Exception {
        int[] longSong=new int[150];Arrays.fill(longSong,69);score.load("scroll",longSong);layout();
        int rev=score.generation();touch(0,10,600);touch(2,10,240);touch(1,10,240);
        assertTrue(score.getScrollY()>300);score.blankTap.run();layout();
        assertTrue(score.getScrollY()>300);assertEquals(rev,score.generation());
    }
}
