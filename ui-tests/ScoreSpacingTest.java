package org.violinmate;

import android.app.AlertDialog;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-sw768dp-w1024dp-h768dp-land-mdpi")
public class ScoreSpacingTest {
    private static void size(View v,int w,int h){
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private static int[][] notes(){
        int[][] rows=new int[240][];
        for(int i=0;i<rows.length;i++)rows[i]=new int[]{i%2==0?69:71,3};
        return rows;
    }
    private static ScorePage page(ScoreView score)throws Exception{
        Field f=ScoreView.class.getDeclaredField("page");f.setAccessible(true);return (ScorePage)f.get(score);
    }
    private void checkTablet(int density)throws Exception{
        ScoreView score=new ScoreView(RuntimeEnvironment.getApplication());score.replace(notes(),2,4,1);
        assertEquals(ScoreView.AUTO,score.spacingMode());
        assertEquals(density,score.getResources().getDisplayMetrics().density,.01f);
        score.select(171);score.range(80,191);int[][] before=score.fullNotes();
        int[] counts={4,2,5,6};
        for(int mode=0;mode<4;mode++){
            score.spacingMode(mode);size(score,1024*density,624*density);ScorePage page=page(score);
            assertEquals(counts[mode],page.firstRowBars());assertEquals(counts[mode],score.previewBars(mode));
            assertEquals(171,score.index());assertEquals(80,score.rangeStart());assertEquals(191,score.rangeEnd());
            assertTrue(score.noteY()>0&&score.noteY()<score.getHeight());
            for(int i=0;i<score.size();i++){
                assertEquals(i,page.hit(page.x(i),page.headY(i)));
                assertEquals(page.line(i/8*8),page.line(i));
            }
            size(score,1280*density,624*density);assertTrue(page.firstRowBars()>=counts[mode]);
        }
        assertArrayEquals(before,score.fullNotes());assertEquals(29,score.barNumber(239));
        score.spacingMode(ScoreView.AUTO);size(score,800*density,960*density);assertEquals(3,page(score).firstRowBars());
        size(score,1280*density,600*density);assertEquals(5,page(score).firstRowBars());
        score.focus(80,95);size(score,900*density,600*density);assertEquals(80,page(score).hit(0,0));
        assertEquals(95,page(score).hit(9999,0));
    }
    @Test public void measuredWidthAndModes()throws Exception{checkTablet(1);}
    @Test @Config(qualifiers="en-sw768dp-w1024dp-h768dp-land-xhdpi") public void sameDpAtDoubleResolution()throws Exception{checkTablet(2);}
    @Test public void markingsGetExtraSpaceAndHitTestingUsesIt(){
        ScoreData s=new ScoreData();s.meter(2,4,0);
        for(int[] row:notes())s.notes.add(new ScoreData.Note(row));s.prepare();
        ScorePage p=new ScorePage();p.layout(s,819,22);int plain=p.firstRowBars();
        for(int i=0;i<s.notes.size();i+=2)s.notes.get(i).pitch=66;
        s.prepare();p.layout(s,819,22);assertTrue(p.firstRowBars()<plain);
        for(int i=0;i<s.notes.size();i++)assertEquals(i,p.hit(p.x(i),p.headY(i)));
    }
    @Test public void cancelDoesNotPersistAndApplyOnlyChangesDisplay()throws Exception{
        Main a=Robolectric.buildActivity(Main.class).setup().get();a.open("study03");
        Field f=Main.class.getDeclaredField("score");f.setAccessible(true);ScoreView v=(ScoreView)f.get(a);
        size(v,1024,624);String before=LibraryArchive.revision(a);
        for(int button:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE}){
            a.settings();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();View root=d.getWindow().getDecorView();
            Spinner choices=root.findViewWithTag("scoreSpacing");assertEquals(0,choices.getSelectedItemPosition());
            choices.setSelection(ScoreView.COMPACT);Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(((TextView)root.findViewWithTag("spacingPreview")).getText().length()>0);
            d.getButton(button).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();
            int expected=button==AlertDialog.BUTTON_POSITIVE?ScoreView.COMPACT:ScoreView.AUTO;
            assertEquals(expected,v.spacingMode());assertEquals(expected,new ScoreView(a).spacingMode());assertEquals(before,LibraryArchive.revision(a));
        }
    }
    @Test @Config(qualifiers="en-sw360dp-w360dp-h740dp-port-xxhdpi") public void phoneFitsOneBarAndPreservesItsTaps()throws Exception{
        ScoreView view=new ScoreView(RuntimeEnvironment.getApplication());view.replace(notes(),2,4,1);size(view,1080,1560);
        assertEquals(1,page(view).firstRowBars());view.select(6);float x=view.noteX(),y=view.noteY();view.select(0);
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(0,0,action,x,y,0);view.onTouchEvent(event);event.recycle();
        }
        assertEquals(6,view.index());
    }
}
