package org.violinmate;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import java.io.File;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DocumentsTest {
    private static Uri sample(String name) {
        File parent=new File("samples").isDirectory()?new File("samples"):new File("../samples");
        File file=new File(parent,name).getAbsoluteFile();assertTrue(file.isFile());return Uri.fromFile(file);
    }
    private static void accept(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(d.isShowing());
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void multiPageAndScoreImport() throws Exception {
        Main a=Robolectric.buildActivity(Main.class).setup().get();
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);ScoreView v=(ScoreView)f.get(a);
        LibraryFiles files=new LibraryFiles(a,a.getSharedPreferences("library",0),v,Runnable::run);
        Uri page=sample("Etude.png");ClipData clip=ClipData.newRawUri("one",page);clip.addItem(new ClipData.Item(page));
        Intent intent=new Intent();intent.setClipData(clip);files.result(102,intent);accept();
        assertEquals(2,files.count());assertEquals(32,v.size());assertEquals(64,v.target());
        assertEquals(Studio.PROOF,a.screen);assertEquals(0,files.firstNote(0));assertEquals(16,files.firstNote(1));
        String key=a.id;v.edit("upbow");a.finishEdit(true,Studio.PRACTICE);
        files.result(107,new Intent().setData(page));accept();
        assertEquals(3,files.count());assertEquals(48,v.size());assertEquals(-1,v.fullNotes()[0][2]);
        assertEquals(32,files.firstNote(2));assertEquals(Studio.PROOF,a.screen);a.finishEdit(true,Studio.PRACTICE);
        files.result(103,new Intent().setData(sample("Study.musicxml")));accept();
        assertEquals(22,v.size());assertEquals(2,v.fifths());assertEquals(0,files.count());
        a.open(key);assertEquals(48,v.size());assertEquals(3,files.count());
    }
}
