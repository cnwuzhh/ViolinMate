package org.violinmate;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class Main extends Activity {
    private static final int TEAL=0xff00695f, INK=0xff203543;
    private final Player audio=new Player();
    private final Listener mic=new Listener();
    private final Practice practice=new Practice();
    private SharedPreferences library;
    private ScoreView score;
    private LibraryFiles files;
    private TextView title,status,tempo;
    private Button sound,repeat,clickButton,pen,section;
    ImageView original;
    private LinearLayout page,tools;
    String id;
    private int bpm,reference,preBars,division,speedStep,mode,requested;
    private int start=-1,end=-1,from,to,practiceTempo,round,session,locked;
    private boolean violin,click,loop,writing,echo;
    private TunerView gauge;
    private AlertDialog tuner;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable box(int color){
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
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(0xfff2f5f2);
        page.setOnApplyWindowInsetsListener((v,w)->{
            v.setPadding(dp(6)+w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop()+dp(3),dp(6)+w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom()+dp(3));return w;
        });
        setContentView(page);
        boolean compact=getResources().getConfiguration().screenHeightDp<500;
        LinearLayout head=row(page);
        toggle(button(head,"曲库",v->catalog()),true);
        button(head,"文件",v->files.choose());button(head,"拍照",v->files.camera(false));
        button(head,"续页",v->files.more());button(head,"原图",v->files.pages());
        button(head,"调音",v->requestMic(1));button(head,"帮助",v->help());
        button(head,"检查更新",v->Updates.check(this,(Button)v));
        title=text("",18);title.setTypeface(Typeface.DEFAULT_BOLD);title.setSingleLine();
        title.setOnClickListener(v->files.choose());if(!compact)page.addView(title);
        LinearLayout desk=new LinearLayout(this);
        desk.setOrientation(getResources().getConfiguration().orientation==2?0:1);
        original=new ImageView(this);original.setScaleType(ImageView.ScaleType.FIT_CENTER);original.setBackgroundColor(0xffdededa);
        original.setOnClickListener(v->files.zoom());original.setOnLongClickListener(v->{files.pages();return true;});
        score=new ScoreView(this);files=new LibraryFiles(this,library,score);
        score.setOnClickListener(v->{if(mode==0)hint(score.getContentDescription().toString());});
        for(View surface:new View[]{original,score})desk.addView(surface,new LinearLayout.LayoutParams(desk.getOrientation()==0?0:-1,desk.getOrientation()==0?-1:0,1));
        page.addView(desk,new LinearLayout.LayoutParams(-1,0,1));
        status=text("",15);status.setSingleLine();status.setTextColor(TEAL);page.addView(status);
        if(compact){tools=head;}else{
            LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);page.addView(bar);
            section=button(bar,"练习 ▾",v->switchTools());
            tools=row(bar);
        }
        if(compact)section=button(head,"编谱 ▾",v->switchTools());
        if(!compact)populate(0);else practiceTools(head);
        LinearLayout controls=row(page);
        button(controls,"回首",v->{stop();score.select(hasRange()?start:0);});
        toggle(button(controls,"示范",v->demo(false)),true);
        toggle(button(controls,"跟练",v->requestMic(2)),true);
        button(controls,"停止",v->stop());
        tempo=button(controls,"速度",v->settings());
        button(controls,"听一句",v->requestMic(3));button(controls,"跳过",v->skip());
        if(compact)button(controls,"编谱 ▾",v->switchTools());
        seed();seedEtude();open(library.getString("last","rieding"));
        if(state!=null&&id.equals(state.getString("id"))){
            score.select(state.getInt("cursor"));start=state.getInt("start",-1);end=state.getInt("end",-1);
            if(hasRange())score.range(start,end);loop=state.getBoolean("loop");refresh();
        }
    }
    private void switchTools(){
        String[] labels={"练习 · 选段 / 节拍器","音符 · 时值 / 调拍号","弓法 · 指法 / 把位","批注 · 手写"};
        new AlertDialog.Builder(this).setTitle("工具栏").setItems(labels,(d,i)->{
            if(getResources().getConfiguration().screenHeightDp<500){
                if(i==0){((HorizontalScrollView)tools.getParent()).fullScroll(View.FOCUS_RIGHT);return;}
                String[][] pairs=actions(i);
                String[] names=new String[pairs.length];for(int j=0;j<names.length;j++)names[j]=pairs[j][0];
                new AlertDialog.Builder(this).setTitle(labels[i]).setItems(names,(dialog,k)->edit(pairs[k][1])).show();
            }else populate(i);
        }).show();
    }
    private String[][] actions(int index){
        if(index==1)return new String[][]{{"升半音","up"},{"降半音","down"},{"时值 −","shorter"},{"时值 +","longer"},{"附点","dot"},{"三连音","triplet"},{"休止","rest"},{"插入","insert"},{"删除","delete"},{"调拍号","meter"},{"撤销","undo"}};
        if(index==2)return new String[][]{{"下弓 ⊓","downbow"},{"上弓 V","upbow"},{"连到下音","slur"},{"设 A","a"},{"设 B","b"},{"连弓 A–B","connect"},{"自动弓向","autoBow"},{"指法","finger"},{"把位","position"},{"弓段","region"},{"清选区","clear"},{"撤销","undo"}};
        return new String[][]{{writing?"退出手写":"手写","ink"},{"撤销","undo"},{"清空笔迹","clearInk"},{"原图","photo"}};
    }
    private void populate(int index){
        tools.removeAllViews();pen=null;
        if(index!=3)write(false);
        section.setText(new String[]{"练习 ▾","音符 ▾","弓法 ▾","批注 ▾"}[index]);
        if(index==0)practiceTools(tools);
        else for(String[] pair:actions(index)){
            Button b=button(tools,pair[0],v->edit(pair[1]));if(pair[1].equals("ink")){pen=b;toggle(b,writing);}
        }
        ((HorizontalScrollView)tools.getParent()).scrollTo(0,0);
    }
    private void practiceTools(LinearLayout line){
        sound=button(line,"音色",v->{stop();violin=!violin;library.edit().putBoolean("violin",violin).apply();refresh();});
        repeat=button(line,"循环",v->{stop();loop=!loop;refresh();});
        button(line,"本小节",v->selectBar());button(line,"设 A",v->edit("a"));button(line,"设 B",v->edit("b"));
        button(line,"清选区",v->edit("clear"));
        button(line,"节拍器",v->demo(true));
        clickButton=button(line,"伴拍",v->{stop();click=!click;library.edit().putBoolean("click",click).apply();refresh();});
        button(line,"速度 / 预备拍",v->settings());button(line,"上一节",v->adjacent(-1));button(line,"下一节",v->adjacent(1));
        if(id!=null)refresh();
    }
    private void write(boolean active){
        writing=active;score.ink(active);
        if(pen!=null){toggle(pen,writing);pen.setText(writing?"退出手写":"手写");}
    }
    private void edit(String action){
        stop();int i=score.index();
        switch(action){
            case "a":start=i;end=-1;score.range(-1,-1);refresh();hint("A = 第 "+(i+1)+" 音 · 选结束音再点设 B");return;
            case "b":
                if(start<0){hint("先选起点，点设 A");return;}
                end=Math.max(start,i);start=Math.min(start,i);markRange();return;
            case "clear":resetSelection();hint("已取消选区");return;
            case "connect":
                if(!hasRange()||start==end){hint("先设置不同的 A、B 两个音");return;}
                score.connect(start,end);hint("已切换选区连弓");return;
            case "meter":settings();return;
            case "photo":files.pages();return;
            case "ink":write(!writing);hint(writing?"手写中 · 双指滚动，退出后选音":"已退出手写");return;
            case "clearInk":
                new AlertDialog.Builder(this).setMessage("清空本曲全部手写标注？").setNegativeButton("取消",null)
                        .setPositiveButton("清空",(d,k)->score.edit("clearInk")).show();return;
            case "insert":
                if(score.size()>=4096){hint("单曲最多 4096 音，请分段编辑");return;}
                resetSelection();break;
            case "delete":resetSelection();break;
            case "undo":
                score.edit(action);start=score.rangeStart();end=score.rangeEnd();refresh();
                hint(score.getContentDescription().toString());return;
        }
        score.edit(action);hint(score.getContentDescription().toString());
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
        stop();id=key;library.edit().putString("last",id).apply();write(false);score.load(id,null);
        resetSelection();files.show(0,true);
        if(files.count()==0)hint("点音符选起点 · 工具栏可左右滑动");
    }
    private void catalog(){
        stop();ArrayList<String> ids=new ArrayList<>();
        for(String k:library.getAll().keySet())if(k.startsWith("name:"))ids.add(k.substring(5));
        ids.sort(Comparator.comparingInt((String k)->library.getInt("grade:"+k,0)).thenComparing(this::name));
        String[] entries=new String[ids.size()];for(int i=0;i<ids.size();i++)entries[i]=name(ids.get(i));
        new AlertDialog.Builder(this).setTitle("本机曲库 · 按级别排列").setItems(entries,(d,i)->open(ids.get(i)))
                .setPositiveButton("新建 / 导入",(d,i)->files.choose()).show();
    }
    void refresh(){
        title.setText((hasRange()?"A–B "+(start+1)+"–"+(end+1)+"   ·   ":"")+name(id));
        tempo.setText(bpm+" BPM  ·  "+score.beats()+"/"+score.unit());
        sound.setText(violin?"小提琴":"钢琴");
        repeat.setText(loop?"循环 开":"循环 关");toggle(repeat,loop);
        clickButton.setText(click?"伴拍 开":"伴拍 关");toggle(clickButton,click);
    }
    private boolean hasRange(){return start>=0 && end>=start && end<score.size();}
    void resetSelection(){start=end=-1;score.range(-1,-1);refresh();}
    private void markRange(){
        score.range(start,end);score.select(start);refresh();hint("已选第 "+(start+1)+"–"+(end+1)+" 音 · 可示范或跟练");
    }
    private void selectBar(){stop();int i=score.index();start=score.barStart(i);end=score.barEnd(i);markRange();}
    private void adjacent(int dir){
        stop();int i=dir<0?score.barStart(score.index())-1:score.barEnd(score.index())+1;
        if(i<0||i>=score.size()){hint(dir<0?"已经是第一小节":"已经是最后一小节");return;}
        score.select(i);selectBar();
    }
    private void settings(){
        stop();LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        LinearLayout speedRow=row(form);TextView value=text(bpm+" BPM",20);
        SeekBar speed=new SeekBar(this);speed.setMax(210);speed.setProgress(bpm-30);
        button(speedRow,"−",v->speed.incrementProgressBy(-1));speedRow.addView(value);button(speedRow,"+",v->speed.incrementProgressBy(1));form.addView(speed);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean u){value.setText((30+p)+" BPM");}
            public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}
        });
        Spinner beats=spinner(form,"每小节拍数",new String[]{"1","2","3","4","5","6","7","8","9","10","11","12"},score.beats()-1);
        Spinner unit=spinner(form,"每拍时值",new String[]{"二分音符","四分音符","八分音符","十六分音符"},Integer.numberOfTrailingZeros(score.unit())-1);
        Spinner key=spinner(form,"调号",new String[]{"7♭ · C♭","6♭ · G♭","5♭ · D♭","4♭ · A♭","3♭ · E♭","2♭ · B♭","1♭ · F","无 · C","1♯ · G","2♯ · D","3♯ · A","4♯ · E","5♯ · B","6♯ · F♯","7♯ · C♯"},score.fifths()+7);
        form.addView(text("调号和拍号保存在本曲，改变调号不移调。",13));
        Spinner pre=spinner(form,"预备拍",new String[]{"关闭","1 小节","2 小节"},preBars);
        Spinner sub=spinner(form,"节拍细分",new String[]{"不细分","每拍 2 次","每拍 3 次","每拍 4 次"},division-1);
        Spinner step=spinner(form,"循环提速",new String[]{"关闭","每轮 +2 BPM","每轮 +5 BPM","每轮 +10 BPM"},speedStep==0?0:speedStep==2?1:speedStep==5?2:3);
        Spinner hz=spinner(form,"标准 A",new String[]{"440 Hz","441 Hz","442 Hz","443 Hz"},reference-440);
        new AlertDialog.Builder(this).setTitle("乐谱与练习设置").setView(scroll(form)).setNegativeButton("取消",null).setPositiveButton("应用",(d,i)->{
            bpm=30+speed.getProgress();reference=440+hz.getSelectedItemPosition();preBars=pre.getSelectedItemPosition();division=1+sub.getSelectedItemPosition();
            speedStep=new int[]{0,2,5,10}[step.getSelectedItemPosition()];
            int b=beats.getSelectedItemPosition()+1,u=2<<unit.getSelectedItemPosition(),f=key.getSelectedItemPosition()-7;
            if(b!=score.beats()||u!=score.unit()||f!=score.fifths()){score.meter(b,u,f);resetSelection();}
            library.edit().putInt("tempo",bpm).putInt("hz",reference).putInt("pre",preBars).putInt("division",division).putInt("step",speedStep).apply();refresh();hint("已保存练习设置");
        }).show();
    }
    void hint(String message){status.setText(message);}
    void stop(){
        session++;audio.stop();mic.stop();mode=0;echo=false;hint("已停止");
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void prepare(){
        stop();write(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        from=hasRange()?start:score.index();to=hasRange()?end:score.size()-1;
        practiceTempo=bpm;round=1;
    }
    private void demo(boolean metro){
        prepare();int token=session;
        audio.play(score,bpm,score.beats(),score.unit(),violin,click,loop,metro,from,to,preBars,division,speedStep,reference,()->{
            if(token!=session)return;stop();score.select(from);hint("示范结束 · 可再听或跟练");
        });
        hint(metro?"节拍器 · "+bpm+" BPM · 每拍 "+division+" 次":(violin?"小提琴":"钢琴")+"示范 · "+(from+1)+"–"+(to+1)+(loop?" · 循环 +"+speedStep:""));
    }
    private void requestMic(int task){
        stop();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            requested=task;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},12);return;
        }
        if(task==1){tuning();return;}
        prepare();echo=task==3;
        if(echo&&!hasRange()){from=score.barStart(score.index());to=score.barEnd(score.index());}
        if(firstSound(from)>to){stop();hint("所选片段只有休止符");return;}
        if(echo)listenFirst();else follow();
    }
    private void listenFirst(){
        mic.stop();mode=0;int token=session;
        hint("第 "+round+" 轮 · 先听示范 · "+practiceTempo+" BPM");
        audio.play(score,practiceTempo,score.beats(),score.unit(),violin,click,false,false,from,to,preBars,division,0,reference,()->{
            if(session==token)score.postDelayed(()->{if(session==token)follow();},300);
        });
    }
    private int firstSound(int i){
        return score.firstSound(i,to);
    }
    private void follow(){
        practice.reset();mode=2;score.select(firstSound(from));hint("轮到你 · 请拉 "+TunerView.name(score.target()));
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
    private void skip(){if(mode==2){practice.reset();nextSound();}else{stop();score.advance();}}
    private void tuning(){
        locked=0;LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        gauge=new TunerView(this);form.addView(gauge,-1,dp(200));
        LinearLayout strings=row(form);Button[] options=new Button[5];int[] open={0,55,62,69,76};
        for(int i=0;i<open.length;i++){
            final int midi=open[i];
            options[i]=button(strings,i==0?"自动":TunerView.name(midi),v->{
                locked=midi;for(Button b:options)toggle(b,b==v);tuneInput();
            });
        }
        toggle(options[0],true);
        LinearLayout refs=row(form);refs.addView(text("标准音",14));
        for(int n:new int[]{55,62,69,76})button(refs,TunerView.name(n),v->{
            stop();gauge.update(0,n,reference);audio.tone(score,n,reference);
            int token=session;score.postDelayed(()->{if(session==token&&tuner.isShowing())tuneInput();},3400);
        });
        form.addView(text("上排锁定琴弦，下排播放参考音。播放时暂停收音。",13));
        tuner=new AlertDialog.Builder(this).setTitle("调音器 · A = "+reference+" Hz").setView(scroll(form)).setPositiveButton("完成",null).create();
        tuner.setOnDismissListener(d->stop());tuner.show();tuneInput();
    }
    private void tuneInput(){
        stop();mode=1;gauge.update(0,locked,reference);
        mic.start(f->{if(mode==1)gauge.update(f,locked,reference);});
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        int task=requested;requested=0;
        if(code==12&&results.length>0&&results[0]==0&&task!=0)requestMic(task);
        else hint("调音和跟练需要麦克风权限");
    }
    @Override protected void onPause(){if(tuner!=null&&tuner.isShowing())tuner.dismiss();stop();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){
        b.putString("id",id);b.putInt("cursor",score.index());b.putInt("start",start);b.putInt("end",end);b.putBoolean("loop",loop);super.onSaveInstanceState(b);
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result==RESULT_OK)files.result(req,data);
    }
    private void help(){
        message("琴伴 · 离线练习室","文件：新建、导入多页照片或 MusicXML、导出乐谱。拍照保持水平，识别后需校对节奏和变音。\n\n编谱：点「练习 ▾」切换音符、弓法或批注。手机横屏点「编谱 ▾」。各栏可左右滑动。先选音再设 A、B，选段可连弓、示范、循环。点 BPM 调节拍号、速度、预备拍和提速。\n\n跟练：音高在 ±25 音分内保持约 0.2 秒前进，重复音请停弓，休止自动跳过。听一句：按选区或本小节先示范后模仿，不评节奏。\n\n里丁 Op.35 第 5–8 小节摘编自 Mutopia #1781，Michael Fischer v. Mollard © 2011，CC BY 4.0，原页脚另标 3.0。\nhttps://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1781\nhttps://creativecommons.org/licenses/by/4.0/");
    }
}
