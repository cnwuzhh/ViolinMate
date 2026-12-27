package org.violinmate;

import android.app.AlertDialog;
import android.content.Context;
import android.widget.Button;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="w360dp-h720dp-port-mdpi")
public class UpgradeTest {
    private static ScoreView view(Main a) throws Exception {
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);return (ScoreView)f.get(a);
    }
    private static void invoke(Main a,String name) throws Exception {
        Method method=Main.class.getDeclaredMethod(name);method.setAccessible(true);method.invoke(a);
    }
    @Test public void legacyLibraryAndAnnotationsSurvive() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        c.getSharedPreferences("library",0).edit().putString("last","my-piece").putString("name:my-piece","我的旧谱")
                .putInt("grade:my-piece",7).putString("name:rieding","旧版里丁").apply();
        c.getSharedPreferences("violin_score_v1",0).edit().putString("my-piece","[[62,1,1,0,true],[69,3,0,4,false],[74,4,-1,2,false]]").apply();
        Main a=Robolectric.buildActivity(Main.class).setup().get();ScoreView v=view(a);
        assertEquals("我的旧谱",a.rawTitle());assertEquals(3,v.size());
        assertArrayEquals(new int[]{62,6,1,0,1,0,0},v.fullNotes()[0]);
        assertArrayEquals(new int[]{69,18,0,4,0,0,0},v.fullNotes()[1]);
        assertArrayEquals(new int[]{74,24,-1,2,0,0,0},v.fullNotes()[2]);
        a.open("study03");a.open("my-piece");assertEquals(6,v.notes()[0][1]);
        assertEquals(7,c.getSharedPreferences("library",0).getInt("grade:my-piece",0));
    }
    @Test public void sampleAndSelectionRoundTrip() throws Exception {
        Main a=Robolectric.buildActivity(Main.class).setup().get();a.open("study03");ScoreView v=view(a);
        int bars=0;
        for(int i=0;i<v.size();i=v.barEnd(i)+1){
            int ticks=0;for(int j=i;j<=v.barEnd(i);j++)ticks+=v.notes()[j][1];assertEquals(48,ticks);bars++;
        }
        assertEquals(4,bars);v.select(11);invoke(a,"selectBar");assertEquals(10,v.rangeStart());assertEquals(18,v.rangeEnd());
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        MusicXml.write(buffer,a.rawTitle(),v.fullNotes(),v.beats(),v.unit(),v.fifths());
        MusicXml.Song parsed=MusicXml.read(new ByteArrayInputStream(buffer.toByteArray()));
        assertArrayEquals(v.fullNotes(),parsed.notes);assertEquals(a.rawTitle(),parsed.title);assertEquals(2,parsed.fifths);
        v.select(19);invoke(a,"selectBar");assertEquals(19,v.rangeStart());assertEquals(21,v.rangeEnd());
    }
    @Test public void settingsPreserveCompoundMeter() throws Exception {
        Main a=Robolectric.buildActivity(Main.class).setup().get();ScoreView v=view(a);v.meter(6,8,-3);
        invoke(a,"settings");AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());Button ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);ok.performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(6,v.beats());assertEquals(8,v.unit());assertEquals(-3,v.fifths());
        assertEquals(69,TunerView.pitch(442,442),.00001);assertEquals(55,TunerView.pitch(196,440),.01);
    }
}
