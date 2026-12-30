package org.violinmate;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-w390dp-h844dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CatalogArtTest {
    private Main activity;
    private SharedPreferences scores;
    private ExecutorService reader;

    @Before public void create() throws Exception {
        activity=Robolectric.buildActivity(Main.class).setup().get();
        scores=activity.getSharedPreferences("violin_score_v1",0);
        Field f=CatalogArt.class.getDeclaredField("READER");f.setAccessible(true);
        reader=(ExecutorService)f.get(null);
    }
    private Bitmap draw(View view,int width,int height){
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        view.layout(0,0,width,height);
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));return image;
    }
    private Bitmap loaded(View view,int width,int height) throws Exception {
        draw(view,width,height).recycle();
        reader.submit(()->{}).get(5,TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return draw(view,width,height);
    }
    private String quarter(int midi){
        ScoreData data=new ScoreData();
        for(int j=0;j<24;j++)data.notes.add(new ScoreData.Note(midi));
        return data.encode();
    }
    @Test public void bothCoverSizesPreservePaletteSpineAndPattern(){
        int[] colors={0xff164e48,0xfff1dfbb,0xffcde1dd,0xff253c56};
        for(int i=0;i<4;i++){
            String title="练习曲 / Long title for violin volume "+i;
            View book=CatalogArt.cover(activity,title,i-4);
            assertEquals(title,book.getContentDescription());
            for(int w:new int[]{150,205}){
                int h=w==150?120:168;
                Bitmap image=draw(book,w,h);
                assertEquals(colors[i],image.getPixel(w/2,h/20));
                assertNotEquals(colors[i],image.getPixel((int)(w*.06f),h/3));
                int decorated=0;
                for(int y=h*3/5;y<h-7;y++)for(int x=w/8;x<w-8;x++)
                    if(image.getPixel(x,y)!=colors[i])decorated++;
                assertTrue(decorated>w);image.recycle();
            }
        }
        assertEquals("Untitled",CatalogArt.cover(activity,"  ",0).getContentDescription());
    }
    @Test public void usesRealNotesAtBothSizesWithoutOpeningOrMigratingScores() throws Exception {
        SharedPreferences library=activity.getSharedPreferences("library",0);
        SharedPreferences drafts=activity.getSharedPreferences("violin_score_drafts_v1",0);
        scores.edit().putString("low",quarter(60)).putString("high",quarter(79))
                .putString("old","[[64,2,0,-1,false],[67,2,0,-1,false]]").commit();
        drafts.edit().putString("old","not a score").commit();
        Map<String,?> saved=scores.getAll(),entries=library.getAll(),draft=drafts.getAll();
        for(int w:new int[]{80,240,460}){
            boolean small=w==80;int h=small?52:w==240?100:125;
            Bitmap low=loaded(CatalogArt.preview(activity,"low",small),w,h);
            Bitmap high=loaded(CatalogArt.preview(activity,"high",small),w,h);
            assertFalse(low.sameAs(high));assertEquals(Color.WHITE,low.getPixel(10,5));
            View old=CatalogArt.preview(activity,"old",small);
            loaded(old,w,h).recycle();assertEquals("Score preview",old.getContentDescription());
            low.recycle();high.recycle();
        }
        assertEquals(saved,scores.getAll());assertEquals(entries,library.getAll());assertEquals(draft,drafts.getAll());
    }
    @Test public void staleBackgroundResultCannotReplaceNewerScore() throws Exception {
        CountDownLatch gate=new CountDownLatch(1);
        reader.submit(()->{gate.await(5,TimeUnit.SECONDS);return null;});
        View view=CatalogArt.preview(activity,"changing",true);
        try{
            scores.edit().putString("changing",quarter(64)).commit();draw(view,80,52).recycle();
            scores.edit().putString("changing",quarter(72)).commit();draw(view,80,52).recycle();
        }finally{gate.countDown();}
        Bitmap result=loaded(view,80,52);
        scores.edit().putString("reference",quarter(72)).commit();
        assertTrue(result.sameAs(loaded(CatalogArt.preview(activity,"reference",true),80,52)));
        scores.edit().putString("changing",quarter(67)).commit();
        assertFalse(result.sameAs(loaded(view,80,52)));
    }
    @Test public void emptyOrDamagedPreviewIsLocalizedWithoutReplacingStorage() throws Exception {
        scores.edit().putString("damaged","{bad").putString("blank","[]").commit();
        for(String code:new String[]{"zh","en"}){
            activity.getSharedPreferences("display",0).edit().putString("language",code).commit();Lang.init(activity);
            for(String id:new String[]{null,"missing","blank","damaged"}){
                View v=CatalogArt.preview(activity,id,true);loaded(v,80,52).recycle();
                boolean bad="damaged".equals(id);
                assertEquals(code.equals("zh")?(bad?"无法预览":"暂无曲谱"):(bad?"Unavailable":"No score"),v.getContentDescription());
            }
        }
        assertEquals("{bad",scores.getString("damaged",null));assertFalse(scores.contains("missing"));
    }
}
