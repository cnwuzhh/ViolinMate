package org.violinmate;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayDeque;
import java.util.ArrayList;

/** Single voice, treble clef. Call from the UI thread. */
public class ScoreView extends View {
    private static final int INK=0xff203543, TEAL=0xff007d72, GOLD=0xffa25b22;
    private static final int[] STEPS={0,0,1,1,2,3,3,4,4,5,5,6};
    private static final int[] LENGTHS={1,2,3,4,6,8};
    private static class Note {
        int pitch, length=2, bow, finger=-1;
        boolean slur; // joins the next note
        Note(int pitch) { this.pitch=Math.max(55,Math.min(96,pitch)); }
    }
    private static class Change {
        final int index;
        final String data;
        Change(int i,String s) { index=i; data=s; }
    }
    private final ArrayList<Note> score=new ArrayList<>();
    private final ArrayDeque<Change> history=new ArrayDeque<>();
    private final SharedPreferences prefs;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF box=new RectF();
    private final float d;
    private final int slop;
    private String key;
    private int cursor, columns=1, generation;
    private float cell, row, top, downX, downY;
    private int startScroll;
    private boolean dragging, follow=true;

    public ScoreView(Context context) {
        super(context);
        d=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        prefs=context.getSharedPreferences("violin_score_v1",Context.MODE_PRIVATE);
        score.add(new Note(69));
        p.setTextAlign(Paint.Align.CENTER);
        setBackgroundColor(0xfffffdf7);
        setClickable(true);
        describe();
    }

