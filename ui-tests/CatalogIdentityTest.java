package org.violinmate;

import android.app.AlertDialog;
import android.app.Dialog;
import android.os.Looper;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.ViewGroup;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowAlertDialog;
import java.time.Duration;
import static org.junit.Assert.*;
import static org.violinmate.CatalogStore.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-w1180dp-h800dp-land-mdpi")
public class CatalogIdentityTest {
    ActivityController<Main> controller;Main a;CatalogStore store;Dialog dialog;View root;
    @Before public void start(){controller=Robolectric.buildActivity(Main.class).setup();a=controller.get();store=new CatalogStore(a);}
    @After public void stop(){controller.pause().stop().destroy();}
    void show(){a.catalog();attach();}
    void attach(){dialog=ShadowDialog.getLatestDialog();root=dialog.getWindow().getDecorView().findViewWithTag("catalogRoot");assertNotNull(root);layout();}
    void layout(){
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(140));
        int w=a.getResources().getConfiguration().screenWidthDp,h=a.getResources().getConfiguration().screenHeightDp;
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);
    }
    View tag(String s){View v=root.findViewWithTag(s);assertNotNull(s,v);return v;}
    void tap(String s){assertTrue(tag(s).performClick());layout();}
    View find(View v,String label){
        if(v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View child=find(g.getChildAt(i),label);if(child!=null)return child;}}
        return null;
    }
    void press(String label){View b=find(root,label);assertNotNull(label,b);assertTrue(b.performClick());layout();}
    AlertDialog last(){return ShadowAlertDialog.getLatestAlertDialog();}
    void accept(){last().getButton(AlertDialog.BUTTON_POSITIVE).performClick();layout();}
    Item get(String key){return new Item(store.db,key);}
    int size(){ListView list=(ListView)tag("catRows");return list.getCount()-list.getHeaderViewsCount();}
    @Test @Config(sdk=35) public void libraryKeepsImmersiveWindowAcrossFocusAndKeyboardChanges(){
        show();Window window=dialog.getWindow();
        int behavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE;
        assertEquals(behavior,window.getInsetsController().getSystemBarsBehavior());
        press("Filter");assertTrue(last().isShowing());last().dismiss();layout();
        window.getInsetsController().setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
        dialog.onWindowFocusChanged(true);
        assertEquals(behavior,window.getInsetsController().getSystemBarsBehavior());
        WindowInsets.Builder insets=new WindowInsets.Builder();
        insets.setInsets(WindowInsets.Type.systemBars(),Insets.of(0,28,0,54));
        root.dispatchApplyWindowInsets(insets.build());assertEquals(0,root.getPaddingTop());assertEquals(0,root.getPaddingBottom());
        insets.setDisplayCutout(new DisplayCutout(Insets.of(44,0,0,0),new Rect(0,133,44,161),null,null,null));
        insets.setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,230));
        root.dispatchApplyWindowInsets(insets.build());assertEquals(230,root.getPaddingBottom());assertEquals(44,root.getPaddingLeft());
        root.dispatchApplyWindowInsets(new WindowInsets.Builder().build());assertEquals(0,root.getPaddingBottom());assertEquals(0,root.getPaddingLeft());
        tap("catTab2");RuntimeEnvironment.setQualifiers("en-w800dp-h1180dp-port-mdpi");
        controller.recreate();a=controller.get();attach();assertTrue(tag("catTab2").isSelected());
        assertTrue(root.getWidth()<root.getHeight());
        assertEquals(behavior,dialog.getWindow().getInsetsController().getSystemBarsBehavior());
        dialog.onBackPressed();a.onWindowFocusChanged(true);assertFalse(dialog.isShowing());
        assertEquals(behavior,a.getWindow().getInsetsController().getSystemBarsBehavior());
    }
    private String createWithTitle(String title){
        a.newFromCatalog("");last().getListView().performItemClick(null,0,0);Shadows.shadowOf(Looper.getMainLooper()).idle();
        ViewGroup content=last().getWindow().getDecorView().findViewById(android.R.id.content);
        EditText input=firstInput(content);assertNotNull(input);input.setText(title);last().getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(title,a.rawTitle());return a.id;
    }
    private EditText firstInput(View v){
        if(v instanceof EditText)return (EditText)v;
        if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                EditText found=firstInput(group.getChildAt(i));if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void newAndRenamedScoresAcceptSameTitle(){
        String one=createWithTitle("Same"),two=createWithTitle("Same");
        assertNotEquals(one,two);show();tap("catTab2");tap("catRow:scale");press("Edit details");
        EditText title=last().getWindow().getDecorView().findViewWithTag("catEditName");title.setText("Same");accept();
        ((EditText)tag("catSearch")).setText("Same");layout();assertEquals(3,size());
        for(String key:new String[]{one,two,"scale"})assertEquals("Same",a.displayTitle(key));
    }
    @Test public void sameTitleAndIdenticalScoreRemainIndependentAcrossActions()throws Exception{
        String title="Exercise in D";String one=store.copy("scale",title),two=store.copy("scale",title);
        assertNotEquals(one,two);show();tap("catTab2");((EditText)tag("catSearch")).setText(title);layout();assertEquals(2,size());
        String first=((TextView)tag("catMeta:"+one)).getText().toString();
        String second=((TextView)tag("catMeta:"+two)).getText().toString();
        assertNotEquals(first,second);assertFalse(first.contains(one));assertFalse(second.contains(two));
        assertNotNull(find(tag("catRow:"+one),title));assertNotNull(find(tag("catRow:"+two),title));
        tap("catFav:"+one);assertTrue(get(one).fav);assertFalse(get(two).fav);
        tap("catCheck:"+two);press("Move to trash");accept();assertEquals(1,size());
        assertEquals(first,((TextView)tag("catMeta:"+one)).getText().toString());
        tap("catGroup6");assertEquals(second,((TextView)tag("catMeta:"+two)).getText().toString());
        tap("catCheck:"+two);press("Restore");accept();tap("catGroup0");
        ((EditText)tag("catSearch")).setText(title);layout();tap("catRow:"+two);press("Open score");
        assertEquals(two,a.id);assertEquals(title,a.rawTitle());assertEquals(title,a.displayTitle(one));
    }
}
