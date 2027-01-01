package org.violinmate;

import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import static org.violinmate.Lang.tr;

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
    private final boolean wide,shortWindow,compact;
    final ProofView proof;
    private TextView title,subtitle;
    private Button previous,next,header;
    private int proofPage=-1,rangePage=-1;
    private boolean manualPage,hasPageAnchors;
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
        // Allow a line break between words, never in the middle of a short tab label.
        b.setMinHeight(0);b.setMinimumHeight(0);b.setMaxLines(name.contains(" ")?2:1);
        b.setHorizontallyScrolling(false);b.setTextSize(15);
        b.setAutoSizeTextTypeUniformWithConfiguration(compact?10:11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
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
        wide=w>=700;shortWindow=h<=520;compact=w<390;
        proof=new ProofView(a);desk.addView(proof,0);proof.setVisibility(View.GONE);
        top=column();bottom=column();top.setBackgroundColor(Color.WHITE);bottom.setBackgroundColor(Color.WHITE);
        top.setElevation(dp(2));bottom.setElevation(dp(3));
        root.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));root.addView(bottom,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        properties=column();properties.setPadding(dp(10),dp(6),dp(10),dp(14));panel=a.scroll(properties);panel.setBackgroundColor(PALE);root.addView(panel);
        bubble=column();GradientDrawable edge=shape(Color.WHITE);edge.setStroke(dp(1),0xffa6c7bd);bubble.setBackground(edge);bubble.setPadding(dp(6),dp(5),dp(6),dp(5));bubble.setElevation(dp(12));bubble.setVisibility(View.GONE);root.addView(bubble);
        exit=new Button(a);exit.setAllCaps(false);exit.setText(tr("退出全屏","Exit full screen"));exit.setTextSize(14);exit.setTextColor(TEAL);exit.setBackground(shape(0xeef1f6f4));exit.setOnClickListener(v->a.fullscreen(false));
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(dp(128),dp(44),Gravity.RIGHT|Gravity.TOP);ep.setMargins(0,dp(4),dp(5),0);root.addView(exit,ep);
        score.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(a.quick)positionBubble();});
        score.setOnScrollChangeListener((v,x,y,ox,oy)->{if(a.quick)positionBubble();});
    }
    void render(){
        top.removeAllViews();bottom.removeAllViews();boolean edit=a.editing(),proofing=a.screen==PROOF;
        top.setVisibility(a.full?View.GONE:View.VISIBLE);bottom.setVisibility(a.full?View.GONE:View.VISIBLE);exit.setVisibility(a.full?View.VISIBLE:View.GONE);
        LinearLayout nav=addRow(top);nav.setPadding(dp(wide?12:2),0,dp(wide?12:2),0);
        fixed(nav,tr("曲库","Library"),wide?68:50,a::catalog);
        if(wide){
            if(a.getResources().getConfiguration().screenWidthDp>=780)nav.addView(caption(tr("琴伴","ViolinMate"),16));
            space(nav);
        }
        LinearLayout tabs=line();tabs.setBackground(shape(PALE));nav.addView(tabs,wide?new LinearLayout.LayoutParams(dp(318),-1):flex());
        String[] titles={tr("练习",compact?"Play":"Practice"),tr("听一句","Listen"),tr("编谱","Edit"),tr("校对",compact?"Check":"Review")};
        for(int i=0;i<titles.length;i++){
            final int t=i;Button b=key(tabs,titles[i],()->a.navigate(t));b.setSelected(i==a.screen);
            b.setTextColor(i==a.screen?TEAL:0xff536962);b.setBackground(shape(i==a.screen?Color.WHITE:PALE));
            if(i==a.screen){b.setTypeface(Typeface.DEFAULT_BOLD);b.setElevation(dp(2));}
        }
        if(wide)space(nav);
        if(edit){if(wide)fixed(nav,tr("取消","Cancel"),54,a::leaveEdit);primary(fixed(nav,tr("完成","Done"),wide?72:46,()->a.finishEdit(true,PRACTICE)));}
        else{
            fixed(nav,tr("调音",compact?"Tune":"Tuner"),wide?62:42,()->a.requestMic(1));
            if(wide)fixed(nav,tr("全屏","Full screen"),80,()->a.fullscreen(true));
            fixed(nav,tr("更多","More"),wide?54:41,a::more);
        }
        boolean info=!wide||!shortWindow||proofing||a.band.ready()||a.take.available();
        LinearLayout line=info?addRow(top):null;title=caption("",wide?19:16);title.setTypeface(Typeface.DEFAULT_BOLD);subtitle=caption("",13);subtitle.setTextColor(0xff526d69);
        if(info){
            line.setPadding(dp(wide?14:4),0,dp(wide?14:4),0);line.addView(title,flex());if(wide)line.addView(subtitle);
            if(proofing){outline(fixed(line,tr("原图","Source"),53,this::pages));fixed(line,tr("复位","Reset"),47,proof::resetZoom);}
            if(edit)outline(fixed(line,a.fold?tr("展开属性","Show tools"):tr("收起属性","Hide tools"),75,a::fold));
            else if(!a.running){
                if(a.screen==PRACTICE&&a.take.available())outline(fixed(line,tr("回放","Replay"),wide?70:50,a.take::show));
                if(a.band.active()){
                    outline(fixed(line,a.band.displayName()+" ▾",wide?126:88,a.band::cycle));
                }else if(a.screen==PRACTICE&&!a.band.keys())active(fixed(line,tr("快改","Quick"),54,a::quickEdit),true);
                outline(fixed(line,a.hasRange()?tr("改选段","Range"):tr("选段","Select"),wide?72:54,a::chooseRange));
                if(a.band.active())active(fixed(line,tr("返回单练","Solo"),wide?92:62,a.band::toggle),true);
            }
        }
        previous=next=header=null;
        if(edit)editorDock();else if(a.band.active()&&!a.running)duetDock();else practiceDock();
        int topSpace=a.full?0:(info?96:48),bottomSpace=a.full?0:48*bottom.getChildCount();
        int side=edit&&!a.fold&&wide?Math.min(308,a.getResources().getConfiguration().screenWidthDp/3):0;
        int below=edit&&!a.fold&&!wide?Math.min(248,a.getResources().getConfiguration().screenHeightDp/3):0;
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,-1);p.setMargins(0,dp(topSpace),dp(side),dp(bottomSpace+below));desk.setLayoutParams(p);
        panel.setVisibility(side+below==0?View.GONE:View.VISIBLE);
        FrameLayout.LayoutParams panelParams=new FrameLayout.LayoutParams(wide?dp(side):-1,wide?-1:dp(below),wide?Gravity.RIGHT:Gravity.BOTTOM);
        panelParams.setMargins(0,wide?dp(topSpace):0,0,dp(bottomSpace));panel.setLayoutParams(panelParams);
        boolean horizontal=proofing?shortWindow:a.original.getVisibility()==View.VISIBLE&&wide;
        desk.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        for(View v:new View[]{proof,a.original,score,a.band.sheet})v.setLayoutParams(new LinearLayout.LayoutParams(horizontal?0:-1,horizontal?-1:0,1));
        proof.setVisibility(proofing?View.VISIBLE:View.GONE);score.setBackgroundColor(Color.WHITE);
        if(!proofing&&proofPage>=0){proof.release();proofPage=-1;}
        a.band.render();
        a.status.setTranslationY(-dp(bottomSpace+4));update();
    }
    private void practiceDock(){
        boolean phrase=a.screen==PHRASE;
        if(phrase&&!shortWindow&&!a.running){
            LinearLayout bars=addRow(bottom);bars.setPadding(dp(12),0,dp(12),0);
            int first=score.barNumber(a.start),last=score.barNumber(a.end),count=score.barNumber(score.size()-1)+1;
            int limit=Math.min(count,wide?10:5),offset=Math.max(0,Math.min(count-limit,first-limit/3));
            for(int j=offset;j<offset+limit;j++){
                final int bar=j;Button b=key(bars,tr("第 "+(bar+1)+" 节","Bar "+(bar+1)),()->{score.selectBar(bar);a.selectBar();});
                if(j>=first&&j<=last)active(b,true);else outline(b);
            }
        }
        boolean narrow=!wide||a.getResources().getConfiguration().screenWidthDp<940;
        if(narrow&&!a.running&&!shortWindow){
            LinearLayout settings=addRow(bottom);speed(settings);beat(settings);voice(settings);loop(settings);
            if(!phrase&&!a.band.keys())record(settings);
            if(!wide)key(settings,tr("全屏","Full screen"),()->a.fullscreen(true));
        }
        LinearLayout play=addRow(bottom);play.setPadding(dp(wide?14:4),0,dp(wide?14:4),0);
        if(a.running){
            if(a.mode!=2&&!a.metroOnly())beat(play);
            if(a.recordPass){TextView rec=caption(tr("● 录音","● REC"),13);rec.setTextColor(0xffb63d32);play.addView(rec);}
            if(wide)space(play);
            if(!a.recordPass)key(play,tr("重来","Restart"),a::restart);
            if(a.mode==2)key(play,tr("跳过","Skip"),a::skip);
            Button stop=key(play,tr("停止","Stop"),a::stopByUser);stop.setTag("stopPractice");stop.setTextColor(Color.WHITE);stop.setBackground(shape(0xffb63d32));if(wide)space(play);return;
        }
        if(!narrow||shortWindow){
            speed(play);beat(play);if(wide||a.band.ready())voice(play);
            if(shortWindow&&wide&&!a.band.ready()&&!a.take.available())key(play,tr("选段","Select"),a::chooseRange);
            if(!phrase&&!a.band.keys())record(play);
        }
        if(phrase)enable(key(play,tr("上一句",wide?"Prev phrase":"Prev"),()->a.adjacent(-1)),a.start>0);
        else if(shortWindow&&wide&&!a.band.ready())key(play,tr("快改","Quick"),a::quickEdit);
        if(phrase)primary(key(play,tr("听一句","Listen"),()->a.requestMic(3)));else outline(key(play,tr("示范","Demo"),()->a.demo(false)));
        if(phrase)enable(key(play,tr("下一句",wide?"Next phrase":"Next"),()->a.adjacent(1)),a.end<score.size()-1);
        if(!a.band.keys()){
            Button follow=key(play,tr("跟练","Play along"),()->a.requestMic(2));follow.setTag("follow");if(!phrase)primary(follow);
        }
        if(a.band.ready()){
            Button duet=key(play,tr("合练","Duet"),a.band::toggle);duet.setTag("duet");active(duet,true);
        }else if(!a.band.problem.isEmpty()&&a.screen==PRACTICE){
            key(play,tr("检查伴奏","Check part"),()->a.message(tr("暂不能合练","Duet unavailable"),a.band.problem));
        }
        if((wide||a.band.ready())&&!phrase)key(play,tr("本小节","This bar"),a::selectBar);
        if(wide||a.band.ready())key(play,tr("回首","To start"),a::toStart);
        if(!narrow||shortWindow)loop(play);
    }
    private void record(LinearLayout row){
        Button toggle=key(row,tr("录音","Record"),a::arm);toggle.setTag("record");active(toggle,a.record);
        toggle.setContentDescription(a.record?tr("本次录音已开启","Recording armed"):tr("本次录音已关闭","Recording off"));
    }
    private void beat(LinearLayout row){
        Button b=key(row,"",a::toggleClick);b.setTag("beatSound");
        Runnable label=()->{b.setText(a.click?tr("节拍声开","Click on"):tr("节拍声关","Click off"));active(b,a.click);};
        label.run();b.setOnClickListener(v->{a.toggleClick();label.run();});
    }
    private void duetDock(){
        Ensemble band=a.band;
        boolean stacked=a.getResources().getConfiguration().screenWidthDp<1050;
        LinearLayout tools=addRow(bottom);tools.setPadding(dp(4),0,dp(4),0);
        fixed(tools,"−",40,()->a.adjustTempo(-1));
        Button tempo=key(tools,a.bpm+" BPM",a::settings);tempo.setTag("duetTempo");
        fixed(tools,"+",40,()->a.adjustTempo(1));beat(tools);
        Button role=key(tools,(wide?(band.piano?tr("我弹钢琴","I play piano"):tr("我拉小提琴","I play violin")):band.instrument(band.piano))+" ⇄",band::swap);
        active(role,true);role.setTag("swapRole");
        if(wide)tools.addView(caption(band.instrument(!band.piano)+tr("伴奏"," backing"),13));
        SeekBar volume=new SeekBar(a);volume.setTag("backingVolume");volume.setMax(100);volume.setProgress(band.volume);
        volume.setContentDescription(tr("伴奏音量","Backing volume"));tools.addView(volume,new LinearLayout.LayoutParams(0,dp(46),wide?1.65f:1.1f));
        TextView percent=caption(band.volume+"%",13);if(wide)tools.addView(percent);
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int n,boolean user){percent.setText(n+"%");if(user)band.volume(n);}
            public void onStartTrackingTouch(SeekBar v){}public void onStopTrackingTouch(SeekBar v){}
        });
        LinearLayout play=stacked?addRow(bottom):tools;
        outline(key(play,tr("听合奏","Hear both"),()->a.duet(true)));
        Button begin=key(play,tr("开始合练","Start duet"),()->a.duet(false));primary(begin);begin.setTag("startDuet");
        ((LinearLayout.LayoutParams)begin.getLayoutParams()).weight=1.5f;
        record(play);key(play,tr("本小节","This bar"),a::selectBar);key(play,tr("回首","To start"),a::toStart);loop(play);
    }
    void liveStatus(String value){
        String text=value;
        if(wide&&subtitle.getParent()!=null){subtitle.setTextColor(TEAL);subtitle.setText(text);}
        else if(title.getParent()!=null)title.setText(text);
        else a.hint(text);
    }
    private void speed(LinearLayout row){key(row,a.bpm+" BPM",a::settings);}
    private void voice(LinearLayout row){key(row,a.band.ready()?a.band.instrument(a.band.piano)+" ⇄":a.violin?tr("小提琴","Violin"):tr("钢琴","Piano"),a::voice);}
    private void loop(LinearLayout row){active(key(row,tr("循环","Loop"),()->{a.loop=!a.loop;render();}),a.loop);}
    private void editorDock(){
        LinearLayout l=addRow(bottom);
        if(a.writing){key(l,tr("撤销","Undo"),()->a.edit("undo"));key(l,tr("重做","Redo"),()->a.edit("redo"));key(l,tr("清空笔迹","Clear ink"),()->a.edit("clearInk"));primary(key(l,tr("退出手写","Exit ink"),a::handwriting));return;}
        key(l,tr("撤销","Undo"),()->a.edit("undo"));key(l,tr("重做","Redo"),()->a.edit("redo"));
        header=key(l,HeaderDialog.label(score),()->HeaderDialog.show(a,score,checked::clear));
        header.setMaxLines(2);header.setIncludeFontPadding(false);header.setPadding(dp(1),0,dp(1),0);
        header.setTag("scoreHeader");outline(header);header.setTextColor(TEAL);
        if(a.screen==PROOF){
            key(l,tr("上节","Prev bar"),()->jumpBar(-1));key(l,tr("下节","Next bar"),()->jumpBar(1));primary(key(l,tr("确认本节","Confirm"),this::verify));
        }else{
            key(l,tr("手写","Ink"),a::handwriting);key(l,tr("选段","Select"),a::chooseRange);
            if(shortWindow&&wide)key(l,a.fold?tr("展开","Show"):tr("收起","Hide"),a::fold);
        }
        if(wide||a.screen!=PROOF){previous=key(l,tr("上一音",wide?"Prev note":"Prev"),()->a.step(-1));primary(next=key(l,tr("下一音",wide?"Next note":"Next"),()->a.step(1)));}
    }
    private void values(LinearLayout parent,String key,String[] values,int[] ids,int current){
        LinearLayout line=addRow(parent);
        for(int i=0;i<values.length;i++){
            final int value=ids[i];Button b=key(line,values[i],()->a.value(key,key.equals("finger")&&current==value?-1:value));active(b,value==current);
        }
    }
    private void inspector(LinearLayout parent,boolean quick){
        parent.removeAllViews();int[] n=score.selected();boolean rest=n[0]==0;
        if(!quick)parent.addView(caption(Main.noteLabel(score.barNumber(score.index())+1,score.index()-score.barStart(score.index())+1),13));
        LinearLayout l=addRow(parent);TextView note=caption(rest?tr("休止","Rest"):TunerView.name(n[0]),quick?17:24);note.setTypeface(Typeface.DEFAULT_BOLD);note.setIncludeFontPadding(false);note.setPadding(dp(3),0,0,0);l.addView(note,dp(quick?62:75),-2);
        if(!rest){enable(key(l,"−",()->a.edit("down")),n[0]>1);enable(key(l,"+",()->a.edit("up")),n[0]<127);key(l,tr("试听","Play"),a::preview);}
        else key(l,tr("还原音符","Restore note"),()->a.edit("rest"));
        if(quick){enable(key(l,tr("撤销","Undo"),()->a.edit("undo")),score.canUndo());primary(key(l,tr("完成","Done"),a::endQuick));}
        if(!rest){
            if(!quick&&wide)parent.addView(caption(tr("弓向","Bow direction"),14));
            values(parent,"bow",new String[]{tr("下弓","Down bow"),tr("上弓","Up bow"),tr("清除","Clear")},new int[]{1,-1,0},n[2]);
            if(!quick&&wide)parent.addView(caption(tr("指法","Fingering"),14));
            values(parent,"finger",new String[]{"0","1","2","3","4"},new int[]{0,1,2,3,4},n[3]);
        }
        if(quick)return;
        if(!wide&&a.screen==PROOF){LinearLayout nav=addRow(parent);previous=key(nav,tr("上一音","Prev note"),()->a.step(-1));primary(next=key(nav,tr("下一音","Next note"),()->a.step(1)));}
        parent.addView(caption(tr("时值","Duration"),14));values(parent,"ticks",new String[]{tr("十六分","1/16"),tr("八分","1/8"),tr("四分","1/4"),tr("二分","1/2"),tr("全音","1/1")},new int[]{3,6,12,24,48},n[1]);
        l=addRow(parent);key(l,tr("附点","Dot"),()->a.edit("dot"));key(l,tr("三连音","Triplet"),()->a.edit("triplet"));active(key(l,tr("休止","Rest"),()->a.edit("rest")),rest);
        parent.addView(caption(tr("音符与演奏法","Notes & technique"),14));l=addRow(parent);key(l,tr("插入","Insert"),()->a.edit("insert"));key(l,tr("删除","Delete"),()->a.edit("delete"));active(key(l,tr("连下音","Slur next"),()->a.edit("slur")),n[4]!=0);
        l=addRow(parent);key(l,tr("批量弓法","Set bowing"),a::batch);key(l,tr("选段连弓","Slur range"),a::connect);
        active(enable(key(l,tr("延音线","Tie next"),()->a.edit("tie")),score.canTie()),score.tied(score.index()));
        if(!rest){l=addRow(parent);key(l,tr("把位","Position")+attribute(ScoreData.POSITIONS[n[5]]),()->a.pickValue("position",ScoreData.POSITIONS));key(l,tr("弓段","Bow")+attribute(ScoreData.REGIONS[n[6]]),()->a.pickValue("region",ScoreData.REGIONS));}
        if(!wide)key(addRow(parent),tr("放弃修改","Discard changes"),a::leaveEdit);
    }
    private String attribute(String raw){return raw.isEmpty()?"":" · "+Lang.title(raw);}
    void update(){
        if(title==null||a.id==null)return;
        int i=score.index(),bar=score.barNumber(i),count=score.barNumber(score.size()-1)+1;
        String range=tr("全曲","Whole score");
        if(a.hasRange()){
            int start=score.barNumber(a.start)+1,end=score.barNumber(a.end)+1;
            range=start==end?Main.barLabel(start):tr("第 "+start+"–"+end+" 小节","Bars "+start+"–"+end);
        }
        String progress=tr("第 "+(bar+1)+" / "+count+" 小节","Bar "+(bar+1)+" of "+count);
        title.setText(a.screen==PHRASE?range+(wide?"   ·   "+a.displayTitle():""):a.displayTitle());
        subtitle.setText(a.running?(a.mode==2?tr("轮到你","Your turn"):tr("示范中","Playing")):a.screen==PHRASE?tr("先听，再模仿","Listen, then repeat"):a.editing()?progress:range+"    "+score.beats()+"/"+score.unit());
        if(a.screen==PROOF){
            if(checkedRevision!=score.generation()){checked.clear(bar);checkedRevision=score.generation();}
            score.focus(score.barStart(i),score.barEnd(i));showReference();
            int pages=a.files.count();
            String where=tr("第 "+(proofPage+1)+"/"+pages+" 页","p. "+(proofPage+1)+"/"+pages);
            title.setText(wide?progress+tr("    已核对 "+checked.cardinality()+" 节","    Checked: "+checked.cardinality()):
                    pages>1?where+" · "+(bar+1)+"/"+count:progress);
            subtitle.setText(tr("原图 ","Source ")+(proofPage+1)+" / "+pages);
        }
        if(header!=null){
            String label=HeaderDialog.label(score);
            header.setText(label);header.setContentDescription(tr("修正谱头、小节线和符梁 · ","Edit meter, key, barlines and beams · ")+label);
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
    void startProof(int page){
        checked.clear();checkedRevision=score.generation();
        int count=a.files.count();
        rangePage=ScoreData.bound(page,0,count-1);proofPage=-1;
        // New reference images have no relationship to individual notes. Only
        // offer page following for old scores with saved page anchors/ranges.
        hasPageAnchors=false;
        for(int i=0;i<score.size()&&!hasPageAnchors;i++)hasPageAnchors=score.photoAt(i)>=0&&score.photoAt(i)<count;
        for(int p=0;p<count&&!hasPageAnchors;p++)hasPageAnchors=a.files.firstNote(p)>=0&&a.files.noteCount(p)>0;
        manualPage=!hasPageAnchors||rangePage>0;
    }
    void saveReview(Bundle state){
        state.putInt("reviewPage",proofPage);
        state.putBoolean("reviewManual",manualPage);
        state.putLongArray("reviewChecked",checked.toLongArray());
    }
    void restoreReview(Bundle state){
        manualPage=!hasPageAnchors||state.getBoolean("reviewManual");
        long[] marks=state.getLongArray("reviewChecked");
        if(marks!=null)checked.or(BitSet.valueOf(marks));
    }
    private void showReference(){
        int count=a.files.count();if(count==0)return;
        if(!manualPage){
            int i=score.index(),p=score.photoAt(i);
            if(p>=0&&p<count)rangePage=p;
            else for(int j=0;j<count;j++){
                int offset=a.files.firstNote(j);
                if(offset>=0&&i>=offset&&i-offset<a.files.noteCount(j)){rangePage=j;break;}
            }
        }
        rangePage=ScoreData.bound(rangePage,0,count-1);
        if(rangePage!=proofPage){proofPage=rangePage;proof.load(a.files.source(proofPage));}
        proof.setContentDescription(tr("原图第 "+(proofPage+1)+" 页，双指缩放，单指拖动",
                "Source page "+(proofPage+1)+". Pinch to zoom, drag to pan."));
    }
    private void pages(){
        int offset=hasPageAnchors?1:0;
        String[] list=new String[a.files.count()+offset];
        if(hasPageAnchors)list[0]=tr("自动跟随","Follow score");
        for(int i=0;i<a.files.count();i++)list[i+offset]=tr("原图第 "+(i+1)+" 页","Source page "+(i+1));
        new AlertDialog.Builder(a).setTitle(tr("对照原图","Source images"))
            .setSingleChoiceItems(list,manualPage?proofPage+offset:0,(d,i)->{
                manualPage=i>=offset;
                // Browsing reference images never changes the selected bar.
                if(manualPage)rangePage=i-offset;
                d.dismiss();update();
            }).show();
    }
    private void jumpBar(int dir){int i=dir<0?score.barStart(score.index())-1:score.barEnd(score.index())+1;if(i>=0&&i<score.size()){score.select(i);update();}}
    private void verify(){
        int current=score.barNumber(score.index()),count=score.barNumber(score.size()-1)+1;checked.set(current);
        int b=checked.nextClearBit(current+1);if(b>=count)b=checked.nextClearBit(0);
        if(b>=count){a.finishEdit(true,PRACTICE);a.hint(tr("已核对全部小节","All bars checked"));return;}
        score.selectBar(b);update();
    }
}
