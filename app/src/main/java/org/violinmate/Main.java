package org.violinmate;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static org.violinmate.Studio.*;
import static org.violinmate.Lang.tr;

public class Main extends Activity {
    private final Player audio=new Player();
    private final Listener mic=new Listener();
    private final Practice practice=new Practice();
    private SharedPreferences library,device;
    private View emptyLibrary;
    private boolean draftPending,proofPending;
    private ScoreView score;
    LibraryFiles files;
    TextView status;
    ImageView original;
    private FrameLayout page;
    Studio ui;
    Ensemble band;
    TakeRecorder take;
    boolean record,click;
    private boolean recording,duetPlaying,both;
    boolean recordPass;
    boolean metroOnly(){return metronome;}
    private int playedBar=-1,initialTick;
    int screen=PRACTICE,bpm,start=-1,end=-1,mode;
    boolean running,quick,full,fold,writing,loop,violin;
    private final Runnable hideHint=()->status.setVisibility(View.GONE);
    String id;
    private int reference,preBars,division,speedStep,requested,from,to,practiceTempo,round,session;
    private boolean echo,metronome,following;
    private AlertDialog tuner;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable box(int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(10));return g;
    }
    TextView text(String s,int size){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(INK);
        t.setPadding(dp(8),dp(4),dp(8),dp(4));t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private Button button(LinearLayout row,String name,View.OnClickListener action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(name);b.setTextSize(14);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(12),0,dp(12),0);toggle(b,false);b.setOnClickListener(action);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(44));p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,p);return b;
    }
    private void toggle(Button b,boolean on){
        b.setBackground(box(on?TEAL:0xffe1eee9));b.setTextColor(on?Color.WHITE:TEAL);
    }
    private LinearLayout row(LinearLayout parent){
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(line);parent.addView(scroll,-1,-2);return line;
    }
    ScrollView scroll(View child){ScrollView s=new ScrollView(this);s.addView(child);return s;}
    Spinner spinner(LinearLayout parent,String label,String[] items,int index){
        LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);
        boolean stack=getResources().getConfiguration().screenWidthDp<400 && label.length()>4;
        if(stack)r.setOrientation(LinearLayout.VERTICAL);
        r.addView(text(label,14),stack?-1:dp(100),-2);Spinner s=new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,items));
        s.setSelection(index);r.addView(s,new LinearLayout.LayoutParams(stack?-1:0,dp(48),stack?0:1));parent.addView(r);return s;
    }
    void message(String title,String body){
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton(tr("知道了","OK"),null).show();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Lang.init(this);
        library=getSharedPreferences("library",0);
        device=getSharedPreferences("catalog_device",0);
        bpm=library.getInt("tempo",80);reference=library.getInt("hz",440);
        preBars=library.getInt("pre",0);division=library.getInt("division",1);speedStep=library.getInt("step",0);
        violin=library.getBoolean("violin",true);click=library.getBoolean("click",false);
        page=new FrameLayout(this);page.setBackgroundColor(Color.WHITE);
        page.setOnApplyWindowInsetsListener((v,w)->{
            if(Build.VERSION.SDK_INT>=28 && w.getDisplayCutout()!=null){
                DisplayCutout cut=w.getDisplayCutout();
                v.setPadding(cut.getSafeInsetLeft(),cut.getSafeInsetTop(),cut.getSafeInsetRight(),cut.getSafeInsetBottom());
            }else v.setPadding(0,0,0,0);
            return w;
        });
        setContentView(page);immersive();
        LinearLayout desk=new LinearLayout(this);
        desk.setOrientation(getResources().getConfiguration().orientation==2?0:1);
        original=new ImageView(this);original.setScaleType(ImageView.ScaleType.FIT_CENTER);original.setBackgroundColor(0xffdededa);
        original.setOnClickListener(v->files.zoom());original.setOnLongClickListener(v->{files.pages();return true;});
        score=new ScoreView(this);files=new LibraryFiles(this,library,score);
        band=new Ensemble(this,score);take=new TakeRecorder(this);mic.setRecorder(take);
        take.position=bar->{score.selectBar(bar);band.forgetPosition();if(band.layout()!=0)band.sheet.position(band.time(score.index()));};
        take.retry=this::retry;
        score.countListener=this::countIn;
        for(View surface:new View[]{original,score,band.sheet})desk.addView(surface);
        page.addView(desk,new FrameLayout.LayoutParams(-1,-1));
        ui=new Studio(this,page,desk,score);
        status=text("",14);status.setMaxLines(3);status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setTextColor(Color.WHITE);status.setBackground(box(0xf2203543));status.setVisibility(View.GONE);status.setElevation(dp(7));
        page.addView(status,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM));
        score.setOnClickListener(v->{band.forgetPosition();if(editing()||quick){ui.update();preview();}else if(!running)hint(score.getContentDescription().toString());});
        score.longNote=()->{if(!running&&!full&&!band.active()&&screen==PRACTICE)quickEdit();};
        score.blankTap=()->{if(quick)endQuick();else if(full)fullscreen(false);};
        score.afterPitch=()->{ui.update();preview();};
        files.restoreImport(state);
        seed();seedEtude();
        boolean catalogOpen=state!=null&&CatalogScreen.wasOpen(state);
        String last=state==null?library.getString("last","rieding"):state.getString("id");
        if(!available(last))last=firstAvailable();
        // Rebinding after rotation, restore or a locale change is not a new visit.
        loadScore(last,true,false);
        if(state!=null&&id!=null&&id.equals(state.getString("id"))){
            band.restore(state);
            requested=0;loop=state.getBoolean("loop");
            int cursor=state.getInt("cursor");score.select(cursor);
            start=state.getInt("start",-1);end=state.getInt("end",-1);
            int restore=state.getInt("screen");
            if(restore==PROOF&&files.count()>0){
                reviewPhoto(state.getInt("reviewPage",0));
                ui.restoreReview(state);
            }
            else if(restore==EDIT)navigate(EDIT);
            else if(restore==PHRASE)navigate(PHRASE);
            else if(state.getBoolean("quick")){score.beginSession();quick=true;}
            score.select(cursor);start=state.getInt("start",-1);end=state.getInt("end",-1);score.range(start,end);
            full=state.getBoolean("full")&&!editing();fold=state.getBoolean("fold");
            if(state.getBoolean("writing")&&screen==EDIT)write(true);
            refresh();
            if(!catalogOpen&&state.getBoolean("draftPending"))offerDraft(state.getBoolean("proofPending"));
        }else if(!catalogOpen&&id!=null)offerDraft(false);
        CloudSync.watch(this);
        CatalogScreen.restore(this,state);
    }
    private void immersive(){immersive(getWindow());}
    // The full-window library dialog has its own insets controller. Hide bars on
    // both windows so switching destinations never changes the viewport.
    static void immersive(Window w){
        if(Build.VERSION.SDK_INT>=30){
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController controller=w.getInsetsController();
            if(controller!=null){
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        }else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus)immersive();}
    boolean editing(){return screen==EDIT||screen==PROOF;}
    void fullscreen(boolean on){stop();endQuick();full=on;score.focus(!on&&screen==PHRASE?start:-1,end);refresh();}
    void more(){
        stop();endQuick();
        new AlertDialog.Builder(this).setTitle(tr("曲目与工具","Score & tools")).setItems(new String[]{tr("文件、导入与导出","Files, import & export"),tr("节拍器","Metronome"),tr("练习设置","Practice settings"),tr("全屏读谱","Full screen"),tr("使用帮助","Help"),tr("检查更新","Check for updates"),
                "语言 / Language",tr("Nextcloud 同步","Nextcloud sync")},(d,i)->{
            switch(i){case 0:files.choose();break;case 1:demo(true);break;case 2:settings();break;
                case 3:fullscreen(true);break;case 4:help();break;case 5:Updates.check(this);break;
                case 6:Lang.choose(this);break;case 7:CloudDialog.show(this);break;}
        }).show();
    }
    @Override public void onBackPressed(){
        if(running)stopByUser();else if(quick)endQuick();else if(full)fullscreen(false);else if(writing)handwriting();
        else if(editing())leaveEdit();else if(band.active())band.toggle();else if(screen==PHRASE)navigate(PRACTICE);
        else if(original.isShown()){files.show(0,false);refresh();}else super.onBackPressed();
    }
    private void leave(Runnable next){
        if(!editing()){next.run();return;}
        if(!score.dirty()){finishEdit(false,PRACTICE);next.run();return;}
        new AlertDialog.Builder(this).setTitle(tr("保留本次修改？","Save changes?")).setMessage(displayTitle())
            .setPositiveButton(tr("保存","Save"),(d,k)->{finishEdit(true,PRACTICE);next.run();})
            .setNegativeButton(tr("放弃修改","Discard changes"),(d,k)->{finishEdit(false,PRACTICE);next.run();})
            .setNeutralButton(tr("继续编辑","Keep editing"),null).show();
    }
    void leaveEdit(){leave(()->{});}
    void finishEdit(boolean save,int next){
        audio.stop();write(false);score.endSession(save);
        if(save&&screen==PROOF&&id!=null)CatalogStore.finishProof(this,id);
        screen=PRACTICE;fold=false;score.focus(-1,-1);
        start=score.rangeStart();end=score.rangeEnd();refresh();
        if(next!=PRACTICE)navigate(next);
    }
    void navigate(int next){
        if(next==screen){if(band.active())band.toggle();return;}
        if(band.keys()&&next!=PRACTICE){hint(tr("请先切换至小提琴分谱","Switch to the violin part first."));return;}
        band.together=false;record=false;
        stop();endQuick();
        if(editing()){leave(()->navigate(next));return;}
        if(next==PROOF){
            if(files.count()==0){
                new AlertDialog.Builder(this).setTitle(tr("关联原图","Attach source images"))
                    .setMessage(tr("为当前曲目选择一张或多张原图，供逐小节对照。关联原图不会更改乐谱。",
                            "Choose one or more images to compare with this score, bar by bar. Attaching images will not change the music."))
                    .setPositiveButton(tr("选择原图","Choose images"),(d,k)->files.more())
                    .setNegativeButton(tr("取消","Cancel"),null).show();return;
            }
            reviewPhoto(0);return;
        }
        full=fold=false;score.focus(-1,-1);files.show(0,false);
        if(screen==PHRASE&&next==PRACTICE){start=end=-1;score.range(-1,-1);}
        screen=next;
        if(editing()){score.beginSession();start=score.rangeStart();end=score.rangeEnd();}
        if(next==PHRASE){if(!hasRange()){start=score.barStart(score.index());end=score.barEnd(Math.min(score.size()-1,score.barEnd(start)+1));}markRange();}
        else refresh();
    }
    void reviewPhoto(int p){
        stop();endQuick();write(false);full=fold=false;files.show(0,false);screen=PROOF;
        score.beginSession();score.range(-1,-1);start=end=-1;ui.startProof(p);refresh();
    }
    void fold(){fold=!fold;refresh();}
    void quickEdit(){
        if(running||full||screen!=PRACTICE||quick||band.active()||band.keys())return;
        if(score.hasDraft()){navigate(EDIT);hint(tr("已恢复上次编辑草稿","Draft restored"));return;}
        score.beginSession();quick=true;score.allowPitch(true);status.setVisibility(View.GONE);ui.update();
    }
    void endQuick(){if(!quick)return;quick=false;audio.stop();score.endSession(true);score.allowPitch(false);ui.update();}
    void step(int dir){score.select(score.index()+dir);ui.update();preview();}
    void preview(){int n=score.target();audio.stop();if(n!=0)audio.preview(score,n,violin,reference);}
    void voice(){if(band.ready()){band.swap();return;}stop();violin=!violin;library.edit().putBoolean("violin",violin).apply();refresh();}
    void value(String key,int n){score.setValue(key,n);if(key.equals("ticks"))score.focus(-1,-1);ui.update();}
    void pickValue(String key,String[] names){
        String[] choices=names.clone();choices[0]=tr("清除","Clear");
        for(int i=1;i<choices.length;i++)choices[i]=Lang.title(choices[i]);
        new AlertDialog.Builder(this).setTitle(key.equals("region")?tr("弓段","Bow region"):tr("把位","Position")).setItems(choices,(d,i)->value(key,i)).show();
    }
    void batch(){
        String scope=hasRange()?tr("选段","Selection"):tr("全曲","Whole score");
        new AlertDialog.Builder(this).setTitle(tr("批量弓法 · ","Set bowing · ")+scope).setMessage(tr("逐音交替，连弓内不换弓。可一次撤销。","Alternate bow directions, keeping each slur on one bow. Undo in one step."))
            .setPositiveButton(tr("下弓开始","Down first"),(d,i)->autoBow(1)).setNegativeButton(tr("上弓开始","Up first"),(d,i)->autoBow(-1)).setNeutralButton(tr("取消","Cancel"),null).show();
    }
    private void autoBow(int dir){score.autoBow(hasRange()?start:0,hasRange()?end:score.size()-1,dir);ui.update();}
    void connect(){if(!hasRange()||start==end){chooseRange();return;}score.connect(start,end);ui.update();}
    private void write(boolean active){writing=active;score.ink(active);}
    void handwriting(){write(!writing);fold=writing;refresh();if(writing)hint(tr("单指书写，双指翻谱","Write with one finger. Scroll with two."));}
    void edit(String action){
        if(!editing()&&!quick)return;
        if(action.equals("clearInk")){
            new AlertDialog.Builder(this).setMessage(tr("清空本曲全部手写标注？","Clear all handwriting on this score?")).setNegativeButton(tr("取消","Cancel"),null)
                .setPositiveButton(tr("清空","Clear"),(d,i)->score.edit("clearInk")).show();return;
        }
        if(action.equals("insert")&&score.size()>=4096){hint(tr("单曲最多 4096 音","Limit: 4,096 notes per score"));return;}
        score.edit(action);start=score.rangeStart();end=score.rangeEnd();ui.update();
        if(action.equals("up")||action.equals("down"))preview();
    }
    // Never store translated display names in the music library.
    private static final String SCALE_TITLE="D 大调 · 一把位音阶";
    private static final String RIEDING_TITLE="里丁 · b 小调协奏曲 Op.35 第 5–8 小节";
    private static final String STUDY_TITLE="换弦小练习 · 连弓、休止与三连音";
    private void seed(){
        if(!library.contains("name:scale")){
            score.load("scale",new int[]{62,64,66,67,69,71,73,74,73,71,69,67,66,64,62});
            score.meter(4,4,2);
            library.edit().putString("name:scale",SCALE_TITLE).apply();
        }
        if(library.contains("name:rieding"))return;
        score.load("rieding",new int[]{78,83,78,76,74,73,71,66,67,66,67,71,69,67,66,62,59});
        int[][] n=score.fullNotes();
        for(int k:new int[]{9,10,12,13,15})n[k][1]=6;
        n[14][1]=18;n[16][1]=24;
        for(int k:new int[]{0,2,4,6,8,9,11,12,14})n[k][4]=1;
        score.replace(n,4,4,2);
        library.edit().putString("name:rieding",RIEDING_TITLE).apply();
    }
    // Original four-bar example. Install once on new devices and on upgrade.
    private void seedEtude(){
        String key="study03";
        if(library.contains("name:"+key))return;
        int[][] notes={
            {62,12,1,0,1,1,1},{64,12,0,1},{66,12,-1,2,1},{67,12,0,3},
            {69,6,1,0,1},{71,6,0,1},{73,6,-1,2,1},{74,6,0,3},{76,12,1,4},{0,12},
            {74,4,-1,3,1},{73,4,0,2,1},{71,4,0,1},{69,12,1,0},
            {67,3,-1,3},{66,3,1,2},{64,3,-1,1},{62,3,1,0},{64,12,-1,1},
            {66,18,1,2,1},{64,6,0,1},{62,24,-1,0,0,1,1}
        };
        score.load(key,null);score.replace(notes,4,4,2);
        library.edit().putString("name:"+key,STUDY_TITLE).apply();
    }
    String rawTitle(){return library.getString("name:"+id,"未命名");}
    String displayTitle(){return displayTitle(id);}
    String displayTitle(String key){
        String title=library.getString("name:"+key,null);
        if(title==null)return tr("未命名","Untitled");
        boolean builtIn=("scale".equals(key)&&SCALE_TITLE.equals(title))
                ||("rieding".equals(key)&&RIEDING_TITLE.equals(title))
                ||("study03".equals(key)&&STUDY_TITLE.equals(title));
        return builtIn?Lang.title(title):title;
    }
    private boolean available(String key){
        return key!=null&&library.contains("name:"+key)&&!CatalogStore.trashed(this,key);
    }
    private String firstAvailable(){
        ArrayList<String> ids=new ArrayList<>();
        for(String k:library.getAll().keySet())if(k.startsWith("name:")&&available(k.substring(5)))ids.add(k.substring(5));
        ids.sort(Comparator.comparingInt((String key)->library.getInt("grade:"+key,0))
                .thenComparing(this::displayTitle).thenComparing(Comparator.naturalOrder()));
        return ids.isEmpty()?null:ids.get(0);
    }
    void saveProgress(){
        if(!available(id))return;
        int cursor=score.index();
        SharedPreferences.Editor out=device.edit().putInt("cursor:"+id,cursor).putInt("bar:"+id,score.barNumber(cursor));
        if(score.data().duetPart>=0&&screen==PRACTICE&&!quick){
            out.putInt("rangeA:"+id,start).putInt("rangeB:"+id,end).putBoolean("loop:"+id,loop);
        }
        out.apply();
    }
    private void applyTempo(){
        int local=CatalogStore.tempo(this,id);
        bpm=local==0?library.getInt("tempo",80):local;
    }
    private void loadScore(String key,boolean resume,boolean visit){loadScore(key,resume,visit,null);}
    private void loadScore(String key,boolean resume,boolean visit,Duet parsed){
        stop();take.clear();record=false;requested=0;band.reset();loop=false;endQuick();write(false);screen=PRACTICE;full=fold=false;id=key;
        draftPending=proofPending=false;
        if(emptyLibrary!=null){page.removeView(emptyLibrary);emptyLibrary=null;}
        score.load(id,null);files.show(0,false);score.setVisibility(View.VISIBLE);
        if(id==null){
            // No synthetic key: no ghost score in preferences, backups, or recent items.
            start=end=-1;library.edit().remove("last").apply();
            LinearLayout empty=new LinearLayout(this);empty.setOrientation(LinearLayout.VERTICAL);
            empty.setBackgroundColor(Color.WHITE);empty.setGravity(Gravity.CENTER);empty.setElevation(dp(15));empty.setClickable(true);
            empty.addView(text(tr("暂无曲目","No scores yet"),20));
            toggle(button(empty,tr("打开曲库","Open library"),v->catalog()),true);
            button(empty,tr("新建 / 导入","New / Import"),v->newFromCatalog(""));
            emptyLibrary=empty;page.addView(empty,-1,-1);return;
        }
        library.edit().putString("last",id).apply();
        if(visit||!device.contains("recent:"+id))device.edit().putLong("recent:"+id,System.currentTimeMillis()).apply();
        if(resume)score.select(device.getInt("cursor:"+id,0));
        band.load(id,parsed);applyTempo();resetSelection();
        if(score.data().duetPart>=0&&!band.piano&&(!resume||!device.contains("cursor:"+id))){
            int first=score.firstSound(0,score.size()-1);if(first<score.size())score.select(first);
        }
        if(score.data().duetPart>=0&&resume){
            start=device.getInt("rangeA:"+id,-1);end=device.getInt("rangeB:"+id,-1);loop=device.getBoolean("loop:"+id,false);
            if(hasRange())score.range(start,end);else start=end=-1;
            refresh();
        }
    }
    void openDuet(String key,Duet duet,boolean piano){
        device.edit().putBoolean("piano:"+key,piano).apply();loop=false;loadScore(key,false,true,duet);
    }
    void open(String key){loadScore(key,false,true);}
    private void offerDraft(boolean proof){
        if(!score.hasDraft()){if(proof)navigate(PROOF);return;}
        draftPending=true;proofPending=proof;
        int cursor=score.index();
        new AlertDialog.Builder(this).setTitle(tr("上次编谱尚未完成","Unfinished score"))
            .setMessage(tr("继续编辑可恢复草稿；放弃只移除草稿，不改变原谱。","Resume your draft or discard it. The saved score will not change."))
            .setPositiveButton(tr("继续编辑","Keep editing"),(d,i)->{
                draftPending=false;navigate(proof&&files.count()>0?PROOF:EDIT);
            }).setNegativeButton(tr("放弃草稿","Discard draft"),(d,i)->{
                draftPending=false;score.beginSession();score.endSession(false);score.select(cursor);resetSelection();
                if(proof)navigate(PROOF);
            }).setOnCancelListener(d->draftPending=false).show();
    }
    void catalog(){
        endQuick();if(editing()){leave(this::catalog);return;}
        stop();saveProgress();CatalogScreen.show(this);
    }
    void openFromCatalog(String key,boolean resume,boolean proof){
        if(editing()){leave(()->openFromCatalog(key,resume,proof));return;}
        if(!available(key)){exitCatalog();return;}
        endQuick();saveProgress();loadScore(key,resume,true);offerDraft(proof);
    }
    void exitCatalog(){
        if(available(id)){applyTempo();refresh();return;}
        loadScore(firstAvailable(),true,false);
        if(id!=null)offerDraft(false);
    }
    void newFromCatalog(String book){
        if(editing()){leave(()->newFromCatalog(book));return;}
        stop();endQuick();saveProgress();
        if(id!=null&&!available(id))loadScore(firstAvailable(),true,false);
        files.newScore(book);
    }
    void filesFromCatalog(String key){
        if(editing()){leave(()->filesFromCatalog(key));return;}
        if(!available(key)){exitCatalog();return;}
        endQuick();saveProgress();loadScore(key,true,true);files.choose();
    }
    void refresh(){
        if(id==null)return;
        band.sync();
        score.allowPitch(!running&&!writing&&(editing()||quick));ui.render();
    }
    boolean hasRange(){return start>=0&&end>=start&&end<score.size();}
    void resetSelection(){start=end=-1;score.range(-1,-1);score.focus(-1,-1);refresh();}
    private void markRange(){
        band.forgetPosition();score.range(start,end);if(screen==PHRASE)score.focus(start,end);score.select(start);refresh();
    }
    void selectBar(){
        stop();start=score.barStart(score.index());end=score.barEnd(score.index());markRange();
    }
    static String barLabel(int bar){return tr("第 "+bar+" 小节","Bar "+bar);}
    static String noteLabel(int bar,int note){
        return tr("第 "+bar+" 小节 · 第 "+note+" 音","Bar "+bar+" · Note "+note);
    }
    void chooseRange(){
        stop();endQuick();
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        RadioGroup unit=new RadioGroup(this);unit.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton byBar=new RadioButton(this),byNote=new RadioButton(this);
        byBar.setText(tr("按小节","By bar"));byNote.setText(tr("按音符","By note"));unit.addView(byBar);unit.addView(byNote);byBar.setChecked(true);form.addView(unit);
        ArrayList<Integer> indices=new ArrayList<>();
        for(int i=0;i<score.size();i=score.barEnd(i)+1)indices.add(i);
        String[] labels=new String[indices.size()];
        for(int j=0;j<labels.length;j++)labels[j]=barLabel(score.barNumber(indices.get(j))+1);
        int first=hasRange()?start:score.index(),last=hasRange()?end:score.index();
        Spinner left=spinner(form,tr("从","From"),labels,indices.indexOf(score.barStart(first)));
        Spinner right=spinner(form,tr("到","To"),labels,indices.indexOf(score.barStart(last)));
        unit.setOnCheckedChangeListener((group,which)->{
            boolean notes=byNote.isChecked();String[] options=labels;
            if(notes){options=new String[score.size()];for(int j=0;j<options.length;j++)options[j]=noteLabel(score.barNumber(j)+1,j-score.barStart(j)+1);}
            for(Spinner box:new Spinner[]{left,right}){
                int index=box.getSelectedItemPosition();
                int position=notes?(box==left?indices.get(index):score.barEnd(indices.get(index))):indices.indexOf(score.barStart(index));
                box.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options));box.setSelection(position);
            }
        });
        if(hasRange()&&(first!=score.barStart(first)||last!=score.barEnd(last))){byNote.setChecked(true);left.setSelection(first);right.setSelection(last);}
        new AlertDialog.Builder(this).setTitle(tr("选择范围","Select range")).setView(scroll(form)).setPositiveButton(tr("选定","Select"),(d,k)->{
            int x=left.getSelectedItemPosition(),y=right.getSelectedItemPosition();
            start=Math.min(x,y);end=Math.max(x,y);
            if(byBar.isChecked()){start=indices.get(start);end=score.barEnd(indices.get(end));}
            markRange();
        }).setNegativeButton(tr("取消","Cancel"),null).setNeutralButton(tr("全曲","Whole score"),(d,k)->{
            if(screen==PHRASE){start=0;end=score.size()-1;markRange();}else resetSelection();
        }).show();
    }
    void adjacent(int dir){
        stop();int edge=dir<0?start-1:end+1;if(edge<0||edge>=score.size())return;
        int span=Math.max(0,score.barNumber(end)-score.barNumber(start));
        if(dir<0){end=edge;score.selectBar(Math.max(0,score.barNumber(edge)-span));start=score.index();}
        else{start=edge;score.selectBar(Math.min(score.barNumber(score.size()-1),score.barNumber(edge)+span));end=score.barEnd(score.index());}
        markRange();
    }
    void settings(){
        stop();endQuick();LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        boolean customTempo=CatalogStore.tempo(this,id)!=0;
        if(customTempo)form.addView(text(tr("速度仅应用于当前曲目","Tempo applies to this score only"),14));
        LinearLayout speedRow=row(form);TextView value=text(bpm+" BPM",20);
        SeekBar speed=new SeekBar(this);speed.setMax(210);speed.setProgress(bpm-30);
        button(speedRow,"−",v->speed.incrementProgressBy(-1));speedRow.addView(value);button(speedRow,"+",v->speed.incrementProgressBy(1));form.addView(speed);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){value.setText((30+p)+" BPM");}
            public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}
        });
        Spinner spacing=spinner(form,tr("排谱密度","Score spacing"),new String[]{tr("自动","Auto"),tr("宽松","Roomy"),tr("紧凑","Compact"),tr("密集","Dense")},score.spacingMode());
        spacing.setTag("scoreSpacing");spacing.setContentDescription(tr("排谱密度","Score spacing"));
        TextView preview=text("",14);preview.setTag("spacingPreview");preview.setTextColor(TEAL);form.addView(preview);
        spacing.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int pos,long row){
                int bars=score.previewBars(pos);
                preview.setText(bars>0?tr("当前宽度下首行约 "+bars+" 小节，后续按谱面调整。",
                        "First line: about "+bars+" bars. Later lines adapt to the music."):
                        tr("按谱面宽度自动换行，优先保留整小节。","Fits complete bars where possible."));
            }
        });
        Spinner pre=spinner(form,tr("预备拍","Count-in"),new String[]{tr("关闭","Off"),tr("1 小节","1 bar"),tr("2 小节","2 bars")},preBars);
        Spinner sub=spinner(form,tr("节拍细分","Subdivision"),new String[]{tr("不细分","None"),tr("每拍 2 次","2 per beat"),tr("每拍 3 次","3 per beat"),tr("每拍 4 次","4 per beat")},division-1);
        Spinner step=spinner(form,tr("循环提速","Loop speedup"),new String[]{tr("关闭","Off"),tr("每轮 +2 BPM","+2 BPM per loop"),tr("每轮 +5 BPM","+5 BPM per loop"),tr("每轮 +10 BPM","+10 BPM per loop")},speedStep==0?0:speedStep==2?1:speedStep==5?2:3);
        Spinner hz=spinner(form,tr("标准 A","A4 reference"),new String[]{"440 Hz","441 Hz","442 Hz","443 Hz"},reference-440);
        CheckBox cue=new CheckBox(this);cue.setText(tr("合练入拍提醒","Duet entry cues"));cue.setChecked(band.remind);form.addView(cue);
        CheckBox clicks=new CheckBox(this);clicks.setText(tr("播放时伴拍","Click during playback"));clicks.setChecked(click);form.addView(clicks);
        new AlertDialog.Builder(this).setTitle(tr("练习设置","Practice settings")).setView(scroll(form)).setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("应用","Apply"),(d,i)->{
            band.reminders(cue.isChecked());score.spacingMode(spacing.getSelectedItemPosition());
            int tempo=30+speed.getProgress(),ref=440+hz.getSelectedItemPosition(),count=pre.getSelectedItemPosition(),parts=1+sub.getSelectedItemPosition();
            int increase=new int[]{0,2,5,10}[step.getSelectedItemPosition()];
            if(tempo!=bpm||ref!=reference||count!=preBars||parts!=division||increase!=speedStep||click!=clicks.isChecked()){
                bpm=tempo;reference=ref;preBars=count;division=parts;speedStep=increase;click=clicks.isChecked();
                SharedPreferences.Editor settings=library.edit();
                if(customTempo)CatalogStore.setTempo(this,id,bpm);else settings.putInt("tempo",bpm);
                settings.putBoolean("click",click).putInt("hz",reference).putInt("pre",preBars).putInt("division",division).putInt("step",speedStep).apply();
            }
            refresh();hint(tr("已保存练习设置","Practice settings saved"));
        }).show();
    }
    void hint(String message){
        status.setOnClickListener(null);status.setClickable(false);status.setText(message);status.removeCallbacks(hideHint);
        status.setVisibility(View.VISIBLE);
        status.postDelayed(hideHint,2600);
    }
    void toggleClick(){
        click=!click;audio.click(click);library.edit().putBoolean("click",click).apply();
    }
    void adjustTempo(int delta){
        bpm=ScoreData.bound(bpm+delta,30,240);CatalogStore.setTempo(this,id,bpm);refresh();
    }
    void toStart(){score.select(hasRange()?start:0);band.forgetPosition();refresh();}
    void countIn(int beats){
        if(!running)return;
        if(beats>0)ui.liveStatus(tr("预备  ","Ready  ")+beats);else ui.update();
    }
    void arm(){
        record=!record;refresh();
        if(record)hint(tr("仅临时保留本次录音，不上传。建议戴耳机。","Temporary recording only. Not uploaded. Use headphones."));
    }
    private void retry(int first,int last,boolean follow){
        if(id==null||first<0||last<first||last>score.barNumber(score.size()-1))return;
        stop();record=false;band.together=!follow&&band.ready();
        if(band.ready()&&band.piano!=(!follow&&take.playedPiano()))band.swap();
        score.selectBar(first);start=score.index();score.selectBar(last);end=score.barEnd(score.index());markRange();
        if(follow)requestMic(2);else if(band.active())duet(false);
    }
    void stop(){endPlayback(false);}
    void stopByUser(){endPlayback(true);}
    private void endPlayback(boolean review){
        boolean wasRunning=running;session++;audio.stop();mic.stop();mode=0;running=false;echo=false;
        if(wasRunning)status.setVisibility(View.GONE);
        if(recording&&review)take.finish(true);else take.cancel();
        recording=recordPass=duetPlaying=false;playedBar=-1;band.status="";
        if(wasRunning){score.setEnabled(true);refresh();}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void restart(){
        boolean listen=echo,follow=following,metro=metronome,multi=duetPlaying,mix=both;
        int tick=initialTick;stop();score.select(from);band.forgetPosition();
        if(multi&&band.ready()){band.seek(tick);playParts(mix,!band.active());}
        else if(follow)requestMic(listen?3:2);else demo(metro);
    }
    private void prepare(){
        stop();endQuick();write(false);running=true;score.allowPitch(false);score.setEnabled(false);refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        from=score.index();to=hasRange()?end:score.size()-1;
        if(hasRange()&&(from<start||from>end)){from=start;score.select(start);band.forgetPosition();}
        practiceTempo=bpm;round=1;
    }
    void demo(boolean metro){
        if(!metro&&band.ready()){playParts(false,true);return;}
        metronome=metro;following=false;prepare();int token=session;
        audio.playRange(score,bpm,score.beats(),score.unit(),violin,click,loop,metro,from,to,preBars,division,speedStep,reference,hasRange()?start:0,()->{
            if(token!=session)return;stop();score.select(from);hint(tr("示范结束 · 可再听或跟练","Demo finished · Replay or play along"));
        });
        String instrument=violin?tr("小提琴","Violin"):tr("钢琴","Piano");
        hint(metro?tr("节拍器 · "+bpm+" BPM · 每拍 "+division+" 次","Metronome · "+bpm+" BPM · "+division+"/beat"):
                instrument+tr("示范 · "," demo · ")+(from+1)+"–"+(to+1)+(loop?tr(" · 循环 +"," · Loop +")+speedStep:""));
    }
    void duet(boolean mix){
        if(!band.active()||running)return;
        if(!mix&&record&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            requested=4;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},12);return;
        }
        playParts(mix,false);
    }
    private void playParts(boolean mix,boolean solo){
        following=metronome=false;prepare();int token=session;
        both=mix;duetPlaying=true;initialTick=band.position();
        recordPass=record&&!mix&&!solo;if(recordPass)record=false;
        boolean keys=solo?band.piano:!band.piano;
        status.setVisibility(View.GONE);refresh();
        audio.playDuet(score,band.music,bpm,initialTick,band.time(to+1),band.time(hasRange()?start:0),
            mix||keys,mix||!keys,solo?100:band.volume,click,loop,preBars,division,speedStep,reference,tick->{
                if(session!=token)return;
                band.cursor(tick,mix);
                if(tick>=0&&recordPass){
                    if(!recording){recording=true;take.start(false);}
                    markTake();
                }
            },()->{if(session==token&&recording){take.newPass();playedBar=-1;}},()->{
                if(session!=token)return;
                band.seek(initialTick);stopByUser();
            });
    }
    private void markTake(){
        int bar=score.barNumber(score.index());
        if(recording&&bar!=playedBar){take.mark(bar);playedBar=bar;}
    }
    void requestMic(int task){
        stop();endQuick();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            requested=task;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},12);return;
        }
        if(task==1){tuning();return;}
        if(task==4){duet(false);return;}
        following=true;metronome=false;prepare();echo=task==3;
        if(echo){if(hasRange())from=start;else{from=score.barStart(score.index());to=score.barEnd(score.index());}}
        if(firstSound(from)>to){stop();hint(tr("所选片段只有休止符","The selection contains only rests"));return;}
        if(echo)listenFirst();else follow();
    }
    private void listenFirst(){
        mic.stop();mode=0;refresh();int token=session;
        hint(tr("第 "+round+" 轮 · 先听示范 · ","Round "+round+" · Listen first · ")+practiceTempo+" BPM");
        audio.play(score,practiceTempo,score.beats(),score.unit(),violin,click,false,false,from,to,preBars,division,0,reference,()->{
            if(session==token)score.postDelayed(()->{if(session==token)follow();},300);
        });
    }
    private int firstSound(int i){
        return score.firstSound(i,to);
    }
    private void follow(){
        practice.reset();mode=2;refresh();score.select(firstSound(from));hint(tr("轮到你 · 请拉 ","Your turn · Play ")+TunerView.name(score.target()));
        if(record&&!echo){record=false;recording=recordPass=true;take.start(true);markTake();refresh();ui.liveStatus(tr("跟练中","Play along"));}
        mic.start(f->{
            if(mode!=2)return;
            if(f<0){stop();hint(tr("麦克风不可用，请检查权限或占用","Microphone unavailable. Check permissions or other apps."));return;}
            if(score.index()<from||score.index()>to||score.target()==0){nextSound();return;}
            double pitch=TunerView.pitch(f,reference);int target=score.target();
            boolean hit=practice.accept(pitch,target,score.index(),SystemClock.elapsedRealtime());
            String label=tr("目标 ","Target ")+TunerView.name(target);
            if(f==0){hint(label+tr(" · 请拉奏"," · Play now"));return;}
            long cents=Math.round((pitch-target)*100);
            hint(String.format(Locale.ROOT,tr("%s   %s   %s%+d 音分","%s   %s   %s%+d cents"),label,TunerView.name((int)Math.round(pitch)),Math.abs(cents)<=10?tr("准 ","In tune "):cents>0?tr("偏高 ","Sharp "):tr("偏低 ","Flat "),cents));
            if(hit)nextSound();
        });
    }
    private void nextSound(){
        int i=score.index();
        if(i>=from&&i<=to)while(i<to&&score.tied(i))i++;
        int next=firstSound(i<from||i>to?from:i+1);
        if(next<=to){score.select(next);markTake();hint(tr("下一音 · ","Next note · ")+TunerView.name(score.target()));return;}
        if(!loop){score.select(from);stopByUser();hint(tr("已完成本段 · "+round+" 轮","Section complete · Round "+round));return;}
        round++;practiceTempo=Math.min(240,practiceTempo+speedStep);
        if(!echo){int restart=hasRange()?start:0;if(firstSound(restart)<=to)from=restart;}
        if(recording){take.newPass();playedBar=-1;}
        if(echo)listenFirst();else{score.select(firstSound(from));markTake();hint(tr("第 "+round+" 轮 · ","Round "+round+" · ")+TunerView.name(score.target()));}
    }
    void skip(){if(mode==2){practice.reset();nextSound();}else{stop();score.advance();}}
    private void tuning(){
        tuner=TunerDialog.show(this,score,audio,mic,reference,hz->{reference=hz;library.edit().putInt("hz",hz).apply();});
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        int task=requested;requested=0;
        if(code!=12||task==0||id==null||isFinishing()||isDestroyed())return;
        if(results.length>0&&results[0]==0)requestMic(task);
        else if(task==1)tuning();
        else if(task==4){record=false;refresh();hint(tr("未授权录音，仍可不录音合练","Recording denied. Duet is available without recording."));}
        else{record=false;refresh();hint(tr("调音和跟练需要麦克风权限","Allow microphone access to tune and play along."));}
    }
    @Override protected void onResume(){super.onResume();CloudSync.resume(this);}
    @Override protected void onPause(){
        if(tuner!=null&&tuner.isShowing())tuner.dismiss();
        saveProgress();CloudSync.flush(this);
        stop();if(requested==0&&record){record=false;refresh();}super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        saveProgress();files.saveImport(b);band.save(b);
        if(screen==PROOF)ui.saveReview(b);
        b.putBoolean("draftPending",draftPending);b.putBoolean("proofPending",proofPending);
        b.putInt("screen",screen);b.putBoolean("full",full);b.putBoolean("quick",quick);b.putBoolean("fold",fold);b.putBoolean("writing",writing);b.putInt("requested",requested);
        b.putString("id",id);b.putInt("cursor",score.index());b.putInt("start",start);b.putInt("end",end);b.putBoolean("loop",loop);super.onSaveInstanceState(b);
        CatalogScreen.save(this,b);
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result==RESULT_OK)files.result(req,data);else files.cancelImport();
    }
    @Override protected void onDestroy(){take.clear();band.reset();CatalogScreen.release(this);CloudSync.unwatch(this);ui.proof.release();super.onDestroy();}
    private void help(){
        message(tr("琴伴 · 离线练习室","ViolinMate · Practice guide"),
            tr("曲库：导入 MusicXML 或 MXL 乐谱，或新建空谱。在「更多 → 文件、导入与导出」中导出乐谱或关联原图。",
               "Library: Import MusicXML or MXL, or start a blank score. Use More → Files, import & export to export a score or attach source images.")
            +"\n\n"+tr("练习：点音定位，长按或点快改调整音高、指法和弓向。轻点空白处结束快改。点全屏只读谱。",
               "Practice: Tap a note to start there. Hold it or tap Quick to change pitch, fingering or bowing. Tap a blank area to finish. Full screen is read-only.")
            +"\n\n"+tr("编谱：上下拖动符头，点属性直接修改，完成才保存。手写时双指翻谱。校对：为当前曲目关联原图，点「原图」换页，双指缩放、单指拖动，逐小节对照修改。",
               "Edit: Drag a notehead up or down or tap a property. Tap Done to save. In Ink mode, scroll with two fingers. Review: Attach images to this score. Tap Source to switch pages, pinch to zoom and drag to pan. Compare and correct one bar at a time.")
            +"\n\n"+tr("调音：开启麦克风拉空弦，绿区为 ±5 音分，中线为目标音。",
               "Tuner: Turn on the mic and play an open string. The green zone is ±5 cents. Aim for the center line.")
            +"\n\n"+tr("跟练：音高在 ±25 音分内保持约 0.2 秒前进，重复音请停弓，休止自动跳过。听一句：按选区先示范后模仿，不评节奏。",
               "Play along: Hold the note within ±25 cents for about 0.2 seconds to advance. Stop the bow between repeated notes. Rests are skipped. Listen: Hear the selected phrase, then repeat it. Rhythm is not scored.")
            +"\n\n"+tr("合练：导入钢琴与小提琴的双分谱后点合练，点乐器交换角色。节拍声可随时开关。录音默认关闭；主动开启后仅在本次会话临时保留，换曲或退出会清除。外放可能录入伴奏，建议戴耳机。",
                "Duet: Import a piano and violin score. Tap the instrument to swap roles. Toggle the click anytime. Optional recording is temporary and cleared on song change or exit. Use headphones to avoid recording the backing track.")
            +"\n\n"+tr("同步：在更多或曲库中连接 Nextcloud，资料更改后自动备份。换设备时请选择版本并合并恢复，不会替换本机曲目。语言可在更多中设置。",
               "Nextcloud: Connect in More or Library to back up changes. On another device, choose a version and merge it without replacing local scores. Change language in More.")
            +"\n\n"+tr("里丁 Op.35 第 5–8 小节摘编自 Mutopia #1781，Michael Fischer v. Mollard © 2011，CC BY 4.0，原页脚另标 3.0。",
               "Rieding Op. 35, bars 5–8, adapted from Mutopia #1781, Michael Fischer v. Mollard © 2011, CC BY 4.0. The original footer also lists 3.0.")
            +"\nhttps://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1781\nhttps://creativecommons.org/licenses/by/4.0/");
    }
}
