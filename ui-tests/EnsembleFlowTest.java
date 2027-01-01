package org.violinmate;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.Files;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-sw800dp-w1280dp-h800dp-land-mdpi")
public class EnsembleFlowTest {
    Main a;ScoreView score;LibraryFiles files;File sample;SharedPreferences db;
    static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    static AlertDialog last(){return ShadowAlertDialog.getLatestAlertDialog();}
    View tag(String name){return a.getWindow().getDecorView().findViewWithTag(name);}
    static void accept(){last().getButton(-1).performClick();idle();}
    @Before public void setUp()throws Exception{
        a=Robolectric.buildActivity(Main.class).setup().get();
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);score=(ScoreView)f.get(a);
        db=a.getSharedPreferences("library",0);files=new LibraryFiles(a,db,score,Runnable::run);
        sample=new File("samples/Duet.mxl");if(!sample.isFile())sample=new File("../samples/Duet.mxl");
    }
    void read(){files.result(103,new Intent().setData(Uri.fromFile(sample.getAbsoluteFile())));idle();assertNotNull(last().getWindow().getDecorView().findViewWithTag("duetSummary"));}
    @Test public void singleEntryDirectDuetAndLiveControls()throws Exception{
        assertNull(tag("duet"));int count=new CatalogStore(a).all().size();read();accept();assertEquals(count+1,new CatalogStore(a).all().size());
        assertTrue(a.band.ready());assertEquals(0,score.data().duetPart);assertEquals(144,a.band.music.length());
        String before=score.snapshot();score.selectBar(1);a.selectBar();int index=score.index();
        tag("duet").performClick();assertTrue(a.band.active());assertFalse(a.running);assertFalse(last().isShowing());
        assertNotNull(tag("startDuet"));assertEquals(index,a.start);assertEquals(index,a.band.position()==36?score.index():-1);
        a.band.sheet.onSeek.accept(0);assertEquals(index,score.index());
        tag("swapRole").performClick();assertTrue(a.band.keys());assertEquals(View.VISIBLE,a.band.sheet.getVisibility());
        a.band.cycle();assertEquals(2,a.band.layout());assertEquals(index,score.index());
        boolean click=a.click;tag("beatSound").performClick();assertEquals(!click,a.click);assertEquals(!click,db.getBoolean("click",click));
        a.onBackPressed();assertFalse(a.band.active());assertTrue(a.band.keys());assertNull(tag("follow"));assertEquals(before,score.snapshot());
        a.saveProgress();assertEquals(index,a.getSharedPreferences("catalog_device",0).getInt("rangeA:"+a.id,-1));
    }
    @Test public void pianoRoleDoesNotDiscardViolinOrOverwriteOriginal()throws Exception{
        read();AlertDialog form=last();form.getWindow().getDecorView().findViewWithTag("importPart").performClick();idle();
        last().getListView().performItemClick(null,1,1);idle();form.getButton(-1).performClick();idle();assertTrue(a.band.keys());assertEquals(11,score.size());
        assertEquals(0,score.data().duetPart);assertEquals(1,a.band.music.pianoIndex);
        File out=File.createTempFile("piano-",".mxl",a.getCacheDir());files.result(112,new Intent().setData(Uri.fromFile(out)));idle();
        MusicXml.Song exported=MusicXml.readBytesScore(Files.readAllBytes(out.toPath()));assertEquals(4,exported.notes.length);assertEquals(1,exported.partNames.length);
        assertArrayEquals(Files.readAllBytes(sample.toPath()),Files.readAllBytes(new File(a.getFilesDir(),a.id+".original").toPath()));
    }
    @Test public void pitchUpdatesAndMismatchedTimingDisablesBackingUntilFixed()throws Exception{
        read();accept();int old=score.target();a.navigate(Studio.EDIT);a.edit("up");a.finishEdit(true,Studio.PRACTICE);
        assertEquals(old+1,a.band.music.violin.notes[0][0]);assertEquals(0,ScoreData.decode(score.snapshot()).duetPart);
        a.navigate(Studio.EDIT);a.edit("longer");a.finishEdit(true,Studio.PRACTICE);assertFalse(a.band.ready());assertNull(tag("duet"));
        assertFalse(a.band.problem.isEmpty());a.navigate(Studio.EDIT);a.edit("shorter");a.finishEdit(true,Studio.PRACTICE);assertTrue(a.band.ready());
    }
    @Test public void linkLegacyRequiresConfirmationAndKeepsLocalEdits()throws Exception{
        MusicXml.Song song=MusicXml.readBytesScore(Files.readAllBytes(sample.toPath()));a.open("study03");score.replace(song);score.edit("up");int pitch=score.target();
        Files.copy(sample.toPath(),new File(a.getFilesDir(),a.id+".original").toPath());files.enableDuet();idle();assertFalse(a.band.ready());accept();
        assertTrue(a.band.ready());assertEquals(pitch,score.target());assertEquals(0,score.data().duetPart);
    }
    @Test public void optionalRecordedDuetDoesNotStartOnDeniedPermission(){
        read();accept();tag("duet").performClick();tag("record").performClick();assertTrue(a.record);
        tag("startDuet").performClick();a.onRequestPermissionsResult(12,new String[]{android.Manifest.permission.RECORD_AUDIO},new int[]{-1});
        assertFalse(a.running);assertFalse(a.record);assertFalse(a.take.available());assertTrue(a.band.active());
    }
    @Test @Config(qualifiers="zh-sw360dp-w360dp-h720dp-port-xhdpi") public void narrowScreenAndDirectFollow(){
        read();accept();tag("duet").performClick();assertNotNull(tag("backingVolume"));assertNotNull(tag("beatSound"));assertNotNull(tag("startDuet"));
        a.onBackPressed();tag("follow").performClick();assertFalse(last().isShowing());assertFalse(a.take.available());
    }
}
