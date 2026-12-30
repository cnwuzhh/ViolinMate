package org.violinmate;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="zh-rCN-w360dp-h740dp-port-mdpi")
public class BilingualExtrasTest {
    private ActivityController<Main> controller;
    private Context language(String code){
        Context c=RuntimeEnvironment.getApplication();
        c.getSharedPreferences("display",0).edit().putString("language",code).apply();
        Lang.init(c);return c;
    }
    @After public void close(){
        if(controller!=null)controller.pause().stop().destroy();
        language("system");
    }
    private TextView find(View v,String text){
        if(text==null&&v instanceof EditText)return (EditText)v;
        if(text!=null&&v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView child=find(group.getChildAt(i),text);if(child!=null)return child;
            }
        }
        return null;
    }
    @Test public void tunerLabelsAndAccessibleMeter(){
        language("en");controller=Robolectric.buildActivity(Main.class).setup();Main a=controller.get();
        AlertDialog d=TunerDialog.show(a,new ScoreView(a),new Player(),new Listener(),440,hz->{});
        View root=d.getWindow().getDecorView();
        for(String label:new String[]{"Violin tuner","Auto","Enable microphone","Play reference tone"})assertNotNull(label,find(root,label));
        assertEquals("Lock string G3",find(root,"G").getContentDescription().toString());
        find(root,"A = 440 Hz").performClick();
        assertTrue(find(root,"A = 441 Hz").getContentDescription().toString().endsWith("441 Hz"));d.dismiss();
        TunerView meter=new TunerView(a);meter.update(440,0,440);
        assertTrue(meter.getContentDescription().toString().contains("On target"));
        meter.update(442,69,440);assertTrue(meter.getContentDescription().toString().contains("Sharp"));
        language("zh");meter.update(440,0,440);assertTrue(meter.getContentDescription().toString().contains("已对准中心"));
    }
    @Test public void gradeEditsDoNotRenameBuiltInScores(){
        language("en");controller=Robolectric.buildActivity(Main.class).setup();Main a=controller.get();a.open("study03");
        String original=a.rawTitle();a.files.choose();AlertDialog files=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Import MusicXML / MXL",files.getListView().getItemAtPosition(0));
        assertEquals("New score",files.getListView().getItemAtPosition(1));
        assertEquals("Rename or set grade",files.getListView().getItemAtPosition(7));
        files.getListView().performItemClick(null,7,7);Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog form=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(Lang.title(original),find(form.getWindow().getDecorView(),null).getText().toString());
        form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(original,a.rawTitle());
    }
    @Test public void accessibleScoreAndSource(){
        Context c=language("en");ScoreView score=new ScoreView(c);
        score.replace(new int[][]{{62,18,1,0,1,1,2},{64,6},{0,12}},4,4,2);
        String label=score.getContentDescription().toString();
        for(String expected:new String[]{"Bar 1","D4","dotted quarter note","down-bow","open string","position 1","Upper half"})
            assertTrue(label,label.contains(expected));
        score.select(2);assertTrue(score.getContentDescription().toString().contains("quarter rest"));
        assertTrue(new ProofView(c).getContentDescription().toString().contains("Pinch"));
        language("zh");score.select(0);assertTrue(score.getContentDescription().toString().contains("上半"));
    }
    @Test public void musicXmlAndUpdatesRemainInteroperable() throws Exception {
        String title="练习曲 & Étude";
        int[][] notes={{62,12,1,0,0,1,6}};
        byte[] saved=null;
        for(String code:new String[]{"zh","en"}){
            language(code);boolean english=code.equals("en");
            ByteArrayOutputStream out=new ByteArrayOutputStream();MusicXml.write(out,title,notes,4,4,2);
            if(saved!=null)assertArrayEquals(saved,out.toByteArray());saved=out.toByteArray();
            String xml=out.toString("UTF-8").replace("</measure>","<note><grace/></note></measure>");
            MusicXml.Song song=MusicXml.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            assertEquals(title,song.title);assertArrayEquals(notes,song.notes);assertTrue(song.warning.contains(english?"Grace notes":"倚音"));
            IOException failure=assertThrows(IOException.class,()->MusicXml.read(new ByteArrayInputStream(new byte[0])));
            assertTrue(failure.getMessage().contains(english?"empty":"为空"));
            Updates.Result result=Updates.parse(new JSONObject().put("tag_name","v1.2.3"),"1.0.1");
            assertEquals(english?"Update available":"发现新版本",result.title);
            assertTrue(result.message.contains("1.0.1"));assertTrue(result.link.endsWith("/tag/v1.2.3"));
        }
    }
}
