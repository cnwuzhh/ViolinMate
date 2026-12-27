package org.violinmate;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import org.json.JSONException;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import org.violinmate.ScoreData.Note;
import org.violinmate.ScoreData.Stroke;

/** Single-voice treble score. All APIs, including PDF export, use the UI thread. */
public class ScoreView extends View {
    private final SharedPreferences prefs;
    private final ArrayDeque<Change> history=new ArrayDeque<>();
    private final float density;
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
    void allowPitch(boolean enabled){pitchEnabled=enabled;if(!enabled)cancelPitch();}
    private float scale,downX,downY;
    private boolean dragging,follow=true,write,twoFinger;
    private Stroke pen;

    private final class Change {
        final int index=cursor,start=a,end=b;
        final String data=score.encode();
    }

    public ScoreView(Context context) {
        super(context);
        density=scale=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        prefs=context.getSharedPreferences("violin_score_v1",Context.MODE_PRIVATE);
        score.prepare();
        setBackgroundColor(0xfffffdf7);
        setClickable(true);
        describe();
    }
    public void load(String id,int[] midi) {
        key=id;
        history.clear();
        a=b=-1;
        cursor=0;
        String saved=id==null?null:prefs.getString(id,null);
        ScoreData loaded=null;
        if(saved!=null)try { loaded=ScoreData.decode(saved); } catch(JSONException ignored) { }
        score=loaded==null?new ScoreData():loaded;
        if(loaded==null && midi!=null)for(int pitch:midi)score.notes.add(new Note(pitch));
        // Leave malformed or newer stored versions untouched until the first explicit edit.
        changed(saved==null || (loaded!=null && saved.trim().startsWith("[")));
    }
    public void replace(int[][] data,int beats,int unit,int fifths) {
        Change before=new Change();
        score=new ScoreData();
        score.meter(beats,unit,fifths);
        if(data!=null)for(int[] row:data)if(row!=null && row.length>0)score.notes.add(new Note(row));
        cursor=0;
        a=b=-1;
        commit(before);
    }
    public void append(int[] midi) {
        if(midi==null || midi.length==0)return;
        Change before=new Change();
        cursor=size();
        for(int pitch:midi)score.notes.add(new Note(pitch));
        commit(before);
    }
    private void commit(Change before) {
        if(history.size()==40)history.removeFirst();
        history.addLast(before);
        changed(true);
    }
    private void changed(boolean persist) {
        pen=null;cancelPitch();
        generation++;
        score.prepare();
        if(persist && key!=null)prefs.edit().putString(key,score.encode()).apply();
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
        if(beats==beats() && unit==unit() && fifths==fifths())return;
        Change before=new Change();
        score.meter(beats,unit,fifths);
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
        if("undo".equals(action)) {
            Change c=history.pollLast();
            if(c!=null)try {
                score=ScoreData.decode(c.data);
                cursor=c.index; a=c.start; b=c.end; changed(true);
            } catch(JSONException e) { throw new IllegalStateException(e); }
            return;
        }
        if("slur".equals(action)) { connect(cursor,cursor+1); return; }
        Change before=new Change();
        Note n=score.notes.get(cursor);
        switch(action) {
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
                next.slur=n.slur;
                score.notes.add(++cursor,next);
                for(Stroke s:score.ink)if(s.anchor>=cursor)s.anchor++;
                if(a>=cursor)a++;
                if(b>=cursor)b++;
                break;
            case "delete":
                if(size()==1)return;
                if(cursor>0)score.notes.get(cursor-1).slur &= n.slur;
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
        String value=n.pitch==0?"休止":TunerView.name(n.pitch);
        String duration=n.base()==48?"全":(48/n.base())+" 分";
        setContentDescription("第 "+(n.bar+1)+" 小节 · "+value+" · "+(n.dotted()?"附点":"")+duration
                +(n.pitch==0?"休止符":"音符")+(n.triplet()?" 三连音":"")+(n.position==0?"":" "+n.position+" 把位")+" "+ScoreData.REGIONS[n.region]);
    }

    @Override protected void onMeasure(int ws,int hs) {
        int width=resolveSize(Math.round(360*density),ws);
        float inner=Math.max(1,width-getPaddingLeft()-getPaddingRight());
        float height=MeasureSpec.getMode(hs)==MeasureSpec.UNSPECIFIED?0:
                Math.max(0,MeasureSpec.getSize(hs)-getPaddingTop()-getPaddingBottom());
        // Maximize the staff without adding a screenful of scrolling to a short piece.
        float base=Math.min(inner/200f,density*Math.min(1.55f,Math.max(1.03f,inner/density/590f)));
        scale=base;
        page.layout(score,inner/scale);
        if(height>0){
            if(page.row*scale>height)scale=Math.min(scale,height/page.row);
            float min=Math.min(scale,1.03f*density);
            float max=Math.min(inner/200f,Math.max(scale,Math.min(2.4f*density,inner/330f)));
            for(float value=max;value>=min-.001f;value-=.04f*density){
                page.layout(score,inner/value);
                if(page.row*page.rows()*value<=height){scale=value;break;}
            }
            page.layout(score,inner/scale);
        }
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
    private void cancelPitch(){
        candidate=-1;page.preview=null;invalidate();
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
        float px=x(e.getX()),py=y(e.getY());
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelPitch();downX=e.getX();downY=e.getY();startScroll=getScrollY();dragging=twoFinger=false;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                int hit=page.hit(px,py);
                if(write){pen=new Stroke(hit);point(downX,downY);invalidate();}
                else if(pitchEnabled && score.notes.get(hit).pitch>0 && page.onHead(hit,px,py,Math.max(10,18*density/scale)))candidate=hit;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                cancelPitch();pen=null;twoFinger=dragging=true;startScroll=getScrollY();downY=e.getY();return true;
            case MotionEvent.ACTION_MOVE:
                if(pen!=null) {
                    for(int i=0;i<e.getHistorySize();i++)point(e.getHistoricalX(i),e.getHistoricalY(i));
                    point(e.getX(),e.getY());invalidate();return true;
                }
                if(twoFinger && e.getPointerCount()<2)return true;
                float dx=Math.abs(e.getX()-downX),dy=Math.abs(e.getY()-downY);
                if(!dragging && Math.max(dx,dy)>slop){
                    dragging=true;
                    if(candidate>=0&&dy>dx){cursor=candidate;describe();}
                    else candidate=-1;
                }
                if(dragging && candidate>=0)previewPitch(e.getY());
                else if(dragging)scrollTo(0,Math.max(0,Math.min(contentHeight()-getHeight(),startScroll+Math.round(downY-e.getY()))));
                return true;
            case MotionEvent.ACTION_UP:
                if(pen!=null) {
                    point(e.getX(),e.getY());Change before=new Change();cursor=pen.anchor;
                    score.ink.add(pen);commit(before);follow=false;
                }else if(candidate>=0 && page.preview!=null){
                    previewPitch(e.getY());int pitch=page.preview.pitch;cancelPitch();
                    if(pitch!=target()){
                        Change before=new Change();score.notes.get(cursor).pitch=pitch;commit(before);
                        if(afterPitch!=null)afterPitch.run();
                    }
                }else if(!dragging && !write){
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
