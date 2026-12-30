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
    private void tap(String name){
        Button b=find((View)score.getParent().getParent(),name);assertNotNull(name,b);b.performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    private void selectReference(int choice,int count){
        tap("原图");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(count,dialog.getListView().getCount());
        dialog.getListView().performItemClick(null,choice,choice);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    private void assertPage(int page){
        assertTrue(a.ui.proof.getContentDescription().toString().contains("第 "+page+" 页"));
    }
    @Test public void referencePagesAreIndependentOfBarsAndSurviveRotation()throws Exception{
        a.getSharedPreferences("library",0).edit().putInt("photos:study03",2).apply();
        score.select(2);a.navigate(Studio.PROOF);assertPage(1);
        selectReference(1,2);assertPage(2);assertEquals(2,score.index());
        tap("确认本节");assertEquals(1,score.barNumber(score.index()));assertPage(2);
        controller.recreate();attach();assertEquals(Studio.PROOF,a.screen);assertPage(2);
        tap("上节");assertEquals(0,score.barNumber(score.index()));assertPage(2);
        int position=score.index();selectReference(0,2);assertPage(1);assertEquals(position,score.index());
        tap("下节");tap("确认本节");tap("确认本节");tap("确认本节");
        assertEquals(Studio.PRACTICE,a.screen);
    }
    @Test public void legacyPageAnchorsCanFollowOrRemainPinned(){
        score.anchorPhotos(0,0,java.util.Arrays.asList(10,12));
        a.getSharedPreferences("library",0).edit().putInt("photos:study03",2).apply();
        a.navigate(Studio.PROOF);assertPage(1);tap("下节");tap("下节");assertPage(2);
        selectReference(1,3);assertPage(1);assertEquals(10,score.index());
        tap("下节");assertPage(1);selectReference(0,3);assertPage(2);
    }
    @Test public void legacyPageRangesAlsoWorkWithoutPerNoteAnchors(){
        a.getSharedPreferences("library",0).edit().putInt("photos:study03",2)
            .putInt("pageStart:study03:0",0).putInt("pageSize:study03:0",10)
            .putInt("pageStart:study03:1",10).putInt("pageSize:study03:1",12).apply();
        a.navigate(Studio.PROOF);assertPage(1);tap("下节");tap("下节");assertPage(2);
        tap("上节");assertPage(1);
    }
    @Test public void noSourceOffersOnlyAttachmentOrCancel(){
        String id=a.id;int[][] original=score.fullNotes();a.navigate(Studio.PROOF);
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("选择原图",dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals("取消",dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
        assertEquals(View.GONE,dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertEquals(Studio.PRACTICE,a.screen);
        assertEquals(id,a.id);assertArrayEquals(original,score.fullNotes());assertFalse(score.inSession());
    }
    @Test public void choosingReferenceOpensOnlyTheImagePicker(){
        String id=a.id;int[][] original=score.fullNotes();a.navigate(Studio.PROOF);
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        android.content.Intent request=Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(request);assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT,request.getAction());
        assertEquals("image/*",request.getType());assertTrue(request.getBooleanExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE,false));
        assertEquals(id,a.id);assertArrayEquals(original,score.fullNotes());assertFalse(score.inSession());
    }
    @Test public void tieIsSeparateFromSlurAndOnlyEnabledForMatchingNotes(){
        score.replace(new int[][]{{62,12},{62,12},{64,12}},4,4,0);a.navigate(Studio.EDIT);
        View root=(View)score.getParent().getParent();Button tie=find(root,"延音线");assertNotNull(tie);assertTrue(tie.isEnabled());
        tap("延音线");assertTrue(score.tied(0));assertEquals(0,score.fullNotes()[0][4]);assertTrue(find(root,"延音线").isSelected());
        a.edit("undo");assertFalse(score.tied(0));
        score.select(1);a.ui.update();assertFalse(find(root,"延音线").isEnabled());
        score.select(2);a.ui.update();assertFalse(find(root,"延音线").isEnabled());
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