    public void load(String id,int[] midi) {
        key=id;
        history.clear();
        cursor=0;
        String saved=id==null ? null : prefs.getString(id,null);
        if (saved==null || !restore(saved)) {
            score.clear();
            if (midi!=null) for (int n:midi) score.add(new Note(n));
            if (score.isEmpty()) score.add(new Note(69));
            save();
        }
        changed();
    }
    private String encode() {
        JSONArray a=new JSONArray();
        for (Note n:score) a.put(new JSONArray().put(n.pitch).put(n.length).put(n.bow).put(n.finger).put(n.slur));
        return a.toString();
    }
    private boolean restore(String data) {
        ArrayList<Note> result=new ArrayList<>();
        try {
            JSONArray a=new JSONArray(data);
            for(int i=0;i<a.length();i++) {
                JSONArray b=a.getJSONArray(i);
                Note n=new Note(b.getInt(0));
                n.length=b.getInt(1); n.bow=b.getInt(2); n.finger=b.getInt(3); n.slur=b.getBoolean(4);
                if(lengthIndex(n.length)<0 || Math.abs(n.bow)>1 || n.finger< -1 || n.finger>4) return false;
                result.add(n);
            }
        } catch(JSONException e) { return false; }
        if(result.isEmpty()) return false;
        score.clear(); score.addAll(result); return true;
    }
    private void save() { if(key!=null) prefs.edit().putString(key,encode()).apply(); }
    private static int lengthIndex(int len) {
        for(int i=0;i<LENGTHS.length;i++) if(LENGTHS[i]==len) return i;
        return -1;
    }
    private void changed() {
        generation++;
        follow=true;
        describe(); requestLayout(); invalidate();
    }
    int generation() { return generation; }
    public void edit(String action) {
        if(action==null) return;
        if("undo".equals(action)) {
            Change c=history.pollLast();
            if(c!=null && restore(c.data)) { cursor=c.index; save(); changed(); }
            return;
        }
        Change before=new Change(cursor,encode());
        Note n=score.get(cursor);
        int k=lengthIndex(n.length);
        switch(action) {
            case "up": if(n.pitch==96) return; n.pitch++; break;
            case "down": if(n.pitch==55) return; n.pitch--; break;
            case "shorter": if(k==0) return; n.length=LENGTHS[k-1]; break;
            case "longer": if(k==LENGTHS.length-1) return; n.length=LENGTHS[k+1]; break;
            case "insert":
                Note next=new Note(n.pitch); next.length=n.length;
                score.add(++cursor,next); break;
            case "delete":
                if(score.size()==1) return;
                score.remove(cursor); cursor=Math.min(cursor,score.size()-1);
                score.get(score.size()-1).slur=false; break;
            case "downbow": n.bow=n.bow==1?0:1; break;
            case "upbow": n.bow=n.bow==-1?0:-1; break;
            case "slur": if(cursor+1==score.size()) return; n.slur=!n.slur; break;
            case "finger": n.finger=n.finger==4?-1:n.finger+1; break;
            default: return;
        }
        if(history.size()==40) history.removeFirst();
        history.addLast(before);
        save(); changed();
    }
    public int target() { return score.get(cursor).pitch; }
    public int index() { return cursor; }
    public void advance() { select((cursor+1)%score.size()); }
    public void select(int index) {
        cursor=Math.max(0,Math.min(score.size()-1,index));
        describe(); follow=true;
        if(!isLayoutRequested() && getHeight()>0) reveal();
        invalidate();
    }
    public int[][] notes() {
        int[][] out=new int[score.size()][2];
        for(int i=0;i<out.length;i++) { Note n=score.get(i); out[i][0]=n.pitch; out[i][1]=n.length; }
        return out;
    }
    private void describe() {
        setContentDescription("第 "+(cursor+1)+" / "+score.size()+" 音，MIDI "+target()+"，时值 "+score.get(cursor).length+"/8");
    }
    // Diatonic positions relative to E4, the bottom staff line.
    private int step(Note n) { return (n.pitch/12-5)*7+STEPS[n.pitch%12]-2; }
    @Override protected void onMeasure(int ws,int hs) {
        int width=resolveSize(Math.round(360*d),ws);
        float available=width-getPaddingLeft()-getPaddingRight()-58*d;
        columns=Math.max(1,(int)(available/(39*d)));
        cell=Math.min(58*d,Math.max(1,available)/Math.min(columns,score.size()));
        int high=8,low=0;
        for(Note n:score) { high=Math.max(high,step(n)); low=Math.min(low,step(n)); }
        top=(46+(high-8)*5)*d;
        row=top+(69-low*5)*d;
        setMeasuredDimension(width,resolveSize(contentHeight(),hs));
    }
    private int contentHeight() { return getPaddingTop()+getPaddingBottom()+Math.round(row*((score.size()+columns-1)/columns)); }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        if(changed || follow) reveal();
    }
    private void reveal() {
        follow=false;
        int y=getPaddingTop()+Math.round((cursor/columns)*row);
        int scroll=Math.max(0,Math.min(getScrollY(),contentHeight()-getHeight()));
        if(y<scroll || y+row>scroll+getHeight()) scroll=Math.max(0,y+Math.round((row-getHeight())/2));
        scrollTo(0,Math.min(scroll,Math.max(0,contentHeight()-getHeight())));
        requestRectangleOnScreen(new Rect(0,y,getWidth(),y+Math.round(row)),true);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX=e.getX(); downY=e.getY(); startScroll=getScrollY(); dragging=false;
                if(contentHeight()>getHeight()) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if(Math.abs(e.getY()-downY)>slop || Math.abs(e.getX()-downX)>slop) dragging=true;
                if(dragging) scrollTo(0,Math.max(0,Math.min(contentHeight()-getHeight(),startScroll+Math.round(downY-e.getY()))));
                return true;
            case MotionEvent.ACTION_UP:
                if(!dragging) {
                    int line=(int)((e.getY()+getScrollY()-getPaddingTop())/row);
                    int col=(int)((e.getX()-getPaddingLeft()-46*d)/cell);
                    select(line*columns+Math.max(0,Math.min(columns-1,col)));
                    performClick();
                }
                return true;
            default: return true;
        }
    }
    @Override public boolean performClick() { super.performClick(); return true; }

    private void pen(int color,float width) {
        p.setColor(color); p.setStyle(width==0?Paint.Style.FILL:Paint.Style.STROKE); p.setStrokeWidth(width*d);
    }
    private void clef(Canvas c,float y) {
        c.save(); c.translate(25*d,y); c.scale(d,d);
        pen(INK,2.2f); p.setStrokeWidth(2.2f);
        path.reset(); path.moveTo(1,37); path.cubicTo(-14,29,2,15,10,26);
        path.cubicTo(21,43,-12,50,-13,30); path.cubicTo(-14,15,17,4,5,-17);
        path.cubicTo(-8,-8,4,22,6,50); path.cubicTo(7,62,-10,59,-6,51);
        c.drawPath(path,p); pen(INK,0); c.drawCircle(-5,51,3,p); c.restore();
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.save(); c.translate(getPaddingLeft(),getPaddingTop());
        float right=getWidth()-getPaddingLeft()-getPaddingRight()-10*d;
        int first=Math.max(0,(int)((getScrollY()-getPaddingTop())/row));
        for(int r=first;r*columns<score.size() && r*row<getScrollY()+getHeight();r++) {
            float base=r*row, staff=base+top;
            int start=r*columns, end=Math.min(score.size(),start+columns);
            if(cursor>=start && cursor<end) {
                float x=46*d+(cursor-start)*cell;
                box.set(x,base+4*d,x+cell,base+row-4*d);
                pen(0xffd7f3eb,0); c.drawRoundRect(box,9*d,9*d,p);
                pen(TEAL,2); c.drawLine(x+8*d,box.bottom-2*d,x+cell-8*d,box.bottom-2*d,p);
            }
            pen(0xff82909a,0.85f);
            for(int j=0;j<5;j++) c.drawLine(9*d,staff+j*10*d,right,staff+j*10*d,p);
            c.drawLine(9*d,staff,9*d,staff+40*d,p); c.drawLine(right,staff,right,staff+40*d,p);
            if(end==score.size()) { pen(INK,2.8f); c.drawLine(right-4*d,staff,right-4*d,staff+40*d,p); }
            clef(c,staff);
            for(int i=start;i<end;i++) {
                float x=46*d+(i-start+0.5f)*cell;
                Note n=score.get(i);
                drawNote(c,n,x,staff,base,i==cursor);
                float y=base+row-15*d;
                if(i==start && i>0 && score.get(i-1).slur) arc(c,43*d,x,y);
                if(n.slur && i+1<score.size()) arc(c,x,i+1==end?right:x+cell,y);
            }
        }
        c.restore();
    }
    private void arc(Canvas c,float left,float right,float y) {
        pen(TEAL,1.6f); path.reset(); path.moveTo(left,y); path.quadTo((left+right)/2,y+12*d,right,y); c.drawPath(path,p);
    }
    private void drawNote(Canvas c,Note n,float x,float staff,float base,boolean active) {
        int s=step(n),color=active?TEAL:INK;
        float y=staff+(8-s)*5*d;
        pen(color,1.2f);
        for(int j=10;j<=s;j+=2) c.drawLine(x-10*d,staff+(8-j)*5*d,x+10*d,staff+(8-j)*5*d,p);
        for(int j=-2;j>=s;j-=2) c.drawLine(x-10*d,staff+(8-j)*5*d,x+10*d,staff+(8-j)*5*d,p);
        if(n.pitch%12>0 && STEPS[n.pitch%12]==STEPS[n.pitch%12-1]) {
            pen(color,0); p.setTextSize(18*d); c.drawText("♯",x-13*d,y+6*d,p);
        }
        c.save(); c.rotate(-20,x,y); pen(color,n.length>=4?2:0);
        box.set(x-6.4f*d,y-4.1f*d,x+6.4f*d,y+4.1f*d); c.drawOval(box,p); c.restore();
        if(n.length<8) {
            int dir=s>=4?1:-1;
            float sx=x-dir*5.7f*d,sy=y+dir*29*d;
            pen(color,1.6f); c.drawLine(sx,y,sx,sy,p);
            if(n.length==1) {
                path.reset(); path.moveTo(sx,sy); path.cubicTo(sx+3*d,sy-dir*8*d,sx+13*d,sy-dir*8*d,sx+8*d,sy-dir*17*d);
                pen(color,2.3f); c.drawPath(path,p);
            }
        }
        if(n.length==3 || n.length==6) { pen(color,0); c.drawCircle(x+11*d,y-((s&1)==0?5*d:0),2*d,p); }
        if(n.finger>=0) { pen(TEAL,0); p.setTextSize(13*d); c.drawText(String.valueOf(n.finger),x,base+35*d,p); }
        if(n.bow!=0) {
            pen(GOLD,1.9f); float b=base+9*d;
            path.reset();
            if(n.bow==1) { path.moveTo(x-5*d,b+9*d); path.lineTo(x-5*d,b); path.lineTo(x+5*d,b); path.lineTo(x+5*d,b+9*d); }
            else { path.moveTo(x-5*d,b); path.lineTo(x,b+10*d); path.lineTo(x+5*d,b); }
            c.drawPath(path,p);
        }
    }
}
