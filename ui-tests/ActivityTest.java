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
 @Test @Config(qualifiers="sw900dp-w1366dp-h900dp-land-xhdpi")
 public void tabletCapsShortAndLongScores() throws Exception {
  Main a=Robolectric.buildActivity(Main.class).setup().get();
  ScoreView v=new ScoreView(a);
  Field scale=ScoreView.class.getDeclaredField("scale");scale.setAccessible(true);
  for(int count:new int[]{4,160}){
   int[] notes=new int[count];java.util.Arrays.fill(notes,69);v.load(null,notes);
   for(int width:new int[]{2732,1800}){
    int height=4532-width;
    v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
    float staffDp=scale.getFloat(v)*40/v.getResources().getDisplayMetrics().density;
    assertEquals(50,staffDp,.01f);assertEquals(width,v.getMeasuredWidth());
   }
  }
 }
 @Test @Config(qualifiers="sw390dp-w844dp-h390dp-land-mdpi")
 public void phoneLandscapeKeepsExistingScale() throws Exception {
  ScoreView v=new ScoreView(Robolectric.buildActivity(Main.class).setup().get());
  v.load(null,new int[]{62,64,66,67});
  v.measure(View.MeasureSpec.makeMeasureSpec(844,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(390,View.MeasureSpec.EXACTLY));
  Field scale=ScoreView.class.getDeclaredField("scale");scale.setAccessible(true);
  assertEquals(2.4f,scale.getFloat(v),.01f);
 }
 private void exercise(int w,int h)throws Exception{
  Main a=Robolectric.buildActivity(Main.class).setup().get();
  Field f=Main.class.getDeclaredField("score");f.setAccessible(true);ScoreView v=(ScoreView)f.get(a);
  View page=(View)v.getParent().getParent();page.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));page.layout(0,0,w,h);
  System.out.println(w+"x"+h+" score: "+v.getWidth()+"x"+v.getHeight());assertTrue(v.getHeight()>110);
  int duration=0;for(int[] n:v.notes())duration+=n[1];assertEquals(192,duration);assertEquals(78,v.target());
  v.edit("downbow");v.edit("up");v.edit("insert");v.edit("undo");v.load("rieding",null);assertEquals(79,v.target());assertEquals(17,v.notes().length);
 }
}
