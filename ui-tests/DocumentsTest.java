package org.violinmate;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DocumentsTest {
    Main a;ScoreView score;LibraryFiles files;SharedPreferences library;
    static final String XML="<?xml version='1.0' encoding='UTF-8'?>\n<!-- keep my source -->\n<score-partwise version='4.0'>"
        +"<work><work-number>Op. 2</work-number><work-title>Étude &amp; Study</work-title></work>"
        +"<movement-title>II. Finale</movement-title><identification><creator type='composer'>Test Writer</creator></identification>"
        +"<part-list><score-part id='V'><part-name>Violin</part-name></score-part></part-list><part id='V'>"
        +"<measure number='1'><attributes><divisions>12</divisions><key><fifths>1</fifths></key><time><beats>2</beats><beat-type>4</beat-type></time></attributes>"
        +"<direction><direction-type><words>Andante</words></direction-type><sound tempo='84'/></direction>"
        +"<note><pitch><step>A</step><octave>4</octave></pitch><duration>24</duration><tie type='start'/></note></measure>"
        +"<measure number='2'><note><pitch><step>A</step><octave>4</octave></pitch><duration>12</duration><tie type='stop'/></note>"
        +"<note><pitch><step>G</step><octave>4</octave></pitch><duration>12</duration></note></measure></part></score-partwise>";
    @Before public void open()throws Exception{
        a=Robolectric.buildActivity(Main.class).setup().get();a.open("study03");
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);score=(ScoreView)f.get(a);
        library=a.getSharedPreferences("library",0);files=new LibraryFiles(a,library,score,Runnable::run);
    }
    static AlertDialog dialog(){return ShadowAlertDialog.getLatestAlertDialog();}
    static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    static void accept(){assertTrue(dialog().isShowing());dialog().getButton(-1).performClick();idle();}
    static View field(String tag){View v=dialog().getWindow().getDecorView().findViewWithTag(tag);assertNotNull(tag,v);return v;}
    static String text(String tag){return ((TextView)field(tag)).getText().toString();}
    File file(byte[] bytes)throws IOException{
        File tmp=File.createTempFile("exchange-",".dat",a.getCacheDir());Files.write(tmp.toPath(),bytes);return tmp;
    }
    void read(byte[] input)throws IOException{files.result(103,new Intent().setData(Uri.fromFile(file(input))));idle();}
    byte[] write(int which)throws Exception{
        File out=file(new byte[0]);files.result(which,new Intent().setData(Uri.fromFile(out)));idle();return Files.readAllBytes(out.toPath());
    }
    File original(String id){return new File(a.getFilesDir(),id+".original");}
    @Test public void originalSurvivesEditsCopiesCompressedRoundTripAndFreshImport()throws Exception{
        byte[] raw=XML.getBytes(StandardCharsets.UTF_8);read(raw);
        assertEquals("Étude & Study",text("importTitle"));assertEquals("Test Writer",text("importComposer"));assertEquals("Op. 2",text("importOpus"));
        ((TextView)field("importComposer")).setText("Editor");accept();String id=a.id;
        CatalogStore.Item item=new CatalogStore.Item(library,id);assertEquals(2,item.src);assertEquals(84,a.bpm);assertEquals(84,item.tempo);
        assertEquals(2,score.beats());assertEquals(1,score.fifths());assertTrue(score.tied(0));assertFalse(score.tied(1));
        score.beginSession();score.select(2);score.edit("up");score.endSession(true);a.open("scale");a.open(id);
        assertEquals(68,score.notes()[2][0]);assertTrue(score.tied(0));assertArrayEquals(raw,write(109));
        byte[] compressed=write(108);assertEquals('P',compressed[0]);assertEquals('K',compressed[1]);
        for(byte[] bytes:new byte[][]{compressed,write(104)}){
            MusicXml.Song song=MusicXml.read(new ByteArrayInputStream(bytes));assertEquals("Editor",song.composer);
            assertEquals(84,song.tempo);assertEquals("Andante",song.tempoText);assertEquals("II. Finale",song.movement);
            assertEquals("Op. 2",song.opus);assertEquals(68,song.notes[2][0]);assertTrue(song.ties[0]);assertEquals(1,song.boundaries[1]);
        }
        String copy=new CatalogStore(a).copy(id,a.rawTitle());assertNotEquals(copy,id);assertArrayEquals(raw,Files.readAllBytes(original(copy).toPath()));
        files.choose();assertEquals(10,dialog().getListView().getCount());dialog().getListView().performItemClick(null,9,9);idle();accept();
        assertNotEquals(id,a.id);assertEquals(67,score.notes()[2][0]);a.open(id);assertEquals(68,score.notes()[2][0]);
        read(compressed);accept();assertArrayEquals(compressed,write(109));
    }
    @Test public void bundledDuetHasIndependentPartsAndCrossBarSustain()throws Exception{
        File f=new File("samples/Duet.musicxml");if(!f.exists())f=new File("../samples/Duet.musicxml");
        byte[] raw=Files.readAllBytes(new File(f.getParentFile(),"Duet.mxl").toPath());read(raw);
        assertTrue(text("importPart").contains("Violin"));accept();assertArrayEquals(raw,write(109));
        assertEquals(11,score.size());assertEquals(3,score.beats());assertEquals(84,a.bpm);assertTrue(score.tied(2));
        assertEquals(1,score.barNumber(3));assertEquals(66,score.notes()[7][0]);assertEquals(1,score.fullNotes()[0][4]);
        MusicXml.Song piano=MusicXml.readBytesScore(write(109),1);assertEquals(4,piano.notes.length);
        MusicXml.Song saved=MusicXml.readBytesScore(write(108));assertEquals(1,saved.partNames.length);assertTrue(saved.ties[2]);
        assertEquals("ViolinMate",saved.composer);assertArrayEquals(score.fullNotes(),saved.notes);
    }
    @Test public void choosingAnotherPartImportsOnlyThatPartAndPreservesWholeOriginal()throws Exception{
        String multi=XML.replace("</part-list>","<score-part id='P'><part-name>Accompaniment</part-name></score-part></part-list>")
                .replace("</score-partwise>","<part id='P'><measure number='1'><attributes><divisions>1</divisions></attributes>"
                        +"<note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration></note></measure></part></score-partwise>");
        byte[] bytes=multi.getBytes(StandardCharsets.UTF_8);read(bytes);AlertDialog form=dialog();
        assertTrue(text("importPart").contains("Violin"));((EditText)field("importTitle")).setText("My exercise");
        field("importPart").performClick();idle();dialog().getListView().performItemClick(null,1,1);idle();
        View root=form.getWindow().getDecorView();assertTrue(((Button)root.findViewWithTag("importPart")).getText().toString().contains("Accompaniment"));
        form.getButton(-1).performClick();idle();assertEquals(1,score.size());assertEquals(62,score.target());assertEquals("My exercise",a.rawTitle());
        assertArrayEquals(bytes,write(109));
    }
    @Test public void invalidOrCancelledInputCannotPublishOrReplaceAnything()throws Exception{
        String key=a.id,before=LibraryArchive.revision(a);read(XML.getBytes(StandardCharsets.UTF_8));dialog().cancel();idle();
        assertEquals(before,LibraryArchive.revision(a));assertEquals(key,a.id);
        assertEquals(0,a.getCacheDir().listFiles(f->f.getName().startsWith("import-")).length);
        read("<score-partwise/>".getBytes(StandardCharsets.UTF_8));assertEquals(key,a.id);assertEquals(before,LibraryArchive.revision(a));
        assertNull(dialog().getWindow().getDecorView().findViewWithTag("importTitle"));
    }
    @Test public void tiesDoNotChangeSlursAndBreakOnUnequalPitches()throws Exception{
        read(XML.getBytes(StandardCharsets.UTF_8));accept();score.beginSession();score.select(0);assertTrue(score.tied(0));
        score.edit("slur");assertEquals(1,score.selected()[4]);assertTrue(score.tied(0));score.edit("tie");assertFalse(score.tied(0));
        score.edit("undo");assertTrue(score.tied(0));score.edit("up");assertFalse(score.tied(0));assertFalse(score.canTie());
        score.edit("undo");assertTrue(score.tied(0));assertEquals(1,score.performance()[0][2]);score.endSession(false);
    }
    @Test public void attachImagesDoesNotGenerateNotesOrChangeTheSource()throws Exception{
        read(XML.getBytes(StandardCharsets.UTF_8));accept();String before=score.snapshot();String key=a.id;
        File sample=new File("samples/Etude.png");if(!sample.isFile())sample=new File("../samples/Etude.png");
        Uri image=Uri.fromFile(sample.getAbsoluteFile());ClipData clip=ClipData.newRawUri("source",image);clip.addItem(new ClipData.Item(image));
        Intent data=new Intent();data.setClipData(clip);files.result(107,data);idle();dialog().cancel();idle();assertEquals(0,files.count());
        files.result(107,data);idle();accept();assertEquals(2,files.count());assertEquals(key,a.id);assertEquals(Studio.PROOF,a.screen);
        assertEquals(before,score.snapshot());assertEquals(2,new CatalogStore.Item(library,key).src);
        for(int i=0;i<2;i++){assertTrue(files.source(i).isFile());assertEquals(-1,files.firstNote(i));assertEquals(0,files.noteCount(i));}
    }
}
