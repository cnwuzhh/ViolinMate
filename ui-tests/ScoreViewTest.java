package org.violinmate;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="mdpi")
public class ScoreViewTest {
    private ScoreView view;
    private Context context;
    @Before public void setup() {
        context=RuntimeEnvironment.getApplication();
        view=new ScoreView(context);
        view.load("exercise",new int[]{62,64,65,67,69,71,72,74});
    }
    @Test public void rhythmsMetersRests() {
        assertEquals(3,view.barEnd(0));
        assertEquals(4,view.barStart(7));
        view.edit("shorter");view.edit("shorter");assertEquals(3,view.notes()[0][1]);
        view.edit("triplet");assertEquals(2,view.notes()[0][1]);
        view.edit("triplet");view.edit("longer");view.edit("dot");assertEquals(9,view.notes()[0][1]);
        view.edit("rest");assertEquals(0,view.target());view.edit("rest");assertEquals(62,view.target());
        view.replace(new int[][]{{62,4},{64,4},{65,4},{0,6},{67,12},{70,6},{72,12}},3,8,-2);
        assertEquals(3,view.barEnd(0)); assertEquals(4,view.barStart(5));
        assertEquals(6,view.barStart(6));assertEquals(6,view.barEnd(6));
        view.meter(2,4,3);assertEquals(4,view.barEnd(0));
        view.edit("undo");assertEquals(-2,view.fifths());
        view.load("exercise",null);assertEquals(3,view.beats());assertEquals(8,view.unit());
        assertArrayEquals(new int[]{0,6},view.notes()[3]);
    }
    @Test public void selectionSlursAndFingerings() {
        view.range(5,1);view.connect(3,1);view.edit("autoBow");
        int[][] rows=view.fullNotes();
        assertEquals(0,rows[0][2]);assertEquals(1,rows[1][2]);assertEquals(1,rows[2][4]);
        assertEquals(0,rows[3][2]);assertEquals(-1,rows[4][2]);assertEquals(1,rows[5][2]);
        view.select(2);view.edit("rest");assertEquals(0,view.fullNotes()[1][4]);
        view.edit("undo");view.edit("position");view.edit("region");view.edit("finger");
        view.edit("insert");assertEquals(6,view.rangeEnd());view.edit("undo");
        assertEquals(1,view.rangeStart());assertEquals(5,view.rangeEnd());
        view.load("exercise",null);
        assertArrayEquals(new int[]{65,12,0,0,1,1,1},view.fullNotes()[2]);
        view.connect(1,3);assertEquals(0,view.fullNotes()[2][4]);
    }
    private void layout() {
        view.measure(View.MeasureSpec.makeMeasureSpec(350,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY));
        view.layout(0,0,350,300);
    }
    private void event(int action,float x,float y) {
        MotionEvent e=MotionEvent.obtain(0,1,action,x,y,0);view.onTouchEvent(e);e.recycle();
    }
    private int strokes() throws Exception {
        return new JSONObject(context.getSharedPreferences("violin_score_v1",0).getString("exercise",null))
                .getJSONArray("ink").length();
    }
    @Test public void inkPersistsAcrossAppendAndUndo() throws Exception {
        layout();view.ink(true);event(MotionEvent.ACTION_DOWN,102,52);event(MotionEvent.ACTION_UP,128,60);
        assertEquals(1,strokes());view.append(new int[]{60,62});
        assertEquals(8,view.index());assertEquals(1,strokes());
        view.edit("clearInk");assertEquals(0,strokes());view.edit("undo");assertEquals(1,strokes());
        view.edit("undo");assertEquals(8,view.size());view.edit("undo");assertEquals(0,strokes());
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void drawsAndPaginates() throws Exception {
        int[][] notes=new int[320][];
        for(int i=0;i<notes.length;i++)notes[i]=new int[]{i%9==0?0:55+i%42,new int[]{2,3,4,6,8,9,12,18,24,48}[i%10],1,2,1,3,5};
        view.replace(notes,6,8,7);view.range(0,150);layout();
        view.draw(new Canvas(Bitmap.createBitmap(350,300,Bitmap.Config.ARGB_8888)));
        // Robolectric 4.14 does not implement the PdfDocument native backend.
        // Exercise the same pagination and each print canvas on native bitmaps.
        ScoreData data=ScoreData.decode(context.getSharedPreferences("violin_score_v1",0).getString("exercise",null));
        data.prepare();ScorePage page=new ScorePage();page.layout(data,835);
        assertTrue(page.pageCount()>1);
        for(int i=0;i<page.pageCount();i++) {
            Bitmap sheet=Bitmap.createBitmap(595,842,Bitmap.Config.ARGB_8888);
            page.printPage(new Canvas(sheet),"Etude",i);
            boolean staffVisible=false;
            for(int y=60;y<220;y++)if(sheet.getPixel(110,y)!=0)staffVisible=true;
            assertTrue(staffVisible);sheet.recycle();
        }
    }
}
