package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Inspect real Canvas output in staff units without relying on text rasterization. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BeamLayoutTest {
    private final ScorePage page=new ScorePage();
    private ScoreData notes(int count,int pitch,int ticks){
        ScoreData s=new ScoreData();
        for(int i=0;i<count;i++)s.notes.add(new ScoreData.Note(new int[]{pitch,ticks}));
        s.prepare();return s;
    }
    private Bitmap draw(int width,int cursor){
        Bitmap image=Bitmap.createBitmap(width,(int)Math.ceil(page.rows()*page.row),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(image);canvas.drawColor(Color.WHITE);
        page.draw(canvas,0,page.rows(),cursor,-1,-1,null);return image;
    }
    private static boolean dark(Bitmap image,int x,int y){
        int color=image.getPixel(x,y);
        return Color.green(color)<100&&Color.blue(color)<120;
    }
    // Beam strips are heavier and darker than the staff lines behind them.
    private int bands(Bitmap image,int r,float x){
        int result=0,length=0;
        for(int y=(int)page.staff(r)-22;y<page.staff(r)+64;y++){
            if(dark(image,Math.round(x),y)){if(++length==3)result++;}else length=0;
        }
        return result;
    }
    // A thin barline can be divided across two antialiased pixels.
    private boolean vertical(Bitmap image,int x,int row){
        int y=(int)page.staff(row)+5;
        return Color.green(image.getPixel(x,y))<192||Color.green(image.getPixel(x-1,y))<192;
    }
    private float middle(int i){return (page.x(i)+page.x(i+1))*.5f;}
    @Test public void singleAndDoubleBeamsBreakAtGroupRestAndBar(){
        ScoreData s=notes(8,69,6);page.layout(s,563);Bitmap image=draw(563,1);
        for(int i=0;i<7;i++)assertEquals("eighth "+i,i==3?0:1,bands(image,0,middle(i)));
        s=notes(8,74,3);s.notes.get(2).pitch=0;s.notes.get(6).boundary=1;s.prepare();
        assertFalse(s.notes.get(5).beamNext);
        page.layout(s,563);image=draw(563,-1);
        assertEquals(2,bands(image,0,middle(0)));
        assertEquals(0,bands(image,0,middle(1)));
        assertEquals(0,bands(image,0,middle(2)));
        assertEquals(2,bands(image,0,middle(4)));
        assertEquals(2,bands(image,0,middle(6)));
        assertTrue(vertical(image,Math.round(middle(5)),0));
    }
    @Test public void mixedDurationsUseShortSecondaryHookNotAnotherFullBeam(){
        ScoreData s=notes(2,69,3);s.notes.get(0).ticks=9;s.notes.get(0).join=1;s.prepare();
        page.layout(s,243);Bitmap image=draw(243,-1);
        assertEquals(1,bands(image,0,middle(0)));
        assertEquals(2,bands(image,0,page.x(1)-7));
        assertEquals(0,bands(image,0,page.x(1)+17));
    }
    @Test public void honorMeasureThenGroupAndOnlyIndicateRealBarlines(){
        ScoreData s=notes(16,69,6);page.layout(s,443);
        assertEquals(0,page.line(7));assertEquals(1,page.line(8));assertEquals(2,page.rows());
        s.fifths=1;s.prepare();page.layout(s,350);
        assertEquals(0,page.line(7));assertEquals(1,page.line(8));
        s.fifths=0;s.prepare();page.layout(s,313); // Enough for five notes; take a whole group of four.
        for(int i=0;i<16;i++)assertEquals(i/4,page.line(i));
        Bitmap image=draw(313,-1);
        int end=image.getWidth()-9;
        assertFalse(vertical(image,end,0));
        assertTrue(vertical(image,end,1));
        assertEquals(1,bands(image,0,middle(2)));
        assertEquals(1,bands(image,1,middle(4)));
        assertEquals(0,bands(image,0,end-6));
        page.layout(s,209); // A four-note group itself cannot fit; split two and two.
        assertEquals(0,page.line(1));assertEquals(1,page.line(2));assertEquals(1,page.line(3));
        for(int i=0;i<16;i++)assertEquals(i,page.hit(page.x(i),page.headY(i)));
    }
    @Test public void excerptKeepsAbsoluteIndicesAndDragDoesNotMutateGroups()throws Exception{
        ScoreData s=notes(12,69,3);s.notes.get(1).slur=true;s.notes.get(2).finger=3;
        ScoreData.Stroke mark=new ScoreData.Stroke(1);mark.add(0,-15);mark.add(3,-15);s.ink.add(mark);
        String before=s.encode();page.focus(1,3);page.layout(s,335);
        assertEquals(1,page.rows());assertEquals(1,page.hit(0,page.staff(0)));
        assertEquals(3,page.hit(334,page.staff(0)));
        Bitmap original=draw(335,2);assertEquals(2,bands(original,0,middle(1)));
        int ink=original.getPixel(Math.round(page.x(1)+1),(int)page.staff(0)-15);
        assertTrue(Color.red(ink)>Color.blue(ink));
        page.preview=new ScoreData.Note(s.notes.get(2).row());page.preview.step=6;
        Bitmap changed=draw(335,2);
        assertEquals(2,bands(changed,0,middle(1)));
        assertEquals(2,bands(changed,0,middle(2)));
        assertEquals(0,bands(changed,0,page.x(3)+25));
        page.preview=null;assertEquals(before,s.encode());
        ScorePage print=new ScorePage();print.layout(s,835);
        Bitmap sheet=Bitmap.createBitmap(595,842,Bitmap.Config.ARGB_8888);sheet.eraseColor(Color.WHITE);
        print.printPage(new Canvas(sheet),"Beams",0);
        int x=Math.round(30+.64f*(print.x(0)+print.x(1))*.5f);
        assertTrue(dark(sheet,x,Math.round(55+.64f*(print.staff(0)-5))));
        assertEquals(before,s.encode());
    }
}
