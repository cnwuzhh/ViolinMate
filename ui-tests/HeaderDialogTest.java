package org.violinmate;

import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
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
@Config(sdk=34,manifest=Config.NONE,qualifiers="zh-w360dp-h720dp-port-mdpi")
public class HeaderDialogTest {
    private Main a;
    private ScoreView score;
    private ActivityController<Main> controller;
    private AlertDialog popup;
    @Before public void init()throws Exception{
        controller=Robolectric.buildActivity(Main.class).setup();a=controller.get();a.open("study03");
        Field field=Main.class.getDeclaredField("score");field.setAccessible(true);score=(ScoreView)field.get(a);
        score.replace(new int[][]{{65,6},{67,6},{69,6},{71,6},{65,6},{0,6},{65,12}},4,4,0);
    }
    @After public void stop(){controller.pause().stop().destroy();}
    private Button header(){return a.getWindow().getDecorView().findViewWithTag("scoreHeader");}
    private void open(){
        assertNotNull(header());assertTrue(header().performClick());
        popup=ShadowAlertDialog.getLatestAlertDialog();assertTrue(popup.isShowing());
    }
    private <T extends View> T find(String key){return popup.getWindow().getDecorView().findViewWithTag("header"+key);}
    private void choose(String key,int n){Spinner s=find(key);s.setSelection(n);}
    private void close(boolean save){
        popup.getButton(save?AlertDialog.BUTTON_POSITIVE:AlertDialog.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private ScoreData.Note item(int i)throws Exception{
        Field f=ScoreView.class.getDeclaredField("score");f.setAccessible(true);return ((ScoreData)f.get(score)).notes.get(i);
    }
    @Test public void cancelAndDefaultsAreNonDestructive(){
        assertNull(header());a.navigate(Studio.EDIT);open();assertNull(find("Bar"));assertNotNull(find("Beam"));
        assertFalse(((CheckBox)find("Repitch")).isChecked());assertFalse(((CheckBox)find("Rebar")).isChecked());
        choose("Key",8);choose("Beats",1);close(false);assertFalse(score.dirty());assertEquals(0,score.fifths());assertEquals(4,score.beats());
        open();close(true);assertFalse(score.dirty());
        open();choose("Key",8);close(true);assertEquals(1,score.fifths());assertEquals(65,score.target());
        a.finishEdit(false,Studio.PRACTICE);assertNull(header());assertEquals(0,score.fifths());
    }
    @Test public void reviewCorrectionsUndoTogetherAndSurviveSave()throws Exception{
        a.getSharedPreferences("library",0).edit().putInt("photos:"+a.id,1).apply();
        score.select(1);a.reviewPhoto(0);open();assertTrue(header().getText().toString().contains("4/4"));
        choose("Key",8);choose("Beats",1);find("Repitch").performClick();choose("Bar",1);choose("Beam",2);close(true);
        assertEquals(Studio.PROOF,a.screen);assertEquals(66,score.notes()[0][0]);assertEquals(2,score.beats());assertEquals(1,score.barNumber(1));
        assertEquals(1,item(1).boundary);assertEquals(-1,item(1).join);assertTrue(header().getText().toString().contains("2/4"));
        a.edit("undo");assertEquals(4,score.beats());assertEquals(65,score.notes()[0][0]);assertEquals(0,item(1).boundary);assertEquals(0,item(1).join);
        assertTrue(header().getText().toString().contains("4/4"));a.edit("redo");a.finishEdit(true,Studio.PRACTICE);
        a.open("scale");a.open("study03");assertEquals(2,score.beats());assertEquals(1,score.fifths());assertEquals(66,score.notes()[0][0]);
        assertEquals(1,item(1).boundary);assertEquals(-1,item(1).join);
    }
    @Test @Config(qualifiers="en-w720dp-h320dp-land-mdpi") public void preserveOrRebuildAndSuppressInvalidJoins()throws Exception{
        a.navigate(Studio.EDIT);score.select(2);open();choose("Bar",1);choose("Beam",1);close(true);
        assertEquals(1,item(2).boundary);assertEquals(1,item(2).join);
        open();choose("Beats",2);close(true);assertEquals(1,item(2).boundary);
        open();find("Rebar").performClick();choose("Beam",3);close(true);assertEquals(0,item(2).boundary);assertEquals(0,item(2).join);
        for(int n:new int[]{4,5,6}){score.select(n);open();assertNull(find("Beam"));close(false);}
        a.finishEdit(true,Studio.PRACTICE);assertNull(header());
    }
}
