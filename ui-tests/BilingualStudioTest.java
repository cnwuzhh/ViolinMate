package org.violinmate;

import android.app.AlertDialog;
import android.app.Dialog;
import org.robolectric.shadows.ShadowDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ListAdapter;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-rUS-w320dp-h640dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BilingualStudioTest {
    private ActivityController<Main> controller;
    private Main activity;
    private View root;
    private void start(String language){
        Context c=RuntimeEnvironment.getApplication();
        c.getSharedPreferences("display",0).edit().putString("language",language).apply();
        controller=Robolectric.buildActivity(Main.class).setup();activity=controller.get();
        root=((ViewGroup)activity.findViewById(android.R.id.content)).getChildAt(0);
    }
    @After public void close(){if(controller!=null)controller.pause().stop().destroy();}
    private void collect(View v,List<String> labels){
        if(v.getVisibility()!=View.VISIBLE)return;
        if(v instanceof TextView){
            TextView t=(TextView)v;String name=t.getText().toString();labels.add(name);
            if(v instanceof Button){
                assertTrue(name,t.getWidth()>0);
                assertTrue(name,t.getRight()<=((ViewGroup)t.getParent()).getWidth());
                assertTrue(name,t.getLayout().getHeight()<=t.getHeight());
                for(int i=0;i<t.getLineCount();i++)assertEquals(name,0,t.getLayout().getEllipsisCount(i));
            }
        }
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),labels);}
    }
    private List<String> labels(){
        int w=activity.getResources().getConfiguration().screenWidthDp,h=activity.getResources().getConfiguration().screenHeightDp;
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);List<String> result=new ArrayList<>();collect(root,result);return result;
    }
    private void english(){
        start("en");activity.open("study03");String title=activity.rawTitle();
        assertEquals("换弦小练习 · 连弓、休止与三连音",title);
        assertEquals(Lang.title(title),activity.displayTitle());assertTrue(activity.displayTitle().contains("String"));
        assertTrue(labels().contains("Library"));assertTrue(labels().contains("More"));
        activity.navigate(Studio.PHRASE);assertTrue(labels().contains("Listen"));
        activity.navigate(Studio.EDIT);activity.value("region",2);
        List<String> shown=labels();assertTrue(shown.contains("Bow · Upper half"));assertTrue(shown.contains("Down bow"));
        assertTrue(shown.contains("Bar 1 · Note 1"));assertTrue(shown.contains("Tie next"));
        for(String s:shown)assertFalse(s,s.matches(".*[\\u4e00-\\u9fff].*"));
        activity.pickValue("region",ScoreData.REGIONS);AlertDialog region=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Upper half",region.getListView().getAdapter().getItem(2));region.dismiss();
        activity.finishEdit(false,Studio.PRACTICE);assertEquals(title,activity.rawTitle());
        activity.more();AlertDialog more=ShadowAlertDialog.getLatestAlertDialog();ListAdapter menu=more.getListView().getAdapter();
        assertEquals("语言 / Language",menu.getItem(6));assertEquals("Nextcloud sync",menu.getItem(7));more.dismiss();
        activity.catalog();Dialog library=ShadowDialog.getLatestDialog();assertTrue(library.isShowing());
        View catalog=library.getWindow().getDecorView().findViewWithTag("catalogRoot");assertNotNull(catalog);
        assertNotNull(catalog.findViewWithTag("catCloud"));
        String[] tabs={"Books","Practice","Manage"};
        for(int i=0;i<tabs.length;i++)assertEquals(tabs[i],((TextView)catalog.findViewWithTag("catTab"+i)).getText().toString());
        library.dismiss();
    }
    @Test public void englishReviewExplainsAttachmentAndMusicXml(){
        start("en");activity.open("study03");activity.navigate(Studio.PROOF);
        AlertDialog request=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Choose images",request.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals("Cancel",request.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
        TextView message=request.findViewById(android.R.id.message);assertTrue(message.getText().toString().contains("will not change the music"));
        request.dismiss();activity.more();AlertDialog more=ShadowAlertDialog.getLatestAlertDialog();
        more.getListView().performItemClick(null,4,4);
        TextView guide=ShadowAlertDialog.getLatestAlertDialog().findViewById(android.R.id.message);
        assertTrue(guide.getText().toString().contains("Import MusicXML or MXL"));
        assertTrue(guide.getText().toString().contains("Attach images to this score"));
    }
    @Test public void englishNarrowPhone(){english();}
    @Test @Config(qualifiers="en-rUS-w700dp-h360dp-land-mdpi") public void englishShortLandscape(){english();}
    @Test @Config(qualifiers="zh-rCN-w1024dp-h768dp-land-mdpi") public void chineseLocaleEnglishOverride(){english();}
    @Test public void chineseOverride(){
        start("zh");assertTrue(labels().contains("练习"));activity.navigate(Studio.EDIT);assertTrue(labels().contains("编谱"));
        assertEquals(activity.rawTitle(),activity.displayTitle());
    }
    @Test public void noTranslatedTitlesStored(){
        SharedPreferences db=RuntimeEnvironment.getApplication().getSharedPreferences("library",0);
        db.edit().putString("name:scale","我的练习").putString("name:custom","全弓").apply();
        start("en");activity.open("scale");assertEquals("我的练习",activity.displayTitle());
        activity.open("custom");assertEquals("全弓",activity.displayTitle());
        assertEquals("我的练习",db.getString("name:scale",null));
    }
}
