package org.violinmate;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Looper;
import android.widget.Spinner;
import java.lang.reflect.Field;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-rUS-w390dp-h844dp-port-mdpi")
public class ResumeCatalogTest {
    private Main a;
    private SharedPreferences library,local;
    private ActivityController<Main> controller;
    private ScoreView score()throws Exception{
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);return (ScoreView)f.get(a);
    }
    private static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private static AlertDialog dialog(){return ShadowAlertDialog.getLatestAlertDialog();}
    private static void click(int which){dialog().getButton(which).performClick();idle();}
    @Before public void setup(){
        controller=Robolectric.buildActivity(Main.class).setup();a=controller.get();
        library=a.getSharedPreferences("library",0);local=a.getSharedPreferences("catalog_device",0);
    }
    @After public void close(){CloudSync.prefs(a).edit().clear().apply();controller.pause().stop().destroy();}
    @Test public void resumeFromAbsoluteCursorWithoutDirtyingTheCloud()throws Exception{
        a.openFromCatalog("study03",false,false);score().select(11);
        local.edit().putLong("recent:study03",123).apply();
        String revision=LibraryArchive.revision(a);
        CloudSync.prefs(a).edit().putBoolean("enabled",true).putString("lastRevision",revision).apply();
        a.catalog();assertEquals(11,local.getInt("cursor:study03",-1));assertEquals(2,local.getInt("bar:study03",-1));
        assertNotNull(ShadowDialog.getLatestDialog().getWindow().getDecorView().findViewWithTag("catalogRoot"));
        controller.recreate();a=controller.get();idle();assertEquals(11,score().index());
        assertTrue(ShadowDialog.getLatestDialog().isShowing());assertEquals(123,local.getLong("recent:study03",-1));
        CatalogScreen.release(a);a.exitCatalog();a.openFromCatalog("scale",false,false);
        a.openFromCatalog("study03",true,false);assertEquals(11,score().index());assertTrue(local.getLong("recent:study03",0)>123);
        assertFalse(CloudSync.pending(a));a.openFromCatalog("study03",false,false);assertEquals(0,score().index());
    }
    @Test public void reopenAfterPauseAndRenameKeepsTheCursor()throws Exception{
        a.openFromCatalog("study03",false,false);score().select(19);
        controller.pause();assertEquals(3,local.getInt("bar:study03",-1));controller.resume();
        library.edit().putString("name:study03","Renamed").apply();a.exitCatalog();
        assertEquals("Renamed",a.displayTitle());assertEquals(19,score().index());
        controller.pause().stop().destroy();setup();assertEquals(19,score().index());
    }
    @Test public void emptyLibraryIsReversibleAndNeverCreatesAPhantomScore()throws Exception{
        for(String id:new String[]{"study03","scale","rieding"})library.edit().putString("catalog:"+id,"{\"trash\":true}").apply();
        a.exitCatalog();assertNull(a.id);assertFalse(library.contains("last"));
        controller.recreate();a=controller.get();assertNull(a.id);assertFalse(a.getSharedPreferences("violin_score_v1",0).contains("null"));
        library.edit().putString("catalog:scale","{}").apply();a.exitCatalog();assertEquals("scale",a.id);
        library.edit().putString("last","rieding").apply();controller.pause().stop().destroy();setup();assertEquals("scale",a.id);
    }
    @Test public void draftsRequireDecisionAndProofKeepsSavedPosition()throws Exception{
        a.open("study03");ScoreView other=new ScoreView(a);other.load("scale",null);other.beginSession();other.select(5);other.edit("up");
        assertTrue(other.hasDraft());local.edit().putInt("cursor:scale",6).apply();
        a.openFromCatalog("scale",true,false);assertTrue(dialog().isShowing());click(AlertDialog.BUTTON_POSITIVE);
        assertEquals(Studio.EDIT,a.screen);assertTrue(score().dirty());a.finishEdit(false,Studio.PRACTICE);
        a.open("study03");other.edit("down");other.edit("down");assertTrue(other.hasDraft());
        library.edit().putInt("photos:scale",1).apply();a.openFromCatalog("scale",true,true);click(AlertDialog.BUTTON_NEGATIVE);
        assertEquals(Studio.PROOF,a.screen);assertFalse(score().dirty());assertEquals(6,score().index());
    }
    @Test public void newMenuAndSelectedBookAreSeparateFromFileTools(){
        library.edit().putStringSet("catalogBooks",Collections.singleton("Studies")).apply();
        a.newFromCatalog("Studies");assertEquals(2,dialog().getListView().getCount());
        dialog().getListView().performItemClick(null,1,1);idle();
        Spinner book=dialog().getWindow().getDecorView().findViewWithTag("importBook");
        assertEquals("Studies",book.getSelectedItem());click(AlertDialog.BUTTON_POSITIVE);
        CatalogStore.Item item=new CatalogStore.Item(library,a.id);assertEquals(3,item.src);assertEquals("Studies",item.book);
        a.filesFromCatalog("scale");assertEquals("scale",a.id);assertEquals(8,dialog().getListView().getCount());dialog().dismiss();
    }
    @Test public void returningFromXmlPickerAfterRecreationRetainsOnlyThatImportsBook()throws Exception{
        library.edit().putStringSet("catalogBooks",Collections.singleton("Scales")).apply();
        a.newFromCatalog("Scales");dialog().getListView().performItemClick(null,0,0);idle();
        controller.recreate();a=controller.get();
        android.os.Bundle state=new android.os.Bundle();a.files.saveImport(state);
        LibraryFiles files=new LibraryFiles(a,library,score(),Runnable::run);files.restoreImport(state);
        java.io.File sample=new java.io.File("samples/Study.musicxml");
        if(!sample.isFile())sample=new java.io.File("../samples/Study.musicxml");
        files.result(103,new android.content.Intent().setData(android.net.Uri.fromFile(sample.getAbsoluteFile())));
        click(AlertDialog.BUTTON_POSITIVE);
        CatalogStore.Item item=new CatalogStore.Item(library,a.id);assertEquals(2,item.src);assertEquals("Scales",item.book);
        files.saveImport(state);assertEquals("",state.getString("pendingBook"));
    }
    @Test public void onlyCompletingProofClearsToCheck(){
        library.edit().putInt("photos:scale",1).apply();CatalogStore.markProof(a,"scale");
        a.openFromCatalog("scale",false,true);a.finishEdit(false,Studio.PRACTICE);
        assertEquals(CatalogStore.PROOF,new CatalogStore.Item(library,"scale").state);
        a.navigate(Studio.EDIT);a.finishEdit(true,Studio.PRACTICE);
        assertEquals(CatalogStore.PROOF,new CatalogStore.Item(library,"scale").state);
        a.navigate(Studio.PROOF);a.finishEdit(true,Studio.PRACTICE);
        assertEquals(CatalogStore.LEARNING,new CatalogStore.Item(library,"scale").state);
    }
    @Test public void customSpeedDoesNotLeakIntoOtherScores(){
        library.edit().putInt("tempo",88).apply();CatalogStore.setTempo(a,"scale",102);
        a.openFromCatalog("scale",false,false);assertEquals(102,a.bpm);a.settings();click(AlertDialog.BUTTON_POSITIVE);
        assertEquals(88,library.getInt("tempo",0));a.openFromCatalog("study03",false,false);assertEquals(88,a.bpm);
    }
}
