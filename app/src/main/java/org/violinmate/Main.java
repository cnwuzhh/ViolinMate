package org.violinmate;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class Main extends Activity {
    private static final int TEAL=0xff00695f, INK=0xff203543, PAPER=0xfffffdf7;
    private static final String[] NAMES={"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"};
    private final Player audio=new Player();
    private final Listener mic=new Listener();
    private final Practice practice=new Practice();
    private SharedPreferences library;
    private ScoreView score;
    private TextView title,status,tempo;
    private ImageView original;
    private LinearLayout page;
    private String id;
    private int bpm,beats,mode,requested,grade,reference=440;
    private boolean violin=true,click,loop;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable box(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(12));return g;}
    private TextView text(String s,int size){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(INK);
        t.setPadding(dp(8),dp(4),dp(8),dp(4));t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private Button button(LinearLayout row,String name,View.OnClickListener action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(name);b.setTextSize(14);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(13),0,dp(13),0);b.setTextColor(TEAL);b.setBackground(box(0xffe3f1ec));b.setOnClickListener(action);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(45));p.setMargins(dp(3),dp(2),dp(3),dp(2));row.addView(b,p);return b;
    }
    private LinearLayout row(){
        HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(true);
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);scroll.addView(line);page.addView(scroll,-1,-2);return line;
    }
    private void accent(Button b){b.setBackground(box(TEAL));b.setTextColor(Color.WHITE);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        library=getSharedPreferences("library",0);bpm=library.getInt("tempo",80);beats=library.getInt("beats",4);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(0xfff2f5f2);
        page.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(dp(7)+w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop()+dp(5),dp(7)+w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom()+dp(4));return w;});
        setContentView(page);
        reference=library.getInt("hz",440);
        boolean compact=getResources().getConfiguration().screenHeightDp<500;
        LinearLayout head=row();accent(button(head,"曲库",v->catalog()));button(head,"拍照",v->camera());button(head,"导入照片",v->pick());button(head,"新谱",v->create(null,null));button(head,"曲目信息",v->details());button(head,"帮助",v->help());
        button(head,"检查更新",v->Updates.check(this,(Button)v));
        title=text("",18);title.setTypeface(Typeface.DEFAULT_BOLD);title.setSingleLine();page.addView(title);
        LinearLayout desk=new LinearLayout(this);desk.setOrientation(getResources().getConfiguration().orientation==2?0:1);
        original=new ImageView(this);original.setScaleType(ImageView.ScaleType.FIT_CENTER);original.setBackgroundColor(0xffdededa);original.setOnClickListener(v->zoom());
        score=new ScoreView(this);desk.addView(original,new LinearLayout.LayoutParams(desk.getOrientation()==0?0:-1,desk.getOrientation()==0?-1:0,1));
        desk.addView(score,new LinearLayout.LayoutParams(desk.getOrientation()==0?0:-1,desk.getOrientation()==0?-1:0,1));page.addView(desk,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout edit=row();String[] labels={"下弓 ⊓","上弓 V","连到下音","指法 0–4","升半音","降半音","时值 +","时值 −","插入","删除","撤销","原图"};
        String[] actions={"downbow","upbow","slur","finger","up","down","longer","shorter","insert","delete","undo","source"};
        for(int i=0;i<labels.length;i++){String a=actions[i];button(edit,labels[i],v->{stop();if(a.equals("source")){if(original.getDrawable()!=null)original.setVisibility(original.isShown()?View.GONE:View.VISIBLE);else hint("本曲没有照片");}else{score.edit(a);hint(score.getContentDescription().toString());}});}
        status=text("",16);status.setSingleLine();status.setTextColor(TEAL);page.addView(status);
        if(compact)title.setVisibility(View.GONE);
        LinearLayout tools=compact?edit:row();button(tools,"调音",v->listen(1));button(tools,"节拍器",v->play(true));
        tempo=button(tools,bpm+" BPM · "+beats+"/4",v->settings());
        button(tools,"小提琴",v->{violin=!violin;((Button)v).setText(violin?"小提琴":"钢琴");stop();});
        button(tools,"伴拍 关",v->{click=!click;((Button)v).setText(click?"伴拍 开":"伴拍 关");stop();});
        button(tools,"循环 关",v->{loop=!loop;((Button)v).setText(loop?"循环 开":"循环 关");stop();});
        LinearLayout controls=row();button(controls,"回首",v->{stop();score.select(0);});accent(button(controls,"示范",v->play(false)));accent(button(controls,"跟练",v->listen(2)));button(controls,"停止",v->stop());button(controls,"跳过",v->{score.advance();practice.reset();});
        seed();open(library.getString("last","rieding"));if(state!=null)score.select(state.getInt("cursor"));
    }
    private void seed(){
        if(library.contains("name:rieding"))return;
        library.edit().putString("name:rieding","里丁 · b 小调协奏曲 Op.35 第 5–8 小节").putString("name:scale","D 大调 · 一把位音阶").apply();
        score.load("scale",new int[]{62,64,66,67,69,71,73,74,73,71,69,67,66,64,62});
        score.load("rieding",new int[]{78,83,78,76,74,73,71,66,67,66,67,71,69,67,66,62,59});
        for(int k:new int[]{9,10,12,13,15}){score.select(k);score.edit("shorter");}
        score.select(14);score.edit("longer");score.select(16);score.edit("longer");score.edit("longer");
        for(int k:new int[]{0,2,4,6,8,9,11,12,14}){score.select(k);score.edit("slur");}
    }
    private String name(String key){int g=library.getInt("grade:"+key,0);return (g==0?"":g+" 级   ·   ")+library.getString("name:"+key,"未命名");}
    private void open(String key){
        stop();id=key;grade=library.getInt("grade:"+id,0);library.edit().putString("last",id).apply();title.setText(name(id));score.load(id,null);
        File file=new File(getFilesDir(),id+".jpg");original.setImageDrawable(null);original.setVisibility(View.GONE);
        if(file.exists()){original.setImageBitmap(BitmapFactory.decodeFile(file.getPath()));original.setVisibility(View.VISIBLE);hint("对照原图校正音高和时值 · 点图放大");}
        else hint("点选音符编辑 · 左右滑动工具栏查看更多");
    }
    private void catalog(){
        stop();ArrayList<String> ids=new ArrayList<>();for(String k:library.getAll().keySet())if(k.startsWith("name:"))ids.add(k.substring(5));
        ids.sort(Comparator.comparingInt((String k)->library.getInt("grade:"+k,0)).thenComparing(this::name));
        String[] entries=new String[ids.size()];for(int i=0;i<ids.size();i++)entries[i]=name(ids.get(i));
        new AlertDialog.Builder(this).setTitle("本机曲库 · 按级别排列").setItems(entries,(d,i)->open(ids.get(i))).show();
    }
    private void details(){info(id,null,null);}
    private void create(int[] notes,Bitmap bitmap){info(UUID.randomUUID().toString(),notes,bitmap);}
    private void info(String key,int[] notes,Bitmap bitmap){
        stop();boolean fresh=!key.equals(id);LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        EditText field=new EditText(this);field.setSingleLine();field.setText(fresh?"练习曲 "+(library.getAll().size()):library.getString("name:"+key,""));form.addView(field);
        Spinner grades=new Spinner(this);grades.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"不指定级别","3 级","4 级","5 级","6 级","7 级","8 级","9 级","10 级"}));grades.setSelection(fresh||grade==0?0:grade-2);form.addView(grades);
        if(bitmap!=null)form.addView(text(notes.length==0?"未定位音符，保留原图，从一个可编辑的 A4 开始。":"检出 "+notes.length+" 个候选音，默认四分音符，请校正。",15));
        new AlertDialog.Builder(this).setTitle(fresh?"存入曲库":"编辑曲目信息").setView(form).setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
            int pos=grades.getSelectedItemPosition();String n=field.getText().toString().trim();
            if(bitmap!=null)try(FileOutputStream out=openFileOutput(key+".jpg",0)){if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException();}catch(IOException e){hint("图片保存失败，请检查空间");return;}
            library.edit().putString("name:"+key,n.isEmpty()?"未命名":n).putInt("grade:"+key,pos==0?0:pos+2).apply();
            if(fresh)score.load(key,notes);open(key);
        }).show();
    }
    private void settings(){
        stop();LinearLayout form=new LinearLayout(this);form.setOrientation(1);TextView value=text(bpm+" BPM",20);form.addView(value);
        SeekBar speed=new SeekBar(this);speed.setMax(210);speed.setProgress(bpm-30);form.addView(speed);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){value.setText((30+p)+" BPM");}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        Spinner meter=new Spinner(this);meter.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"2/4","3/4","4/4"}));meter.setSelection(beats-2);form.addView(meter);
        Spinner hz=new Spinner(this);hz.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"调音 / 跟练 A = 440 Hz","调音 / 跟练 A = 441 Hz","调音 / 跟练 A = 442 Hz","调音 / 跟练 A = 443 Hz"}));hz.setSelection(reference-440);form.addView(hz);
        new AlertDialog.Builder(this).setTitle("速度与拍号").setView(form).setPositiveButton("确定",(d,i)->{bpm=30+speed.getProgress();beats=2+meter.getSelectedItemPosition();reference=440+hz.getSelectedItemPosition();library.edit().putInt("tempo",bpm).putInt("beats",beats).putInt("hz",reference).apply();tempo.setText(bpm+" BPM · "+beats+"/4");}).show();
    }
    private void play(boolean metro){stop();audio.play(score,bpm,beats,violin,click,loop,metro);hint(metro?"节拍器 · "+bpm+" BPM":"从选中音示范 · "+(violin?"小提琴":"钢琴"));}
    private void hint(String message){status.setText(message);}
    private void stop(){audio.stop();mic.stop();mode=0;hint("已停止");}
    private String note(int n){return NAMES[n%12]+(n/12-1);}
    private void listen(int task){
        stop();if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){requested=task;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},12);return;}
        mode=task;practice.reset();hint(task==1?"请拉空弦 G3 / D4 / A4 / E5":"请拉 "+note(score.target()));
        mic.start(f->{
            if(mode==0)return;
            if(f<0){stop();hint("麦克风不可用，请检查权限或占用");return;}
            double pitch=f>0?69+12*Math.log(f/reference)/Math.log(2):0;
            int target=mode==1?(int)Math.round(pitch):score.target();
            boolean hit=mode==2&&practice.accept(pitch,target,score.index(),SystemClock.elapsedRealtime());
            if(f==0){hint(mode==1?"等待琴声 · A = "+reference+" Hz":"目标 "+note(target)+" · 请拉奏");return;}
            long cents=Math.round((pitch-target)*100);
            hint(String.format(Locale.CHINA,"%s  %.1f Hz   %s%+d 音分",mode==1?note(target):"目标 "+note(target),f,Math.abs(cents)<=10?"准 ":cents>0?"偏高 ":"偏低 ",cents));
            if(hit){if(score.index()+1==score.notes().length&&!loop){stop();hint("已完成本段 · 回首可再练一次");}else{score.advance();hint("下一音  "+note(score.target()));}}
        });
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){if(code==12&&results.length>0&&results[0]==0&&requested!=0)listen(requested);else hint("调音和跟练需要麦克风权限");}
    @Override protected void onPause(){stop();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){b.putInt("cursor",score.index());super.onSaveInstanceState(b);}
    private void camera(){
        Intent intent=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,Capture.PHOTO);
        intent.setClipData(ClipData.newRawUri("photo",Capture.PHOTO));intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(intent,1);}catch(ActivityNotFoundException e){hint("无系统相机，请导入照片");}
    }
    private void pick(){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),2);}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result!=RESULT_OK)return;
        Uri uri=req==1?Capture.PHOTO:data==null?null:data.getData();if(uri==null)return;
        hint("本机识谱中…");new Thread(()->{
            try{Bitmap b=Photo.read(getContentResolver(),uri);int[] notes=Scan.recognize(b);
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())create(notes,b);});
            }catch(Exception e){runOnUiThread(()->hint("无法读取图片，请换一张 JPEG 照片"));}
        }).start();
    }
    private void zoom(){
        HorizontalScrollView h=new HorizontalScrollView(this);ScrollView s=new ScrollView(this);ImageView im=new ImageView(this);im.setImageDrawable(original.getDrawable());s.addView(im);h.addView(s);new AlertDialog.Builder(this).setView(h).setPositiveButton("返回",null).show();
    }
    private void help(){new AlertDialog.Builder(this).setTitle("琴伴 · 离线练习室").setMessage("横向滑动工具栏查看更多。点音符后修改，重复点弓法可清除，连弓连接到下一音。编辑自动存本机。\n\n拍照时单页正对镜头，保持谱线水平。识别只估计自然音，请核对节奏和变音。点原图查看细节。\n\n跟练时拉准约 0.2 秒进入下一音，同音请短暂停弓。仅判断音高，不评定考级成绩。\n\n示例：Oskar Rieding Op.35，第 5–8 小节据 Mutopia #1781，Michael Fischer v. Mollard © 2011，改编为单声部。\nhttps://www.mutopiaproject.org/cgibin/piece-info.cgi?id=1781\nhttps://creativecommons.org/licenses/by/4.0/\n原版页脚另标 CC BY 3.0。").setPositiveButton("知道了",null).show();}
}
