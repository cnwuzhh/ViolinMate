package org.violinmate;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Field;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="zh-sw390dp-w390dp-h844dp-port-mdpi")
public class StudioTest {
    Main a;
    ScoreView score;
    ActivityController<Main> controller;
    void attach() throws Exception{
        a=controller.get();Field field=Main.class.getDeclaredField("score");field.setAccessible(true);score=(ScoreView)field.get(a);
    }
    @Before public void start()throws Exception{controller=Robolectric.buildActivity(Main.class).setup();attach();a.open("study03");}
    @After public void stop(){controller.pause().stop().destroy();}
    @Test public void phraseKeepsAbsoluteIndices(){
        a.navigate(Studio.PHRASE);assertEquals(0,a.start);assertEquals(9,a.end);
        a.adjacent(1);assertEquals(10,a.start);assertEquals(21,a.end);assertEquals(10,score.index());
        a.navigate(Studio.PRACTICE);assertFalse(a.hasRange());assertEquals(10,score.index());
        a.chooseRange();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();d.getButton(-1).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(10,a.start);assertEquals(18,a.end);
    }
    @Test public void rotationKeepsDraftAndCancelRestoresOriginal()throws Exception{
        a.navigate(Studio.EDIT);a.value("finger",4);a.edit("up");score.select(7);controller.recreate();attach();
        assertEquals(Studio.EDIT,a.screen);assertEquals(7,score.index());assertEquals(63,score.fullNotes()[0][0]);
        a.finishEdit(false,Studio.PRACTICE);assertEquals(62,score.fullNotes()[0][0]);assertFalse(score.hasDraft());
    }
    @Test public void writingAndCommit(){
        a.navigate(Studio.EDIT);a.handwriting();assertTrue(a.writing);assertTrue(a.fold);a.onBackPressed();assertFalse(a.writing);
        a.edit("down");a.edit("undo");a.edit("redo");a.finishEdit(true,Studio.PRACTICE);a.open("study03");assertEquals(61,score.target());
    }
    @Test public void sourceAnchorsSurviveStructuralEdits(){
        score.anchorPhotos(0,0,java.util.Arrays.asList(10,12));a.navigate(Studio.EDIT);score.select(1);a.edit("insert");
        assertEquals(11,score.firstOnPage(1));assertEquals(0,score.sourceAt(11));a.edit("undo");assertEquals(10,score.firstOnPage(1));
        a.edit("delete");a.finishEdit(true,Studio.PRACTICE);a.open("study03");assertEquals(9,score.firstOnPage(1));assertEquals(2,score.sourceAt(1));
    }
    @Test public void playbackKeepsStopReachable()throws Exception{
        a.demo(false);assertTrue(a.running);assertFalse(score.isEnabled());
        Button b=find((View)score.getParent().getParent(),"停止");assertNotNull(b);b.performClick();assertFalse(a.running);assertTrue(score.isEnabled());
    }
    private Button find(View v,String name){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof Button&&name.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;for(int i=0;i<group.getChildCount();i++){Button b=find(group.getChildAt(i),name);if(b!=null)return b;}}
        return null;
    }
}
