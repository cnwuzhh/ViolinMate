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

public class Main extends Activity {
    private final Player audio=new Player();
    private final Listener mic=new Listener();
    private final Practice practice=new Practice();
    private SharedPreferences library;
    private ScoreView score;
    LibraryFiles files;
    TextView status;
    ImageView original;
    private FrameLayout page;
    Studio ui;
    int screen=PRACTICE,bpm,start=-1,end=-1,mode;
    boolean running,quick,full,fold,writing,loop,violin;
    private final Runnable hideHint=()->status.setVisibility(View.GONE);
    String id;
    private int reference,preBars,division,speedStep,requested,from,to,practiceTempo,round,session;
    private boolean click,echo,metronome,following;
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
        r.addView(text(label,14),dp(100),-2);Spinner s=new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,items));
        s.setSelection(index);r.addView(s,new LinearLayout.LayoutParams(0,dp(48),1));parent.addView(r);return s;
    }
    void message(String title,String body){
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        library=getSharedPreferences("library",0);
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
        for(View surface:new View[]{original,score})desk.addView(surface);
        page.addView(desk,new FrameLayout.LayoutParams(-1,-1));
        ui=new Studio(this,page,desk,score);
        status=text("",14);status.setSingleLine();status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setTextColor(Color.WHITE);status.setBackground(box(0xf2203543));status.setVisibility(View.GONE);status.setElevation(dp(7));
        page.addView(status,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM));
        score.setOnClickListener(v->{if(editing()||quick){ui.update();preview();}else if(!running)hint(score.getContentDescription().toString());});
        score.longNote=()->{if(!running&&!full&&screen==PRACTICE)quickEdit();};
        score.blankTap=()->{if(quick)endQuick();else if(full)fullscreen(false);};
        score.afterPitch=()->{ui.update();preview();};
        seed();seedEtude();open(library.getString("last","rieding"));
        if(state!=null&&id.equals(state.getString("id"))){
            requested=state.getInt("requested");loop=state.getBoolean("loop");
            int cursor=state.getInt("cursor");score.select(cursor);
            start=state.getInt("start",-1);end=state.getInt("end",-1);
            int restore=state.getInt("screen");
            if(restore==PROOF&&files.count()>0)reviewPhoto(0);
            else if(restore==EDIT)navigate(EDIT);
            else if(restore==PHRASE)navigate(PHRASE);
            else if(state.getBoolean("quick")){score.beginSession();quick=true;}
            score.select(cursor);start=state.getInt("start",-1);end=state.getInt("end",-1);score.range(start,end);
            full=state.getBoolean("full")&&!editing();fold=state.getBoolean("fold");
            if(state.getBoolean("writing")&&screen==EDIT)write(true);
            refresh();
        }else if(score.hasDraft()){
            new AlertDialog.Builder(this).setTitle("上次编谱尚未完成").setMessage("继续编辑可恢复草稿；放弃只移除草稿，不改变原谱。")
                .setPositiveButton("继续编辑",(d,i)->navigate(EDIT)).setNegativeButton("放弃草稿",(d,i)->{score.beginSession();score.endSession(false);refresh();}).show();
        }
    }
    private void immersive(){
        Window w=getWindow();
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
        new AlertDialog.Builder(this).setTitle("曲目与工具").setItems(new String[]{"文件、导入与导出","节拍器","练习设置","全屏读谱","使用帮助","检查更新"},(d,i)->{
            switch(i){case 0:files.choose();break;case 1:demo(true);break;case 2:settings();break;
                case 3:fullscreen(true);break;case 4:help();break;case 5:Updates.check(this);break;}
        }).show();
    }
    @Override public void onBackPressed(){
        if(running)stop();else if(quick)endQuick();else if(full)fullscreen(false);else if(writing)handwriting();
        else if(editing())leaveEdit();else if(screen==PHRASE)navigate(PRACTICE);
        else if(original.isShown()){files.show(0,false);refresh();}else super.onBackPressed();
    }
    private void leave(Runnable next){
        if(!editing()){next.run();return;}
        if(!score.dirty()){finishEdit(false,PRACTICE);next.run();return;}
        new AlertDialog.Builder(this).setTitle("保留本次修改？").setMessage(rawTitle())
            .setPositiveButton("保存",(d,k)->{finishEdit(true,PRACTICE);next.run();})
            .setNegativeButton("放弃修改",(d,k)->{finishEdit(false,PRACTICE);next.run();})
            .setNeutralButton("继续编辑",null).show();
    }
    void leaveEdit(){leave(()->{});}
    void finishEdit(boolean save,int next){
        audio.stop();write(false);score.endSession(save);screen=PRACTICE;fold=false;score.focus(-1,-1);
        start=score.rangeStart();end=score.rangeEnd();refresh();
        if(next!=PRACTICE)navigate(next);
    }
    void navigate(int next){
        if(next==screen)return;
        stop();endQuick();
        if(editing()){leave(()->navigate(next));return;}
        if(next==PROOF){
            if(files.count()==0){
                new AlertDialog.Builder(this).setTitle("校对需要原图").setMessage("这首曲谱没有原图。拍照或选择教材照片可新建识谱曲目；为本曲添加参考图可选「追加」后选择「只加原图」。")
                    .setPositiveButton("拍照",(d,k)->files.camera(false)).setNegativeButton("相册",(d,k)->files.importPhoto()).setNeutralButton("追加",(d,k)->files.more()).show();return;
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
        if(running||full||screen!=PRACTICE||quick)return;
        if(score.hasDraft()){navigate(EDIT);hint("已恢复上次编辑草稿");return;}
        score.beginSession();quick=true;score.allowPitch(true);status.setVisibility(View.GONE);ui.update();
    }
    void endQuick(){if(!quick)return;quick=false;audio.stop();score.endSession(true);score.allowPitch(false);ui.update();}
    void step(int dir){score.select(score.index()+dir);ui.update();preview();}
    void preview(){int n=score.target();audio.stop();if(n!=0)audio.preview(score,n,violin,reference);}
    void voice(){stop();violin=!violin;library.edit().putBoolean("violin",violin).apply();refresh();}
    void value(String key,int n){score.setValue(key,n);if(key.equals("ticks"))score.focus(-1,-1);ui.update();}
    void pickValue(String key,String[] names){
        String[] choices=names.clone();choices[0]="清除";
        new AlertDialog.Builder(this).setTitle(key.equals("region")?"弓段":"把位").setItems(choices,(d,i)->value(key,i)).show();
    }
    void batch(){
        String scope=hasRange()?"选段":"全曲";
        new AlertDialog.Builder(this).setTitle("批量弓法 · "+scope).setMessage("逐音交替，连弓内不换弓。可一次撤销。")
            .setPositiveButton("下弓开始",(d,i)->autoBow(1)).setNegativeButton("上弓开始",(d,i)->autoBow(-1)).setNeutralButton("取消",null).show();
    }
    private void autoBow(int dir){score.autoBow(hasRange()?start:0,hasRange()?end:score.size()-1,dir);ui.update();}
    void connect(){if(!hasRange()||start==end){chooseRange();return;}score.connect(start,end);ui.update();}
    private void write(boolean active){writing=active;score.ink(active);}
    void handwriting(){write(!writing);fold=writing;refresh();if(writing)hint("单指书写，双指翻谱");}
    void edit(String action){
        if(!editing()&&!quick)return;
        if(action.equals("clearInk")){
            new AlertDialog.Builder(this).setMessage("清空本曲全部手写标注？").setNegativeButton("取消",null)
                .setPositiveButton("清空",(d,i)->score.edit("clearInk")).show();return;
        }
        if(action.equals("insert")&&score.size()>=4096){hint("单曲最多 4096 音");return;}
        score.edit(action);start=score.rangeStart();end=score.rangeEnd();ui.update();
        if(action.equals("up")||action.equals("down"))preview();
    }
    private void seed(){
        if(library.contains("name:rieding"))return;
        score.load("scale",new int[]{62,64,66,67,69,71,73,74,73,71,69,67,66,64,62});
        score.meter(4,4,2);
        score.load("rieding",new int[]{78,83,78,76,74,73,71,66,67,66,67,71,69,67,66,62,59});
        int[][] n=score.fullNotes();
        for(int k:new int[]{9,10,12,13,15})n[k][1]=6;
        n[14][1]=18;n[16][1]=24;
        for(int k:new int[]{0,2,4,6,8,9,11,12,14})n[k][4]=1;
        score.replace(n,4,4,2);
        library.edit().putString("name:rieding","里丁 · b 小调协奏曲 Op.35 第 5–8 小节").putString("name:scale","D 大调 · 一把位音阶").apply();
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
        library.edit().putString("name:"+key,"换弦小练习 · 连弓、休止与三连音").apply();
    }
    String rawTitle(){return library.getString("name:"+id,"未命名");}
    private String name(String key){
        int g=library.getInt("grade:"+key,0);
        return (g==0?"":g+" 级   ·   ")+library.getString("name:"+key,"未命名");
    }
    void open(String key){
        stop();endQuick();screen=PRACTICE;full=fold=false;id=key;library.edit().putString("last",id).apply();write(false);score.load(id,null);
        files.show(0,false);resetSelection();

    }
    void catalog(){
        endQuick();if(editing()){leave(this::catalog);return;}
        stop();ArrayList<String> ids=new ArrayList<>();
        for(String k:library.getAll().keySet())if(k.startsWith("name:"))ids.add(k.substring(5));
        ids.sort(Comparator.comparingInt((String k)->library.getInt("grade:"+k,0)).thenComparing(this::name));
        String[] entries=new String[ids.size()];for(int i=0;i<ids.size();i++)entries[i]=name(ids.get(i));
        new AlertDialog.Builder(this).setTitle("本机曲库 · 按级别排列").setItems(entries,(d,i)->open(ids.get(i)))
                .setPositiveButton("新建 / 导入",(d,i)->files.choose()).show();
    }
    void refresh(){
        if(id==null)return;
        score.allowPitch(!running&&!writing&&(editing()||quick));ui.render();
    }
    boolean hasRange(){return start>=0&&end>=start&&end<score.size();}
    void resetSelection(){start=end=-1;score.range(-1,-1);score.focus(-1,-1);refresh();}
    private void markRange(){
        score.range(start,end);if(screen==PHRASE)score.focus(start,end);score.select(start);refresh();
    }
    void selectBar(){
        stop();start=score.barStart(score.index());end=score.barEnd(score.index());markRange();
    }
    void chooseRange(){
        stop();endQuick();
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        RadioGroup unit=new RadioGroup(this);unit.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton byBar=new RadioButton(this),byNote=new RadioButton(this);
        byBar.setText("按小节");byNote.setText("按音符");unit.addView(byBar);unit.addView(byNote);byBar.setChecked(true);form.addView(unit);
        ArrayList<Integer> indices=new ArrayList<>();
        for(int i=0;i<score.size();i=score.barEnd(i)+1)indices.add(i);
        String[] labels=new String[indices.size()];
        for(int j=0;j<labels.length;j++)labels[j]="第 "+(score.barNumber(indices.get(j))+1)+" 小节";
        int first=hasRange()?start:score.index(),last=hasRange()?end:score.index();
        Spinner left=spinner(form,"从",labels,indices.indexOf(score.barStart(first)));
        Spinner right=spinner(form,"到",labels,indices.indexOf(score.barStart(last)));
        unit.setOnCheckedChangeListener((group,which)->{
            boolean notes=byNote.isChecked();String[] options=labels;
            if(notes){options=new String[score.size()];for(int j=0;j<options.length;j++)options[j]="第 "+(score.barNumber(j)+1)+" 节 · 第 "+(j-score.barStart(j)+1)+" 音";}
            for(Spinner box:new Spinner[]{left,right}){
                int index=box.getSelectedItemPosition();
                int position=notes?(box==left?indices.get(index):score.barEnd(indices.get(index))):indices.indexOf(score.barStart(index));
                box.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options));box.setSelection(position);
            }
        });
        if(hasRange()&&(first!=score.barStart(first)||last!=score.barEnd(last))){byNote.setChecked(true);left.setSelection(first);right.setSelection(last);}
        new AlertDialog.Builder(this).setTitle("选择范围").setView(scroll(form)).setPositiveButton("选定",(d,k)->{
            int x=left.getSelectedItemPosition(),y=right.getSelectedItemPosition();
            start=Math.min(x,y);end=Math.max(x,y);
            if(byBar.isChecked()){start=indices.get(start);end=score.barEnd(indices.get(end));}
            markRange();
        }).setNegativeButton("取消",null).setNeutralButton("全曲",(d,k)->{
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
    void meter(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        Spinner beats=spinner(form,"每小节拍数",new String[]{"1","2","3","4","5","6","7","8","9","10","11","12"},score.beats()-1);
        Spinner unit=spinner(form,"每拍时值",new String[]{"二分音符","四分音符","八分音符","十六分音符"},Integer.numberOfTrailingZeros(score.unit())-1);
        Spinner key=spinner(form,"调号",new String[]{"7♭ · C♭","6♭ · G♭","5♭ · D♭","4♭ · A♭","3♭ · E♭","2♭ · B♭","1♭ · F","无 · C","1♯ · G","2♯ · D","3♯ · A","4♯ · E","5♯ · B","6♯ · F♯","7♯ · C♯"},score.fifths()+7);
        form.addView(text("调号和拍号保存在本曲，改变调号不移调。",13));
        new AlertDialog.Builder(this).setTitle("调号与拍号").setView(scroll(form)).setNegativeButton("取消",null).setPositiveButton("应用",(d,i)->{
            int b=beats.getSelectedItemPosition()+1,u=2<<unit.getSelectedItemPosition(),f=key.getSelectedItemPosition()-7;
            if(b!=score.beats()||u!=score.unit()||f!=score.fifths()){score.meter(b,u,f);resetSelection();}
        }).show();
    }
    void settings(){
        stop();endQuick();LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        LinearLayout speedRow=row(form);TextView value=text(bpm+" BPM",20);
        SeekBar speed=new SeekBar(this);speed.setMax(210);speed.setProgress(bpm-30);
        button(speedRow,"−",v->speed.incrementProgressBy(-1));speedRow.addView(value);button(speedRow,"+",v->speed.incrementProgressBy(1));form.addView(speed);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){value.setText((30+p)+" BPM");}
            public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}
        });
        Spinner pre=spinner(form,"预备拍",new String[]{"关闭","1 小节","2 小节"},preBars);
        Spinner sub=spinner(form,"节拍细分",new String[]{"不细分","每拍 2 次","每拍 3 次","每拍 4 次"},division-1);
        Spinner step=spinner(form,"循环提速",new String[]{"关闭","每轮 +2 BPM","每轮 +5 BPM","每轮 +10 BPM"},speedStep==0?0:speedStep==2?1:speedStep==5?2:3);
        Spinner hz=spinner(form,"标准 A",new String[]{"440 Hz","441 Hz","442 Hz","443 Hz"},reference-440);
        CheckBox clicks=new CheckBox(this);clicks.setText("播放时伴拍");clicks.setChecked(click);form.addView(clicks);
        new AlertDialog.Builder(this).setTitle("练习设置").setView(scroll(form)).setNegativeButton("取消",null).setPositiveButton("应用",(d,i)->{
            bpm=30+speed.getProgress();reference=440+hz.getSelectedItemPosition();preBars=pre.getSelectedItemPosition();division=1+sub.getSelectedItemPosition();
            speedStep=new int[]{0,2,5,10}[step.getSelectedItemPosition()];
            click=clicks.isChecked();
            library.edit().putBoolean("click",click).putInt("tempo",bpm).putInt("hz",reference).putInt("pre",preBars).putInt("division",division).putInt("step",speedStep).apply();refresh();hint("已保存练习设置");
        }).show();
    }
    void hint(String message){
        status.setOnClickListener(null);status.setClickable(false);status.setText(message);status.removeCallbacks(hideHint);
        status.setVisibility(View.VISIBLE);
        status.postDelayed(hideHint,2600);
    }
    void stop(){
        boolean wasRunning=running;session++;audio.stop();mic.stop();mode=0;running=false;echo=false;
        if(wasRunning){score.setEnabled(true);refresh();status.setVisibility(View.GONE);}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void restart(){boolean listen=echo,follow=following,metro=metronome;stop();score.select(from);if(follow)requestMic(listen?3:2);else demo(metro);}
    private void prepare(){
        stop();endQuick();write(false);running=true;score.allowPitch(false);score.setEnabled(false);refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        from=hasRange()?start:score.index();to=hasRange()?end:score.size()-1;
        practiceTempo=bpm;round=1;
    }
    void demo(boolean metro){
        metronome=metro;following=false;prepare();int token=session;
        audio.play(score,bpm,score.beats(),score.unit(),violin,click,loop,metro,from,to,preBars,division,speedStep,reference,()->{
            if(token!=session)return;stop();score.select(from);hint("示范结束 · 可再听或跟练");
        });
        hint(metro?"节拍器 · "+bpm+" BPM · 每拍 "+division+" 次":(violin?"小提琴":"钢琴")+"示范 · "+(from+1)+"–"+(to+1)+(loop?" · 循环 +"+speedStep:""));
    }
    void requestMic(int task){
        stop();
        endQuick();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            requested=task;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},12);return;
        }
        if(task==1){tuning();return;}
        following=true;metronome=false;prepare();echo=task==3;
        if(echo&&!hasRange()){from=score.barStart(score.index());to=score.barEnd(score.index());}
        if(firstSound(from)>to){stop();hint("所选片段只有休止符");return;}
        if(echo)listenFirst();else follow();
    }
    private void listenFirst(){
        mic.stop();mode=0;refresh();int token=session;
        hint("第 "+round+" 轮 · 先听示范 · "+practiceTempo+" BPM");
        audio.play(score,practiceTempo,score.beats(),score.unit(),violin,click,false,false,from,to,preBars,division,0,reference,()->{
            if(session==token)score.postDelayed(()->{if(session==token)follow();},300);
        });
    }
    private int firstSound(int i){
        return score.firstSound(i,to);
    }
    private void follow(){
        practice.reset();mode=2;refresh();score.select(firstSound(from));hint("轮到你 · 请拉 "+TunerView.name(score.target()));
        mic.start(f->{
            if(mode!=2)return;
            if(f<0){stop();hint("麦克风不可用，请检查权限或占用");return;}
            if(score.index()<from||score.index()>to||score.target()==0){nextSound();return;}
            double pitch=TunerView.pitch(f,reference);int target=score.target();
            boolean hit=practice.accept(pitch,target,score.index(),SystemClock.elapsedRealtime());
            String label="目标 "+TunerView.name(target);
            if(f==0){hint(label+" · 请拉奏");return;}
            long cents=Math.round((pitch-target)*100);
            hint(String.format(Locale.CHINA,"%s   %s   %s%+d 音分",label,TunerView.name((int)Math.round(pitch)),Math.abs(cents)<=10?"准 ":cents>0?"偏高 ":"偏低 ",cents));
            if(hit)nextSound();
        });
    }
    private void nextSound(){
        int next=firstSound(score.index()<from||score.index()>to?from:score.index()+1);
        if(next<=to){score.select(next);hint("下一音 · "+TunerView.name(score.target()));return;}
        if(!loop){stop();score.select(from);hint("已完成本段 · "+round+" 轮");return;}
        round++;practiceTempo=Math.min(240,practiceTempo+speedStep);
        if(echo)listenFirst();else{score.select(firstSound(from));hint("第 "+round+" 轮 · "+TunerView.name(score.target()));}
    }
    void skip(){if(mode==2){practice.reset();nextSound();}else{stop();score.advance();}}
    private void tuning(){
        tuner=TunerDialog.show(this,score,audio,mic,reference,hz->{reference=hz;library.edit().putInt("hz",hz).apply();});
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        int task=requested;requested=0;
        if(code==12&&results.length>0&&results[0]==0&&task!=0)requestMic(task);
        else if(task==1)tuning();
        else hint("调音和跟练需要麦克风权限");
    }
    @Override protected void onPause(){if(tuner!=null&&tuner.isShowing())tuner.dismiss();stop();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){
        b.putInt("screen",screen);b.putBoolean("full",full);b.putBoolean("quick",quick);b.putBoolean("fold",fold);b.putBoolean("writing",writing);b.putInt("requested",requested);
        b.putString("id",id);b.putInt("cursor",score.index());b.putInt("start",start);b.putInt("end",end);b.putBoolean("loop",loop);super.onSaveInstanceState(b);
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result==RESULT_OK)files.result(req,data);
    }
    @Override protected void onDestroy(){ui.proof.release();super.onDestroy();}
    private void help(){
        message("琴伴 · 离线练习室","练习：点音定位，长按或点快改调整音高、指法和弓向。轻点空白处结束快改。点全屏只读谱。\n\n编谱：上下拖动符头，点属性直接修改，完成才保存。手写时双指翻谱。校对：从曲库导入教材照片，逐小节核对原图。\n\n调音：开启麦克风拉空弦，绿区为 ±5 音分，中线为目标音。\n\n跟练：音高在 ±25 音分内保持约 0.2 秒前进，重复音请停弓，休止自动跳过。听一句：按选区或本小节先示范后模仿，不评节奏。\n\n里丁 Op.35 第 5–8 小节摘编自 Mutopia #1781，Michael Fischer v. Mollard © 2011，CC BY 4.0，原页脚另标 3.0。\nhttps://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1781\nhttps://creativecommons.org/licenses/by/4.0/");
    }
}
