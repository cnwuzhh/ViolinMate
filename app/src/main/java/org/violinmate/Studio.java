package org.violinmate;

import android.app.AlertDialog;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Renders the four workspaces. Changing tools never replaces the active ScoreView. */
final class Studio {
    static final int PRACTICE=0, PHRASE=1, EDIT=2, PROOF=3;
    static final int TEAL=0xff00695f,INK=0xff173833,SOFT=0xffdcf2eb,PALE=0xfff1f6f4;
    private final Main a;
    private final ScoreView score;
    private final FrameLayout root;
    private final LinearLayout desk,top,bottom,properties,bubble;
    private final ScrollView panel;
    private final Button exit;
    private final boolean wide,shortWindow;
    final ProofView proof;
    private TextView title,subtitle;
    private Button previous,next;
    private int proofPage=-1,rangePage=-1;
    private boolean manualPage;
    private final BitSet checked=new BitSet();
    private int checkedRevision;
    private int dp(int n){return a.dp(n);}
    private GradientDrawable shape(int color){return a.box(color);}
    private LinearLayout line(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);l.setBaselineAligned(false);return l;}
    private LinearLayout column(){LinearLayout l=line();l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private void space(LinearLayout row){row.addView(new Space(a),flex());}
    private LinearLayout addRow(LinearLayout parent){LinearLayout l=line();parent.addView(l,-1,dp(48));return l;}
    private TextView caption(String name,int size){
        TextView v=a.text(name,size);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setTextColor(INK);return v;
    }
    private Button key(LinearLayout row,String name,Runnable cb){
        Button b=new Button(a);b.setText(name);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(0);b.setMinimumHeight(0);b.setSingleLine();b.setTextSize(15);
        b.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setStateListAnimator(null);b.setPadding(dp(3),0,dp(3),0);b.setGravity(Gravity.CENTER);
        b.setBackground(shape(Color.WHITE));b.setTextColor(INK);b.setOnClickListener(v->cb.run());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1);p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,p);return b;
    }
    private Button fixed(LinearLayout row,String name,int size,Runnable cb){
        Button b=key(row,name,cb);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)b.getLayoutParams();p.weight=0;p.width=dp(size);return b;
    }
    private Button enable(Button b,boolean on){b.setEnabled(on);b.setAlpha(on?1f:.38f);return b;}
    private void active(Button b,boolean selected){b.setSelected(selected);b.setBackground(shape(selected?SOFT:Color.WHITE));b.setTextColor(selected?TEAL:INK);}
    private void primary(Button b){b.setTextColor(Color.WHITE);b.setBackground(shape(TEAL));}
    private void outline(Button b){GradientDrawable g=shape(Color.WHITE);g.setStroke(dp(1),0xffc9dcd6);b.setBackground(g);}
    Studio(Main main,FrameLayout page,LinearLayout surfaces,ScoreView view){
        a=main;root=page;score=view;desk=surfaces;
        int w=a.getResources().getConfiguration().screenWidthDp,h=a.getResources().getConfiguration().screenHeightDp;
        wide=w>=700;shortWindow=h<=520;
        proof=new ProofView(a);desk.addView(proof,0);proof.setVisibility(View.GONE);
        top=column();bottom=column();top.setBackgroundColor(Color.WHITE);bottom.setBackgroundColor(Color.WHITE);
        top.setElevation(dp(2));bottom.setElevation(dp(3));
        root.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));root.addView(bottom,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        properties=column();properties.setPadding(dp(10),dp(6),dp(10),dp(14));panel=a.scroll(properties);panel.setBackgroundColor(PALE);root.addView(panel);
        bubble=column();GradientDrawable edge=shape(Color.WHITE);edge.setStroke(dp(1),0xffa6c7bd);bubble.setBackground(edge);bubble.setPadding(dp(6),dp(5),dp(6),dp(5));bubble.setElevation(dp(12));bubble.setVisibility(View.GONE);root.addView(bubble);
        exit=new Button(a);exit.setText("退出全屏");exit.setTextColor(TEAL);exit.setBackground(shape(0xeef1f6f4));exit.setOnClickListener(v->a.fullscreen(false));
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(dp(90),dp(44),Gravity.RIGHT|Gravity.TOP);ep.setMargins(0,dp(4),dp(5),0);root.addView(exit,ep);
        score.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(a.quick)positionBubble();});
        score.setOnScrollChangeListener((v,x,y,ox,oy)->{if(a.quick)positionBubble();});
    }
    void render(){
        top.removeAllViews();bottom.removeAllViews();boolean edit=a.editing(),proofing=a.screen==PROOF;
        top.setVisibility(a.full?View.GONE:View.VISIBLE);bottom.setVisibility(a.full?View.GONE:View.VISIBLE);exit.setVisibility(a.full?View.VISIBLE:View.GONE);
        LinearLayout nav=addRow(top);nav.setPadding(dp(wide?12:2),0,dp(wide?12:2),0);
        fixed(nav,"曲库",wide?68:42,a::catalog);
        if(wide){nav.addView(caption("琴伴",16));space(nav);}
        LinearLayout tabs=line();tabs.setBackground(shape(PALE));nav.addView(tabs,wide?new LinearLayout.LayoutParams(dp(318),-1):flex());
        String[] titles={"练习","听一句","编谱","校对"};
        for(int i=0;i<titles.length;i++){
            final int t=i;Button b=key(tabs,titles[i],()->a.navigate(t));b.setSelected(i==a.screen);
            b.setTextColor(i==a.screen?TEAL:0xff536962);b.setBackground(shape(i==a.screen?Color.WHITE:PALE));
            if(i==a.screen){b.setTypeface(Typeface.DEFAULT_BOLD);b.setElevation(dp(2));}
        }
        if(wide)space(nav);
        if(edit){if(wide)fixed(nav,"取消",54,a::leaveEdit);primary(fixed(nav,"完成",wide?72:46,()->a.finishEdit(true,PRACTICE)));}
        else{
            fixed(nav,"调音",wide?62:41,()->a.requestMic(1));
            if(wide)fixed(nav,"全屏",52,()->a.fullscreen(true));
            fixed(nav,"更多",wide?54:38,a::more);
        }
        boolean info=!wide||!shortWindow||proofing;
        LinearLayout line=info?addRow(top):null;title=caption("",wide?19:16);title.setTypeface(Typeface.DEFAULT_BOLD);subtitle=caption("",13);subtitle.setTextColor(0xff526d69);
        if(info){
            line.setPadding(dp(wide?14:4),0,dp(wide?14:4),0);line.addView(title,flex());if(wide)line.addView(subtitle);
            if(proofing){outline(fixed(line,"原图",53,this::pages));fixed(line,"复位",47,proof::resetZoom);}
            if(edit)outline(fixed(line,a.fold?"展开属性":"收起属性",75,a::fold));
            else if(!a.running){if(a.screen==PRACTICE)active(fixed(line,"快改",54,a::quickEdit),true);outline(fixed(line,a.hasRange()?"改选段":"选段",64,a::chooseRange));}
        }
        previous=next=null;
        if(edit)editorDock();else practiceDock();
        int topSpace=a.full?0:(info?96:48),bottomSpace=a.full?0:48*bottom.getChildCount();
        int side=edit&&!a.fold&&wide?Math.min(308,a.getResources().getConfiguration().screenWidthDp/3):0;
        int below=edit&&!a.fold&&!wide?Math.min(248,a.getResources().getConfiguration().screenHeightDp/3):0;
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-1);p.setMargins(0,dp(topSpace),dp(side),dp(bottomSpace+below));desk.setLayoutParams(p);
        panel.setVisibility(side+below==0?View.GONE:View.VISIBLE);
        FrameLayout.LayoutParams panelParams=new FrameLayout.LayoutParams(wide?dp(side):-1,wide?-1:dp(below),wide?Gravity.RIGHT:Gravity.BOTTOM);
        panelParams.setMargins(0,wide?dp(topSpace):0,0,dp(bottomSpace));panel.setLayoutParams(panelParams);
        boolean horizontal=proofing?shortWindow:a.original.getVisibility()==View.VISIBLE&&wide;
        desk.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        for(View v:new View[]{proof,a.original,score})v.setLayoutParams(new LinearLayout.LayoutParams(horizontal?0:-1,horizontal?-1:0,1));
        proof.setVisibility(proofing?View.VISIBLE:View.GONE);score.setBackgroundColor(Color.WHITE);
        if(!proofing&&proofPage>=0){proof.release();proofPage=-1;}
        a.status.setTranslationY(-dp(bottomSpace+4));update();
    }
    private void practiceDock(){
        boolean phrase=a.screen==PHRASE;
        if(phrase&&!shortWindow&&!a.running){
            LinearLayout bars=addRow(bottom);bars.setPadding(dp(12),0,dp(12),0);
            int first=score.barNumber(a.start),last=score.barNumber(a.end),count=score.barNumber(score.size()-1)+1;
            int limit=Math.min(count,wide?10:5),offset=Math.max(0,Math.min(count-limit,first-limit/3));
            for(int j=offset;j<offset+limit;j++){
                final int bar=j;Button b=key(bars,"第 "+(bar+1)+" 节",()->{score.selectBar(bar);a.selectBar();});
                if(j>=first&&j<=last)active(b,true);else outline(b);
            }
        }
        if(!wide&&!a.running&&!shortWindow){LinearLayout settings=addRow(bottom);speed(settings);voice(settings);loop(settings);key(settings,"全屏",()->a.fullscreen(true));}
        LinearLayout play=addRow(bottom);play.setPadding(dp(wide?14:4),0,dp(wide?14:4),0);
        if(a.running){
            if(wide)space(play);
            key(play,"重来",a::restart);if(a.mode==2)key(play,"跳过",a::skip);
            Button stop=key(play,"停止",a::stop);stop.setTextColor(Color.WHITE);stop.setBackground(shape(0xffb63d32));if(wide)space(play);return;
        }
        if(wide){speed(play);voice(play);if(shortWindow)key(play,"选段",a::chooseRange);space(play);}
        if(!wide&&shortWindow)speed(play);
        if(phrase)enable(key(play,"上一句",()->a.adjacent(-1)),a.start>0);
        else if(shortWindow&&wide)key(play,"快改",a::quickEdit);
        if(phrase)primary(key(play,"听一句",()->a.requestMic(3)));else outline(key(play,"示范",()->a.demo(false)));
        if(phrase)enable(key(play,"下一句",()->a.adjacent(1)),a.end<score.size()-1);
        Button follow=key(play,"跟练",()->a.requestMic(2));if(!phrase)primary(follow);
        if(wide){space(play);if(!phrase)key(play,"本小节",a::selectBar);key(play,"回首",()->score.select(a.hasRange()?a.start:0));loop(play);}
    }
    private void speed(LinearLayout row){key(row,a.bpm+" BPM",a::settings);}
    private void voice(LinearLayout row){key(row,a.violin?"小提琴":"钢琴",a::voice);}
    private void loop(LinearLayout row){active(key(row,"循环",()->{a.loop=!a.loop;render();}),a.loop);}
    private void editorDock(){
        LinearLayout l=addRow(bottom);
        if(a.writing){key(l,"撤销",()->a.edit("undo"));key(l,"重做",()->a.edit("redo"));key(l,"清空笔迹",()->a.edit("clearInk"));primary(key(l,"退出手写",a::handwriting));return;}
        key(l,"撤销",()->a.edit("undo"));key(l,"重做",()->a.edit("redo"));
        if(a.screen==PROOF){
            key(l,"上节",()->jumpBar(-1));key(l,"下节",()->jumpBar(1));primary(key(l,"确认本节",this::verify));
        }else{
            key(l,"手写",a::handwriting);key(l,"选段",a::chooseRange);key(l,"拍号调号",a::meter);
            if(shortWindow)key(l,a.fold?"展开":"收起",a::fold);
        }
        if(wide||a.screen!=PROOF){previous=key(l,"上一音",()->a.step(-1));primary(next=key(l,"下一音",()->a.step(1)));}
    }
    private void values(LinearLayout parent,String key,String[] values,int[] ids,int current){
        LinearLayout line=addRow(parent);
        for(int i=0;i<values.length;i++){
            final int value=ids[i];Button b=key(line,values[i],()->a.value(key,key.equals("finger")&&current==value?-1:value));active(b,value==current);
        }
    }
    private void inspector(LinearLayout parent,boolean quick){
        parent.removeAllViews();int[] n=score.selected();boolean rest=n[0]==0;
        if(!quick)parent.addView(caption("第 "+(score.barNumber(score.index())+1)+" 小节 · 第 "+(score.index()-score.barStart(score.index())+1)+" 音",13));
        LinearLayout l=addRow(parent);TextView note=caption(rest?"休止":TunerView.name(n[0]),quick?17:24);note.setTypeface(Typeface.DEFAULT_BOLD);note.setIncludeFontPadding(false);note.setPadding(dp(3),0,0,0);l.addView(note,dp(quick?62:75),-2);
        if(!rest){enable(key(l,"−",()->a.edit("down")),n[0]>1);enable(key(l,"+",()->a.edit("up")),n[0]<127);key(l,"试听",a::preview);}
        else key(l,"还原音符",()->a.edit("rest"));
        if(quick){enable(key(l,"撤销",()->a.edit("undo")),score.canUndo());primary(key(l,"完成",a::endQuick));}
        if(!rest){
            if(!quick&&wide)parent.addView(caption("弓向",14));
            values(parent,"bow",new String[]{"下弓","上弓","清除"},new int[]{1,-1,0},n[2]);
            if(!quick&&wide)parent.addView(caption("指法",14));
            values(parent,"finger",new String[]{"0","1","2","3","4"},new int[]{0,1,2,3,4},n[3]);
        }
        if(quick)return;
        if(!wide&&a.screen==PROOF){LinearLayout nav=addRow(parent);previous=key(nav,"上一音",()->a.step(-1));primary(next=key(nav,"下一音",()->a.step(1)));}
        parent.addView(caption("时值",14));values(parent,"ticks",new String[]{"十六分","八分","四分","二分","全音"},new int[]{3,6,12,24,48},n[1]);
        l=addRow(parent);key(l,"附点",()->a.edit("dot"));key(l,"三连音",()->a.edit("triplet"));active(key(l,"休止",()->a.edit("rest")),rest);
        parent.addView(caption("音符与演奏法",14));l=addRow(parent);key(l,"插入",()->a.edit("insert"));key(l,"删除",()->a.edit("delete"));active(key(l,"连下音",()->a.edit("slur")),n[4]!=0);
        l=addRow(parent);key(l,"批量弓法",a::batch);key(l,"选段连弓",a::connect);
        if(!rest){l=addRow(parent);key(l,"把位 · "+ScoreData.POSITIONS[n[5]],()->a.pickValue("position",ScoreData.POSITIONS));key(l,"弓段 · "+ScoreData.REGIONS[n[6]],()->a.pickValue("region",ScoreData.REGIONS));}
        if(!wide)key(addRow(parent),"放弃修改",a::leaveEdit);
    }
    void update(){
        if(title==null||a.id==null)return;
        int i=score.index(),bar=score.barNumber(i),count=score.barNumber(score.size()-1)+1;
        String range=a.hasRange()?"第 "+(score.barNumber(a.start)+1)+"–"+(score.barNumber(a.end)+1)+" 小节":"全曲";
        title.setText(a.screen==PHRASE?range+(wide?"   ·   "+a.rawTitle():""):a.rawTitle());
        subtitle.setText(a.running?(a.mode==2?"轮到你":"示范中"):a.screen==PHRASE?"先听，再模仿":a.editing()?"第 "+(bar+1)+" / "+count+" 小节":range+"    "+score.beats()+"/"+score.unit());
        if(a.screen==PROOF){
            if(checkedRevision!=score.generation()){checked.clear(bar);checkedRevision=score.generation();}
            score.focus(score.barStart(i),score.barEnd(i));locate();
            title.setText("第 "+(bar+1)+" / "+count+" 小节"+(wide?"    已核对 "+checked.cardinality()+" 节":""));
            subtitle.setText("原图 "+(proofPage+1)+" / "+a.files.count());
        }
        if(a.editing()&&!a.fold)inspector(properties,false);
        if(previous!=null){enable(previous,i>0);enable(next,i<score.size()-1);}
        bubble.setVisibility(a.quick?View.VISIBLE:View.GONE);
        if(a.quick){inspector(bubble,true);score.post(this::positionBubble);}
    }
    private void positionBubble(){
        if(!a.quick||root.getWidth()<1||score.size()==0)return;
        int width=Math.min(dp(314),root.getWidth()-dp(10)),height=dp(score.target()==0?58:154);
        int x=desk.getLeft()+score.getLeft()+Math.round(score.noteX()),y=desk.getTop()+score.getTop()+Math.round(score.noteY());
        int left=x-width/2,top=y-height-dp(88);
        if(top<dp(4))top=y+dp(52);
        if(top+height>root.getHeight()&&root.getWidth()>2*width+dp(64)){
            left=x<root.getWidth()/2?x+dp(30):x-dp(30)-width;top=y-height/2;
        }
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,height);
        p.leftMargin=Math.max(dp(4),Math.min(root.getWidth()-width-dp(4),left));
        p.topMargin=Math.max(dp(4),Math.min(root.getHeight()-height-dp(4),top));bubble.setLayoutParams(p);
    }
    void startProof(int page){checked.clear();checkedRevision=score.generation();manualPage=false;rangePage=page;proofPage=-1;}
    private void locate(){
        int i=score.index(),p=Math.max(0,rangePage);
        if(!manualPage&&score.photoAt(i)>=0&&score.photoAt(i)<a.files.count())p=score.photoAt(i);
        else if(!manualPage)for(int j=0;j<a.files.count();j++){
            int offset=a.files.firstNote(j);if(offset>=0&&i>=offset&&i<offset+a.files.noteCount(j)){p=j;break;}
        }
        if(p!=proofPage){proofPage=p;proof.load(a.files.source(p));}
        if(score.photoAt(i)>=0){
            if(score.photoAt(i)!=p){proof.locate(-1,-1,-1);return;}
            int l=i,r=i,first=score.barStart(i),last=score.barEnd(i);
            while(l>first&&score.photoAt(l-1)==p)l--;
            while(r<last&&score.photoAt(r+1)==p)r++;
            proof.locate(score.sourceAt(i),score.sourceAt(l),score.sourceAt(r));return;
        }
        int offset=a.files.firstNote(p),size=a.files.noteCount(p);
        if(offset<0||size==0||i<offset||size>0&&i>=offset+size||size<0&&a.files.count()>1)proof.locate(-1,-1,-1);
        else proof.locate(i-offset,Math.max(0,score.barStart(i)-offset),Math.min(size>0?size-1:Integer.MAX_VALUE,score.barEnd(i)-offset));
    }
    private void pages(){
        String[] list=new String[a.files.count()+1];list[0]="自动跟随";for(int i=1;i<list.length;i++)list[i]="原图第 "+i+" 页";
        new AlertDialog.Builder(a).setTitle("对照原图").setItems(list,(d,i)->{
            manualPage=i>0;if(i>0){rangePage=i-1;int first=score.firstOnPage(rangePage);if(first<0)first=a.files.firstNote(rangePage);if(first>=0)score.select(first);}update();
        }).show();
    }
    private void jumpBar(int dir){int i=dir<0?score.barStart(score.index())-1:score.barEnd(score.index())+1;if(i>=0&&i<score.size()){score.select(i);update();}}
    private void verify(){
        int current=score.barNumber(score.index()),count=score.barNumber(score.size()-1)+1;checked.set(current);
        int b=checked.nextClearBit(current+1);if(b>=count)b=checked.nextClearBit(0);
        if(b>=count){a.finishEdit(true,PRACTICE);a.hint("已核对全部小节");return;}
        score.selectBar(b);update();
    }
}
