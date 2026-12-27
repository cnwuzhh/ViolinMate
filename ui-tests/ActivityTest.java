package org.violinmate;
import android.view.*;
import java.lang.reflect.Field;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="w1024dp-h768dp-land-mdpi")
public class ActivityTest {
 @Test public void tablet() throws Exception { exercise(1024,768); }
 @Config(qualifiers="w360dp-h720dp-port-mdpi") @Test public void phone() throws Exception { exercise(360,720); }
 @Config(qualifiers="w720dp-h320dp-land-mdpi") @Test public void small() throws Exception { exercise(720,320); }
 private void exercise(int w,int h)throws Exception{
  Main a=Robolectric.buildActivity(Main.class).setup().get();
  Field f=Main.class.getDeclaredField("score");f.setAccessible(true);ScoreView v=(ScoreView)f.get(a);
  View page=(View)v.getParent().getParent();page.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));page.layout(0,0,w,h);
  System.out.println(w+"x"+h+" score: "+v.getWidth()+"x"+v.getHeight());assertTrue(v.getHeight()>110);
  int duration=0;for(int[] n:v.notes())duration+=n[1];assertEquals(192,duration);assertEquals(78,v.target());
  v.edit("downbow");v.edit("up");v.edit("insert");v.edit("undo");v.load("rieding",null);assertEquals(79,v.target());assertEquals(17,v.notes().length);
 }
}
