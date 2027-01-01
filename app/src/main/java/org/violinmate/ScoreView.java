package org.violinmate;

import static org.violinmate.Lang.tr;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import org.violinmate.ScoreData.Note;
import org.violinmate.ScoreData.Stroke;

/** Single-voice treble score. All APIs, including PDF export, use the UI thread. */
public class ScoreView extends View {
    private final SharedPreferences prefs,drafts;
    private Change original;
    private boolean modified;
    private final ArrayDeque<Change> future=new ArrayDeque<>();
    private int focusFirst=-1,focusLast=-1;
    public Runnable longNote;
    java.util.function.IntConsumer countListener;
    void countIn(int beatsRemaining){if(countListener!=null)countListener.accept(beatsRemaining);}
    // UI thread only. Do not retain mutable notes in a player or a renderer.
    ScoreData data(){return score;}
    void linkPart(int part){
        if(inSession()||hasDraft()||key==null)throw new IllegalStateException();
        score.duetPart=part;prefs.edit().putString(key,score.encode()).apply();
    }
    private final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper());
    private int holdIndex=-1;
    private boolean held;

    private final ArrayDeque<Change> history=new ArrayDeque<>();
    private final float density;
    private int spacingMode;
    static final int AUTO=0,ROOMY=1,COMPACT=2,DENSE=3;
    private final int slop;
    private final ScorePage page=new ScorePage();
    private ScoreData score=new ScoreData();
    private String key;
    private int cursor, generation, a=-1,b=-1;
    private int startScroll;
    private int canvasTop,overlayTop,overlayBottom;
    Runnable blankTap,afterPitch;
    private boolean pitchEnabled=true;
    private int candidate=-1;
    private float dragY;
    private final android.graphics.Paint bubble=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private boolean preserveViewport;
    private int oldOrigin;
    void overlay(int top,int bottom){
        if(overlayTop==top && overlayBottom==bottom)return;
        overlayTop=top;overlayBottom=bottom;
        if(!preserveViewport)oldOrigin=canvasTop;
        preserveViewport=true;requestLayout();
    }
    public void allowPitch(boolean enabled){pitchEnabled=enabled;if(!enabled)cancelPitch();}
    private float scale,downX,downY;
    private boolean dragging,follow=true,write,twoFinger;
    private Stroke pen;

    private final class Change {
        final int index,start,end;
        final String data;
        Change(){ index=cursor;start=a;end=b;data=score.encode(); }
        Change(JSONObject o) throws JSONException {
            index=o.getInt("index");start=o.getInt("a");end=o.getInt("b");data=o.getString("score");
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("index",index).put("a",start).put("b",end).put("score",data);
        }
        void apply() throws JSONException {
            score=ScoreData.decode(data);cursor=score.clamp(index);
            range(start,end);
        }
    }
    public boolean inSession(){return original!=null;}
    public boolean dirty(){return modified;}
    public boolean canUndo(){return !history.isEmpty();}
    public boolean canRedo(){return !future.isEmpty();}

    // Never store draft keys in the library's score namespace. Only resume against
    // the same base, so a replacement/import cannot silently inherit stale edits.
    private JSONObject draft(String base){
        if(key==null)return null;
        String raw=drafts.getString(key,null);
        if(raw!=null)try {
            JSONObject d=new JSONObject(raw);
            if(base.equals(d.getJSONObject("base").getString("score")))return d;
        } catch(JSONException ignored) { }
        return null;
    }
    public boolean hasDraft(){return inSession()?modified:draft(score.encode())!=null;}
    public void beginSession(){
        if(inSession())return;
        history.clear();future.clear();original=new Change();modified=false;
        JSONObject d=draft(original.data);
        if(d==null)return;
        try {
            Change base=new Change(d.getJSONObject("base")),current=new Change(d.getJSONObject("current"));
            restoreStack(history,d.getJSONArray("undo"));restoreStack(future,d.getJSONArray("redo"));
            current.apply();original=base;modified=!current.data.equals(base.data);
            if(modified&&history.isEmpty())history.add(base);
            changed(false);
        } catch(JSONException ignored){history.clear();future.clear();}
    }
    private void restoreStack(ArrayDeque<Change> stack,JSONArray list)throws JSONException{
        for(int i=0;i<list.length();i++)stack.addFirst(new Change(list.getJSONObject(i)));
    }
    // Limit additional rotation history for long scores/ink. Current and original
    // are always kept; even a large recovered draft can be reverted in one step.
    private JSONArray stackJson(ArrayDeque<Change> stack)throws JSONException{
        int remaining=65536;
        JSONArray result=new JSONArray();
        java.util.Iterator<Change> it=stack.descendingIterator();
        while(it.hasNext()){
            Change c=it.next();remaining-=c.data.length();if(remaining<0)break;
            result.put(c.json());
        }
        return result;
    }
    private void storeDraft(){
        Change now=new Change();modified=!original.data.equals(now.data);
        if(key==null)return;
        try {
            JSONObject d=new JSONObject().put("base",original.json()).put("current",now.json())
                    .put("undo",stackJson(history)).put("redo",stackJson(future));
            drafts.edit().putString(key,d.toString()).apply();
        } catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    public void endSession(boolean save){
        if(!inSession())return;
        pen=null;cancelPitch();
        if(!save)try { original.apply(); } catch(JSONException impossible){throw new IllegalStateException(impossible);}
        if(save&&modified&&key!=null)prefs.edit().putString(key,score.encode()).apply();
        if(key!=null)drafts.edit().remove(key).apply();
        original=null;modified=false;history.clear();future.clear();
        if(!save)changed(false);
    }

    public ScoreView(Context context) {
        super(context);
        density=scale=getResources().getDisplayMetrics().density;
        spacingMode=ScoreData.bound(context.getSharedPreferences("display",0).getInt("scoreSpacing",AUTO),AUTO,DENSE);
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        prefs=context.getSharedPreferences("violin_score_v1",Context.MODE_PRIVATE);
        drafts=context.getSharedPreferences("violin_score_drafts_v1",Context.MODE_PRIVATE);
        score.prepare();
        setBackgroundColor(0xfffffdf7);
        setClickable(true);
        describe();
    }
    private void resetForLoad(String id){
        key=id;original=null;modified=false;focus(-1,-1);
        history.clear();future.clear();
        a=b=-1;
        cursor=0;
    }
    public void load(String id,int[] midi) {
        resetForLoad(id);
        String saved=id==null?null:prefs.getString(id,null);
        ScoreData loaded=null;
        if(saved!=null)try { loaded=ScoreData.decode(saved); } catch(JSONException ignored) { }
        score=loaded==null?new ScoreData():loaded;
        if(loaded==null && midi!=null)for(int pitch:midi)score.notes.add(new Note(pitch));
        // Leave malformed or newer stored versions untouched until the first explicit edit.
        changed(saved==null || (loaded!=null && saved.trim().startsWith("[")));
    }
    public void replace(int[][] data,int beats,int unit,int fifths) {
        replace(data,beats,unit,fifths,null);
    }
    void replace(MusicXml.Song song){replace(song.notes,song.beats,song.unit,song.fifths,song);}
    String snapshot(){return score.encode();}
    void writeXml(OutputStream out,String title)throws IOException{score.writeXml(out,title,"","",0,false);}
    private void replace(int[][] data,int beats,int unit,int fifths,MusicXml.Song song){
        Change before=new Change();score=new ScoreData();score.meter(beats,unit,fifths);
        if(song!=null){score.movement=song.movement;score.tempoText=song.tempoText;score.sourceTempo=song.tempo;}
        if(data!=null)for(int i=0;i<data.length;i++)if(data[i]!=null&&data[i].length>0){
            Note n=new Note(data[i]);
            if(song!=null){
                if(song.boundaries!=null)n.boundary=song.boundaries[i];
                if(song.joins!=null)n.join=song.joins[i];
                if(song.ties!=null)n.tie=song.ties[i];
            }
            score.notes.add(n);
        }
        cursor=0;a=b=-1;commit(before);
    }
    public void append(int[] midi) {
        if(midi==null || midi.length==0)return;
        Change before=new Change();
        cursor=size();
        for(int pitch:midi)score.notes.add(new Note(pitch));
        commit(before);
    }
    void anchorPhotos(int start,int page,java.util.List<Integer> lengths){
        for(int count:lengths){
            for(int j=0;j<count && start<size();j++){
                Note n=score.notes.get(start++);n.photo=page;n.source=j;
            }
            page++;
        }
        changed(true);
    }
    int photoAt(int i){return score.notes.get(score.clamp(i)).photo;}
    int sourceAt(int i){return score.notes.get(score.clamp(i)).source;}
    int firstOnPage(int page){for(int i=0;i<size();i++)if(photoAt(i)==page)return i;return -1;}
    private void commit(Change before) {
        if(before.data.equals(score.encode())){changed(false);return;}
        future.clear();
        if(history.size()==40)history.removeFirst();
        history.addLast(before);
        changed(true);
    }
    private void changed(boolean persist) {
        pen=null;cancelPitch();
        generation++;
        score.prepare();
        if(persist && inSession())storeDraft();
        else if(persist && key!=null)prefs.edit().putString(key,score.encode()).apply();
        follow=true;
        describe(); requestLayout(); invalidate();
    }
    int generation() { return generation; }
    public int beats() { return score.beats; }
    public int unit() { return score.unit; }
    public int fifths() { return score.fifths; }
    public int size() { return score.notes.size(); }
    public int index() { return cursor; }
    public int target() { return score.notes.get(cursor).pitch; }
    int firstSound(int index,int last) {
        while(index<=last && index<size() && score.notes.get(index).pitch==0)index++;
        return index;
    }
    public int barNumber(int i){return score.notes.get(score.clamp(i)).bar;}
    public void selectBar(int zeroBasedBar){
        for(int i=0;i<size();i++)if(barNumber(i)==zeroBasedBar){select(i);return;}
    }
    public void focus(int first,int last){
        focusFirst=first;focusLast=last;
        page.focus(first,last);follow=true;requestLayout();invalidate();
    }
    public int[] selected(){return score.notes.get(cursor).row();}
    public void setValue(String key,int value){
        if(key==null)return;
        Note n=score.notes.get(cursor);
        if(n.pitch==0&&!"ticks".equals(key)&&!"pitch".equals(key))return;
        Change before=new Change();
        switch(key){
            case "pitch":
                if(value<0||value>127||n.pitch==value)return;
                if(value==0){edit("rest");return;}
                n.pitch=value;break;
            case "finger":n.finger=ScoreData.bound(value,-1,4);break;
            case "bow":n.bow=ScoreData.bound(value,-1,1);break;
            case "position":n.position=ScoreData.bound(value,0,ScoreData.POSITIONS.length-1);break;
            case "region":n.region=ScoreData.bound(value,0,ScoreData.REGIONS.length-1);break;
            case "ticks":if(value<=0||value>48)return;n.ticks=value;break;
            default:return;
        }
        commit(before);
    }
    /** Inclusive note indices, not bar numbers. Down-bow = 1, up-bow = -1. */
    public void autoBow(int start,int end,int dir){
        if(start<0||end<start||end>=size())return;
        Change before=new Change();
        for(int i=start;i<=end;i++){
            Note n=score.notes.get(i);
            if(n.pitch==0||(i>0&&(score.notes.get(i-1).slur||score.notes.get(i-1).tie)))n.bow=0;
            else {n.bow=Integer.signum(dir);dir=-dir;}
        }
        commit(before);
    }
    public int barStart(int index) {
        int i=score.clamp(index),bar=score.notes.get(i).bar;
        while(i>0 && score.notes.get(i-1).bar==bar)i--;
        return i;
    }
    public int barEnd(int index) {
        int i=score.clamp(index),bar=score.notes.get(i).bar;
        while(i<score.last() && score.notes.get(i+1).bar==bar)i++;
        return i;
    }
    public void meter(int beats,int unit,int fifths) {
        meter(beats,unit,fifths,false,false);
    }
    boolean canBeam(){
        return score.playablePair(cursor)&&Rhythm.shortNote(score.notes.get(cursor).ticks)
                &&Rhythm.shortNote(score.notes.get(cursor+1).ticks)&&barNumber(cursor)==barNumber(cursor+1);
    }
    void meter(int beats,int unit,int fifths,boolean repitch,boolean rebar){
        meter(beats,unit,fifths,repitch,rebar,99,99);
    }
    void meter(int beats,int unit,int fifths,boolean repitch,boolean rebar,int bar,int beam){
        Change before=new Change();
        // Retain written staff positions for notes following the former key.
        // Explicit chromatic alterations keep their sounding pitch.
        if(repitch&&score.fifths!=fifths){
            ScoreData target=new ScoreData();target.meter(beats,unit,fifths);
            for(Note n:score.notes)if(n.pitch>0&&score.atStep(n.step)==n.pitch)n.pitch=target.atStep(n.step);
        }
        score.meter(beats,unit,fifths);
        if(rebar)for(Note n:score.notes)n.boundary=0;
        Note current=score.notes.get(cursor);
        if(cursor>0&&bar>=-1&&bar<=1)current.boundary=bar;
        if(beam>=-1&&beam<=1&&cursor<score.last())current.join=beam;
        commit(before);
    }
    public void range(int start,int end) {
        if(start<0 || end<0)a=b=-1;
        else { a=score.clamp(Math.min(start,end)); b=score.clamp(Math.max(start,end)); }
        invalidate();
    }
    public int rangeStart() { return a; }
    public int rangeEnd() { return b; }
    public void ink(boolean enabled) { cancelPitch();write=enabled; pen=null; invalidate(); }
    public void pdf(OutputStream out,String title) throws IOException { ScorePage.export(score,out,title); }
    public int[][] notes() {
        int[][] out=new int[size()][2];
        for(int i=0;i<size();i++) { Note n=score.notes.get(i); out[i][0]=n.pitch; out[i][1]=n.ticks; }
        return out;
    }
    boolean canTie(){return score.playablePair(cursor)&&target()==score.notes.get(cursor+1).pitch;}
    boolean tied(int i){return i>=0&&i<size()&&score.notes.get(i).tie;}
    int[][] performance(){
        int[][] rows=notes();
        for(int i=0;i<rows.length;i++){
            Note n=score.notes.get(i);
            if(n.slur)rows[i]=new int[]{n.pitch,n.ticks,n.tie?1:0,1};
            else if(n.tie)rows[i]=new int[]{n.pitch,n.ticks,1};
        }
        return rows;
    }
    public int[][] fullNotes() {
        int[][] out=new int[size()][];
        for(int i=0;i<size();i++)out[i]=score.notes.get(i).row();
        return out;
    }
    public void advance() { select((cursor+1)%size()); }
    public void select(int index) {
        cursor=score.clamp(index);
        describe(); follow=true;
        if(!isLayoutRequested() && getHeight()>0)reveal();
        invalidate();
    }
    public void connect(int from,int to) {
        if(from<0 || to<0 || from>=size() || to>=size() || from==to)return;
        int start=Math.min(from,to),end=Math.max(from,to);
        boolean join=false,playable=false;
        for(int i=start;i<end;i++)if(score.playablePair(i)) {
            playable=true;
            if(!score.notes.get(i).slur)join=true;
        }
        if(!playable)return;
        Change before=new Change();
        for(int i=start;i<end;i++)score.notes.get(i).slur=join && score.playablePair(i);
        commit(before);
    }
    public void edit(String action) {
        if(action==null)return;
        if("undo".equals(action)||"redo".equals(action)) {
            boolean undo="undo".equals(action);
            Change c=(undo?history:future).pollLast();
            if(c!=null)try {
                Change now=new Change();c.apply();
                (undo?future:history).addLast(now);changed(true);
            } catch(JSONException e) { throw new IllegalStateException(e); }
            return;
        }
        if("slur".equals(action)) { connect(cursor,cursor+1); return; }
        Change before=new Change();
        Note n=score.notes.get(cursor);
        switch(action) {
            case "tie":if(!canTie())return;n.tie=!n.tie;break;
            case "shorter": case "longer":
                int old=n.ticks;
                n.duration(action.equals("shorter")?-1:1);
                if(old==n.ticks)return;
                break;
            case "triplet":
                int base=n.base();
                if(base!=3 && base!=6 && base!=12 && base!=24 && base!=48)return;
                n.ticks=n.triplet()?base:base*2/3;
                break;
            case "dot":
                int plain=n.base();
                if(plain!=6 && plain!=12 && plain!=24)return;
                n.ticks=n.dotted()?plain:plain*3/2;
                break;
            case "rest":
                if(n.pitch==0)n.pitch=n.resume;
                else {
                    n.resume=n.pitch; n.pitch=0; n.bow=n.position=n.region=0; n.finger=-1;
                }
                break;
            case "insert":
                Note next=new Note(n.pitch); next.ticks=n.ticks;
                next.tie=n.tie;next.slur=n.slur;next.photo=n.photo;next.source=n.source;
                next.join=n.join;n.join=0;
                score.notes.add(++cursor,next);
                for(Stroke s:score.ink)if(s.anchor>=cursor)s.anchor++;
                if(a>=cursor)a++;
                if(b>=cursor)b++;
                break;
            case "delete":
                if(size()==1)return;
                if(cursor>0){
                    Note prev=score.notes.get(cursor-1);prev.slur &= n.slur;prev.tie &= n.tie;
                    if(prev.join>0)prev.join=n.join;
                }
                if(cursor<score.last()&&n.boundary>0)score.notes.get(cursor+1).boundary=1;
                score.notes.remove(cursor);
                for(Stroke s:score.ink)if(s.anchor>cursor || s.anchor>score.last())s.anchor--;
                if(a==b && a==cursor)a=b=-1;
                else { if(a>cursor)a--; if(b>=cursor)b--; }
                cursor=score.clamp(cursor);
                break;
            case "autoBow":score.autoBow(a<0?0:a,b<0?score.last():b); break;
            case "clearInk":if(score.ink.isEmpty())return;score.ink.clear();break;
            default:
                if(n.pitch==0)return;
                switch(action) {
                    case "up":if(n.pitch>=127)return; n.pitch++;break;
                    case "down":if(n.pitch<=1)return; n.pitch--;break;
                    case "downbow":n.bow=n.bow==1?0:1;break;
                    case "upbow":n.bow=n.bow==-1?0:-1;break;
                    case "finger":n.finger=n.finger==4?-1:n.finger+1;break;
                    case "position":n.position=(n.position+1)%ScoreData.POSITIONS.length;break;
                    case "region":n.region=(n.region+1)%ScoreData.REGIONS.length;break;
                    default:return;
                }
        }
        commit(before);
    }
    private void describe() {
        Note n=score.notes.get(cursor);
        String duration;
        switch(n.base()){
            case 48: duration=tr("全", "whole");break;
            case 24: duration=tr("2 分", "half");break;
            case 12: duration=tr("4 分", "quarter");break;
            case 6: duration=tr("8 分", "eighth");break;
            case 3: duration=tr("16 分", "sixteenth");break;
            default: duration=tr(n.ticks+" 时值单位", n.ticks+" ticks");
        }
        StringBuilder description=new StringBuilder(tr("第 "+(n.bar+1)+" 小节", "Bar "+(n.bar+1)));
        if(n.pitch!=0)description.append(" · ").append(TunerView.name(n.pitch));
        description.append(" · ");
        if(n.dotted())description.append(tr("附点", "dotted "));
        description.append(duration).append(n.pitch==0?tr("休止符", " rest"):tr("音符", " note"));
        if(n.triplet())description.append(tr(" 三连音", " triplet"));
        if(n.bow!=0)description.append(n.bow==1?tr(" · 下弓", " · down-bow"):tr(" · 上弓", " · up-bow"));
        if(n.finger>=0)description.append(n.finger==0?tr(" · 空弦", " · open string"):tr(" · "+n.finger+" 指", " · finger "+n.finger));
        if(n.tie)description.append(tr(" · 延音至下音"," · tied to next note"));
        if(n.slur)description.append(tr(" · 连至下音", " · slur to next note"));
        if(n.position!=0)description.append(tr(" · "+n.position+" 把位", " · position "+n.position));
        if(n.region!=0)description.append(" · ").append(Lang.title(ScoreData.REGIONS[n.region]));
        setContentDescription(description.toString());
    }

    int spacingMode(){return spacingMode;}
    void spacingMode(int mode){
        mode=ScoreData.bound(mode,AUTO,DENSE);
        if(mode==spacingMode)return;
        spacingMode=mode;
        getContext().getSharedPreferences("display",0).edit().putInt("scoreSpacing",mode).apply();
        follow=true;requestLayout();invalidate();
    }
    int previewBars(int mode){
        if(getWidth()==0)return -1;
        ScorePage previewPage=new ScorePage();
        layoutScore(previewPage,mode,getWidth(),getHeight());
        return previewPage.firstRowBars();
    }
    private float layoutScore(ScorePage target,int mode,int width,int height){
        float inner=Math.max(1,width-getPaddingLeft()-getPaddingRight());
        float available=Math.max(0,height-getPaddingTop()-getPaddingBottom());
        float dp=inner/density;
        boolean tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
        // Separate horizontal spacing from magnification. In Auto, gain room
        // mainly by closing gaps on wide staves, not shrinking the noteheads.
        float spacing=mode==ROOMY?0:mode==COMPACT?21.5f:mode==DENSE?20f:
                dp>=720?22f:dp>=500?25f:30f;
        float cap=mode==DENSE?.9f:mode==COMPACT?1.04f:tablet?1.25f:2.4f;
        float ceiling=density*cap;
        float value=Math.min(ceiling,Math.min(inner/200f,density*Math.min(1.55f,Math.max(1.03f,dp/590f))));
        target.layout(score,inner/value,spacing);
        if(available>0){
            if(target.row*value>available){
                value=available/target.row;
                target.layout(score,inner/value,spacing);
            }
            if(tablet)return value;
            float min=Math.min(value,1.03f*density);
            float max=Math.min(inner/200f,Math.max(value,Math.min(ceiling,inner/330f)));
            // A long piece is scrollable; do not shrink or reflow it just
            // because a toolbar, the proof panel or an overlay changed height.
            if(target.row*min<=available&&target.rows()*target.row*min<=available*1.6f){
                for(float candidate=max;candidate>=min-.001f;candidate-=.04f*density){
                    target.layout(score,inner/candidate,spacing);
                    if(target.row*target.rows()*candidate<=available)return candidate;
                }
            }
            target.layout(score,inner/value,spacing);
        }
        return value;
    }
    @Override protected void onMeasure(int ws,int hs) {
        int width=resolveSize(Math.round(360*density),ws);
        int measured=MeasureSpec.getMode(hs)==MeasureSpec.UNSPECIFIED?0:MeasureSpec.getSize(hs);
        float height=Math.max(0,measured-getPaddingTop()-getPaddingBottom());
        scale=layoutScore(page,spacingMode,width,measured);
        float spare=Math.max(0,height-page.row*page.rows()*scale);
        canvasTop=Math.max(overlayTop,Math.round(spare*.45f));
        setMeasuredDimension(width,resolveSize(contentHeight(),hs));
    }
    private int contentHeight() { return getPaddingTop()+canvasTop+overlayBottom+getPaddingBottom()+Math.round(page.row*page.rows()*scale); }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        if(changed || follow)reveal();
        else if(preserveViewport){
            int max=Math.max(0,contentHeight()-getHeight());
            int y=getScrollY()==0?0:getScrollY()+canvasTop-oldOrigin;
            scrollTo(0,Math.max(0,Math.min(y,max)));
        }
        preserveViewport=false;
    }
    private void reveal() {
        follow=false;
        if(focusFirst>=0&&(cursor<focusFirst||cursor>focusLast))return;
        int y=getPaddingTop()+canvasTop+Math.round((page.line(cursor))*page.row*scale);
        int scroll=Math.max(0,Math.min(getScrollY(),contentHeight()-getHeight()));
        float row=page.row*scale;
        if(y<scroll+overlayTop || y+row>scroll+getHeight()-overlayBottom)
            scroll=Math.max(0,y+Math.round((row-getHeight()-overlayTop+overlayBottom)/2));
        scrollTo(0,Math.min(scroll,Math.max(0,contentHeight()-getHeight())));
        requestRectangleOnScreen(new Rect(0,y,getWidth(),y+Math.round(row)),true);
    }
    private float x(float x) { return (x-getPaddingLeft())/scale; }
    private float y(float y) { return (y+getScrollY()-getPaddingTop()-canvasTop)/scale; }
    private void point(float x,float y) {
        pen.add(x(x)-page.x(pen.anchor),y(y)-page.staff(page.line(pen.anchor)));
    }
    public float noteX(){return getPaddingLeft()+page.x(cursor)*scale-getScrollX();}
    public float noteY(){
        int step=page.preview!=null?page.preview.step:score.notes.get(cursor).step;
        return getPaddingTop()+canvasTop+(page.staff(page.line(cursor))+(8-step)*5)*scale-getScrollY();
    }
    private final Runnable longPress=new Runnable(){
        @Override public void run(){
            int index=holdIndex;holdIndex=-1;
            if(index<0||index>=size()||dragging||write||twoFinger||longNote==null||getScrollY()!=startScroll)return;
            held=true;select(index);longNote.run();
            if(pitchEnabled&&!write&&cursor==index&&target()>0)candidate=index;
        }
    };
    private void cancelHold(){timer.removeCallbacks(longPress);holdIndex=-1;}
    @Override protected void onDetachedFromWindow(){pen=null;cancelPitch();super.onDetachedFromWindow();}
    private void cancelPitch(){
        cancelHold();candidate=-1;page.preview=null;invalidate();
    }
    private void previewPitch(float currentY){
        Note source=score.notes.get(candidate);
        // A finger needs a wider travel than five logical pixels. Magnification is
        // deliberately stable until ACTION_UP, even when a ledger line is added.
        float stepSize=Math.max(10*density,5*scale);
        int offset=Math.round((downY-currentY)/stepSize);
        int step=ScoreData.bound(source.step+offset,-36,37);
        Note next=new Note(source.row());
        next.pitch=step==source.step?source.pitch:score.atStep(step);
        next.step=step;
        next.accidental=step==source.step?source.accidental:0;
        page.preview=next;dragY=currentY;invalidate();
    }
    private void pitchLabel(Canvas c){
        float width=64*density,height=34*density;
        float center=getPaddingLeft()+page.x(cursor)*scale;
        center=Math.max(width/2,Math.min(getWidth()-width/2,center));
        float rowTop=getPaddingTop()+canvasTop+page.line(cursor)*page.row*scale-getScrollY();
        float top=Math.min(dragY-80*density,rowTop-height-4*density);
        if(top<overlayTop)top=dragY-80*density;
        if(top<overlayTop)top=dragY+36*density;
        top=getScrollY()+Math.max(0,Math.min(top,getHeight()-height));
        bubble.setColor(0xff00695f);
        c.drawRoundRect(center-width/2,top,center+width/2,top+height,10*density,10*density,bubble);
        bubble.setColor(0xffffffff);bubble.setTextSize(18*density);bubble.setTextAlign(android.graphics.Paint.Align.CENTER);
        c.drawText(TunerView.name(page.preview.pitch),center,top+23*density,bubble);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(!isEnabled())return true;
        float px=x(e.getX()),py=y(e.getY());
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelPitch();downX=e.getX();downY=e.getY();startScroll=getScrollY();held=dragging=twoFinger=false;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                int hit=page.hit(px,py);
                if(write){pen=new Stroke(hit);point(downX,downY);invalidate();}
                else if(score.notes.get(hit).pitch>0 && page.onHead(hit,px,py,Math.max(10,18*density/scale))){
                    if(pitchEnabled)candidate=hit;
                    if(longNote!=null){holdIndex=hit;timer.postDelayed(longPress,ViewConfiguration.getLongPressTimeout());}
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                cancelPitch();pen=null;twoFinger=dragging=true;startScroll=getScrollY();downY=e.getY();return true;
            case MotionEvent.ACTION_MOVE:
                if(e.getPointerCount()>1)cancelHold();
                if(pen!=null) {
                    for(int i=0;i<e.getHistorySize();i++)point(e.getHistoricalX(i),e.getHistoricalY(i));
                    point(e.getX(),e.getY());invalidate();return true;
                }
                if(twoFinger && e.getPointerCount()<2)return true;
                float dx=Math.abs(e.getX()-downX),dy=Math.abs(e.getY()-downY);
                if(!dragging && Math.max(dx,dy)>slop){
                    cancelHold();dragging=true;
                    if(candidate>=0&&dy>dx){cursor=candidate;describe();}
                    else candidate=-1;
                }
                if(dragging && candidate>=0)previewPitch(e.getY());
                else if(dragging)scrollTo(0,Math.max(0,Math.min(contentHeight()-getHeight(),startScroll+Math.round(downY-e.getY()))));
                return true;
            case MotionEvent.ACTION_UP:
                cancelHold();
                if(pen!=null) {
                    point(e.getX(),e.getY());Change before=new Change();cursor=pen.anchor;
                    score.ink.add(pen);commit(before);follow=false;
                }else if(candidate>=0 && page.preview!=null){
                    previewPitch(e.getY());int pitch=page.preview.pitch;cancelPitch();
                    if(pitch!=target()){
                        Change before=new Change();score.notes.get(cursor).pitch=pitch;commit(before);
                        if(afterPitch!=null)afterPitch.run();
                    }
                }else if(!held && !dragging && !write){
                    int index=page.hit(px,py);cancelPitch();
                    if(page.onHead(index,px,py,Math.max(20,22*density/scale))){select(index);performClick();}
                    else if(blankTap!=null)blankTap.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:pen=null;cancelPitch();return true;
            default:return true;
        }
    }
    @Override public boolean performClick() { super.performClick();return true; }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.save();c.translate(getPaddingLeft(),getPaddingTop()+canvasTop);c.scale(scale,scale);
        int first=Math.max(0,(int)(y(0)/page.row));
        int end=Math.min(page.rows(),1+(int)(y(getHeight())/page.row));
        page.draw(c,first,end,cursor,a,b,pen);
        c.restore();
        if(page.preview!=null)pitchLabel(c);
    }
}
