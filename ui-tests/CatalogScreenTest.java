package org.violinmate;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.*;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import static org.junit.Assert.*;
import static org.violinmate.CatalogStore.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-w1180dp-h800dp-land-mdpi")
public class CatalogScreenTest {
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
    @Test public void filteredSearchAndStarsStayAcrossViewsAndRecreation()throws IOException{
        assertTrue(store.group(true,null,"Studies",false));store.change(Collections.singleton("study03"),m->{m.book="Studies";m.tags="spiccato bow";});
        String raw=LibraryArchive.revision(a);show();assertEquals(3,size());tap("catBook0");assertEquals(1,size());tap("catTab2");
        assertEquals(raw,LibraryArchive.revision(a));tap("catFav:study03");assertTrue(get("study03").fav);
        tap("catGroup2");assertEquals(1,size());tap("catGroup0");((EditText)tag("catSearch")).setText("SPICCATO");layout();assertEquals(1,size());
        controller.recreate();a=controller.get();attach();assertTrue(tag("catTab2").isSelected());assertEquals(1,size());
        assertEquals("SPICCATO",((EditText)tag("catSearch")).getText().toString());
    }
    @Test public void multiSelectMoveThenTrashAndRestoreAreReversible(){
        String initial=a.id;store.group(true,null,"Book",false);show();tap("catTab2");tap("catCheck:scale");tap("catCheck:study03");
        press("Move to book");last().getListView().performItemClick(null,0,0);layout();
        assertEquals("Book",get("scale").book);assertEquals("Book",get("study03").book);assertEquals("",get("rieding").book);
        tap("catSelectAll");press("Move to trash");accept();assertEquals(0,size());tap("catGroup6");assertEquals(3,size());
        tap("catSelectAll");press("Restore");accept();tap("catGroup0");assertEquals(3,size());assertEquals(initial,a.id);assertEquals("Book",get("study03").book);
    }
    @Test public void createRenameAndRetireGroupsWithoutRewritingScores(){
        String before=a.getSharedPreferences("violin_score_v1",0).getString("scale",null);
        assertTrue(store.group(true,null,"Book",false));assertFalse(store.group(true,null,"Book",false));assertFalse(store.group(true,null,"@default",false));
        assertTrue(store.group(false,null,"Monday",false));store.change(Collections.singleton("scale"),m->{m.book="Book";m.lists.add(DEFAULT);m.lists.add("Monday");m.trash=true;});
        store.group(true,"Book","New",false);store.group(false,"Monday","Tuesday",false);assertTrue(get("scale").lists.contains("Tuesday"));
        assertEquals("New",get("scale").book);assertTrue(get("scale").trash);store.group(false,"Tuesday",null,false);store.group(true,"New",null,false);
        assertEquals(Collections.singleton(DEFAULT),get("scale").lists);assertEquals("",get("scale").book);assertTrue(get("scale").trash);
        assertEquals(before,a.getSharedPreferences("violin_score_v1",0).getString("scale",null));
    }
    @Test public void tabletDetailsCanEditTheSelectedRowWithoutOpeningIt(){
        a.open("study03");show();tap("catTab2");tap("catRow:scale");press("Edit details");
        EditText input=last().getWindow().getDecorView().findViewWithTag("catEditName");input.setText("G major");accept();
        assertEquals("G major",a.displayTitle("scale"));assertEquals("study03",a.id);press("Open score");assertEquals("scale",a.id);
    }
    @Test @Config(qualifiers="en-w360dp-h760dp-port-mdpi") public void phoneListMembershipAndRepeatedAdditionAreNonDestructive(){
        show();tap("catTab1");tap("catMulti");tap("catRow:scale");press("Add to list");last().getListView().performItemClick(null,0,0);layout();
        tap("catGroup5");assertEquals(1,size());tap("catMulti");tap("catRow:scale");press("Remove from list");assertEquals(0,size());
        tap("catGroup0");assertEquals(3,size());tap("catTab2");tap("catRow:scale");assertTrue(last().isShowing());assertNotNull(find(last().getWindow().getDecorView(),"Edit details"));
    }
    @Test public void copyIncludesIndependentOriginalButNotAnUnfinishedDraft()throws Exception{
        File original=new File(a.getFilesDir(),"study03.jpg");Files.write(original.toPath(),new byte[]{12,22,33});
        store.db.edit().putInt("photos:study03",1).putInt("pageSize:study03:0",22).apply();
        ScoreView score=new ScoreView(a);score.load("study03",null);score.beginSession();score.edit("up");
        assertTrue(store.drafts.contains("study03"));String id=store.copy("study03","Another score");
        assertNotEquals("study03",id);assertFalse(store.drafts.contains(id));assertEquals(22,store.db.getInt("pageSize:"+id+":0",-1));
        Files.write(original.toPath(),new byte[]{0});assertArrayEquals(new byte[]{12,22,33},Files.readAllBytes(new File(a.getFilesDir(),id+".jpg").toPath()));
        SharedPreferences db=a.getSharedPreferences("violin_score_v1",0);assertEquals(db.getString("study03",null),db.getString(id,null));
        store.db.edit().putInt("photos:study03",2).apply();try{store.copy("study03","Broken");fail();}catch(IOException expected){}
        assertEquals(4,store.all().size());
    }
    @Test public void actualMetadataSurvivesArchiveRestoreAndDeduplication()throws Exception{
        store.group(true,null,"Études",false);store.group(false,null,"Week 1",false);
        store.change(Collections.singleton("scale"),m->{m.tags="弓法";m.composer="Composer";m.tempo=86;m.number=12;m.book="Études";m.lists.add("Week 1");m.lists.add(DEFAULT);m.fav=true;});
        File zip=File.createTempFile("lib-",".zip",a.getCacheDir());LibraryArchive.write(a,zip);
        store.db.edit().remove("catalog:scale").remove(BOOKS).remove(LISTS).apply();
        assertEquals(0,LibraryArchive.restore(a,zip));assertEquals(0,LibraryArchive.restore(a,zip));
        Item item=get("scale");assertTrue(item.fav);assertEquals(12,item.number);assertEquals(86,item.tempo);assertEquals("弓法",item.tags);assertTrue(item.lists.contains(DEFAULT));assertTrue(item.lists.contains("Week 1"));
        assertEquals(Collections.singletonList("Études"),store.names(true));assertEquals(3,store.all().size());
    }
}
