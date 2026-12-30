package org.violinmate;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.pdf.PdfDocument;
import java.io.IOException;
import java.io.OutputStream;
import org.violinmate.ScoreData.Note;
import org.violinmate.ScoreData.Stroke;

/** Device-independent stave coordinates shared by the screen, touch hit-testing and print. */
final class ScorePage {
    private static final int INK=0xff203543, TEAL=0xff007d72, GOLD=0xffa25b22;
    private static final int[] SHARP={8,5,9,6,3,7,4}, FLAT={4,7,3,6,2,5,1};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private ScoreData data;
    Note preview;
    private float margin,right,top;
    private float left(int r){return margin+(r==0?20:0);}
    private float endX(int r){return edgeAfter(starts[r+1]-1);}
    private float edgeAfter(int i){return edges[i]+widths[i];}
    float row=1;
    private int[] starts={0,1}, lineOf={0};
    private float[] widths={44},edges={74};
    private int count=1;
    ScorePage(){p.setTextAlign(Paint.Align.CENTER);}
    // Preserve absolute note indices, including ink anchors and playback callbacks.
    private int focusFirst=-1,focusLast=-1;
    void focus(int first,int last){focusFirst=first;focusLast=last;}
    void layout(ScoreData score,float width){layout(score,width,0);}
    // spacing=0 keeps the fixed print/thumbnail layout. Interactive scores
    // budget a separate cell for each note, including its markings.
    void layout(ScoreData score,float width,float spacing) {
        data=score;
        margin=54+Math.abs(data.fifths)*10;
        right=width-9;
        int size=data.notes.size();
        boolean zoom=focusFirst>=0 && focusFirst<size && focusLast>=focusFirst;
        int n=zoom?Math.min(size,focusLast+1):size;
        if(lineOf.length!=size){
            starts=new int[size+1];lineOf=new int[size];widths=new float[size];edges=new float[size];
        }
        count=0;
        if(spacing>0)for(int i=zoom?focusFirst:0;i<n;i++)widths[i]=spaceFor(i,spacing);
        for(int first=zoom?focusFirst:0;first<n;){
            float room=Math.max(1,right-left(count));
            int last=spacing>0?fit(first,n,room):breakBefore(first,n,room);
            starts[count]=first;
            float used=0,edge=left(count);
            if(spacing==0)java.util.Arrays.fill(widths,first,last,1);
            for(int i=first;i<last;i++)used+=widths[i];
            float stretch=(zoom?room:Math.min(room,112f*(last-first)))/used;
            if(spacing>0&&!zoom&&first>0&&last==n)stretch=Math.min(stretch,1.5f);
            for(int i=first;i<last;i++){
                edges[i]=edge;widths[i]*=stretch;edge+=widths[i];
            }
            java.util.Arrays.fill(lineOf,first,last,count);
            first=last;count++;
        }
        starts[count]=n;
        int high=8,low=0;
        for(Note note:data.notes) {high=Math.max(high,note.step);low=Math.min(low,note.step);}
        top=62+(high-8)*5;
        float below=85-low*5;
        // Reserve extra headroom only for exceptional leaps where a group stem
        // points outward; normal runs keep the same scale and annotation lanes.
        for(int r=0;r<count;r++)for(int i=starts[r];i<starts[r+1];){
            int last=beamEnd(i,starts[r+1]);
            if(last>i){
                group.place(i,last,-1);
                top=Math.max(top,group.above-Math.min(group.y1,group.y2));
                below=Math.max(below,group.below+Math.max(group.y1,group.y2));
            }
            i=last+1;
        }
        row=top+below;
    }
    // Units are relative to a staff space of 10. Beamed runs need less
    // clearance than flags, accidentals or paired fingering/position labels.
    private float spaceFor(int i,float spacing){
        Note n=data.notes.get(i);
        boolean linked=n.beamNext||i>0&&data.notes.get(i-1).beamNext;
        float width=spacing;
        if(!linked)width=Math.max(width,n.base()>=24?39:n.base()>=12?32:30);
        if(n.accidental!=0)width=Math.max(width,40);
        if(n.dotted())width=Math.max(width,31);
        if(n.position>0&&n.finger>=0||n.region>0)width=Math.max(width,40);
        else if(n.position>0||n.triplet())width=Math.max(width,28);
        if(i>0&&data.notes.get(i-1).dotted())width=Math.max(width,28);
        return width+(barAt(i)?2:0);
    }
    private int fit(int first,int n,float room){
        int lastBar=first,lastGroup=first,i=first;float used=0;
        while(i<n&&used+widths[i]<=room+.01f){
            used+=widths[i++];
            if(i==n)return i;
            if(barAt(i))lastBar=i;
            if(!connected(i-1))lastGroup=i;
        }
        if(lastBar>first)return lastBar;
        // For a single oversized measure allow limited tightening before
        // splitting at a beam boundary. Never split merely to fill a row.
        int limit=i;
        while(i<n&&used+widths[i]<=room*1.09f){
            used+=widths[i++];
            if(i==n||barAt(i))return i;
            if(!connected(i-1))lastGroup=i;
        }
        if(lastGroup>first)return lastGroup;
        int stop=Math.max(first+1,limit);
        if(stop-first>=3&&stop<n&&(stop+1==n||!connected(stop)))stop--;
        return stop;
    }
    int firstRowBars(){
        if(count==0)return 0;
        int end=starts[1];
        return data.notes.get(end-1).bar-data.notes.get(starts[0]).bar+(end==data.notes.size()||barAt(end)?1:0);
    }
    private boolean cellNarrow(int i){return widths[i]<34||i>0&&widths[i-1]<34;}
    private boolean barAt(int i){return i==0||data.notes.get(i-1).bar!=data.notes.get(i).bar;}
    private static int levels(Note n){return n.pitch==0?0:n.base()<=3?2:n.base()<=6?1:0;}
    private boolean connected(int i){
        Note n=data.notes.get(i);
        return n.beamNext && levels(n)>0 && !barAt(i+1) && levels(data.notes.get(i+1))>0;
    }
    private int beamEnd(int i,int limit){while(i+1<limit&&connected(i))i++;return i;}
    // Prefer complete measures. Only when a measure cannot fit at the normal
    // spacing allow a slightly tighter row, then prefer a break between beams.
    private int breakBefore(int first,int n,float room){
        int capacity=Math.max(1,(int)(room/44)),remaining=n-first;
        if(remaining<=capacity)return n;
        int rows=(remaining+capacity-1)/capacity;
        float ideal=remaining/(float)rows,best=Float.MAX_VALUE;
        int last=first;
        for(int j=first+1;j<=first+capacity;j++)if(barAt(j)){
            int used=j-first;
            float cost=Math.abs(used-ideal)+(remaining-used>(rows-1)*capacity ? capacity*.3f:0);
            if(cost<best){best=cost;last=j;}
        }
        if(last!=first)return last;
        int tight=Math.min(n,first+(int)(room/36));
        // A plain beamed run has neither flags nor accidentals to clear.
        // On a 360dp phone this can save a whole extra row per measure.
        int compact=Math.min(n,first+(int)(room/32));
        if(compact>tight)for(int j=first;j<compact;j++){
            Note note=data.notes.get(j);
            if(note.accidental!=0||note.dotted()||note.position>0||note.region>0)break;
            if(!(j>first&&connected(j-1))&&!(j+1<n&&connected(j)))break;
            tight=Math.max(tight,j+1);
            if(j+1==n||barAt(j+1))break;
        }
        for(int j=first+capacity+1;j<=tight;j++)if(j==n||barAt(j))return j;
        int limit=first+capacity;
        for(int j=limit;j>first;j--)if(!connected(j-1))return j;
        // Even a single group is wider than the viewport. Keep both fragments
        // playable, avoiding a lone last note wherever the width permits.
        for(int j=limit+1;j<=tight;j++)if(j==n||!connected(j-1))return j;
        return capacity>=3&&(limit+1==n||!connected(limit))?limit-1:limit;
    }
    int rows() { return data==null?0:count; }
    int line(int i){return lineOf[ScoreData.bound(i,0,lineOf.length-1)];}
    float staff(int r) { return r*row+top; }
    float x(int i) {return edges[i]+widths[i]*.5f;}
    int hit(float px,float py) {
        int r=ScoreData.bound((int)(py/row),0,rows()-1);
        int lo=starts[r],hi=starts[r+1]-1;
        while(lo<hi){int mid=(lo+hi)>>>1;if(px<edges[mid+1])hi=mid;else lo=mid+1;}
        return lo;
    }
    float headY(int i){return staff(line(i))+(8-data.notes.get(i).step)*5;}
    boolean onHead(int i,float px,float py,float radius){
        return Math.abs(px-x(i))<=Math.min(widths[i]*.47f,radius)
                && Math.abs(py-headY(i))<=radius;
    }
    private void pen(int color,float width) {
        p.setColor(color);p.setStyle(width==0?Paint.Style.FILL:Paint.Style.STROKE);p.setStrokeWidth(width);
    }
    private void label(Canvas c,String text,float x,float y,int color,float size) {
        pen(color,0);p.setTextSize(size);c.drawText(text,x,y,p);
    }
    private void clef(Canvas c,float y,int r) {
        c.save(); c.translate(25,y);
        pen(INK,2.2f);
        path.reset(); path.moveTo(1,37); path.cubicTo(-14,29,2,15,10,26);
        path.cubicTo(21,43,-12,50,-13,30); path.cubicTo(-14,15,17,4,5,-17);
        path.cubicTo(-8,-8,4,22,6,50); path.cubicTo(7,62,-10,59,-6,51);
        c.drawPath(path,p);pen(INK,0);c.drawCircle(-5,51,3,p);c.restore();
        for(int i=0;i<Math.abs(data.fifths);i++) {
            boolean sharp=data.fifths>0;
            int step=sharp?SHARP[i]:FLAT[i];
            accidental(c,sharp?1:-1,49+i*10,y+(8-step)*5,INK);
        }
        if(r==0){
            label(c,String.valueOf(data.beats),left(0)-15,y+17,INK,18);
            label(c,String.valueOf(data.unit),left(0)-15,y+37,INK,18);
        }
    }
    // Vector marks avoid missing musical glyphs on some Android system fonts.
    private void accidental(Canvas c,int type,float x,float y,int color) {
        pen(color,1.35f);
        if(type==-1) {
            path.reset();path.moveTo(x-2,y-12);path.lineTo(x-2,y+4);
            path.cubicTo(x+8,y-2,x+2,y-7,x-2,y-2);c.drawPath(path,p);return;
        }
        c.drawLine(x-2,y-8,x-2,y+(type==1?9:4),p);
        c.drawLine(x+2,y-(type==1?9:4),x+2,y+8,p);
        pen(color,2.1f);
        int w=type==1?4:2;
        c.drawLine(x-w,y-2,x+w,y-4,p);c.drawLine(x-w,y+4,x+w,y+2,p);
    }
    void draw(Canvas c,int first,int end,int cursor,int a,int b,Stroke current) {
        for(int r=first;r<end;r++) {
            float base=r*row,y=staff(r);
            int start=starts[r],limit=starts[r+1];
            if(a>=0 && a<limit && b>=start) {
                float l=edges[Math.max(a,start)],h=edgeAfter(Math.min(b,limit-1));
                pen(0xffecf7f3,0);c.drawRoundRect(l,base+2,h,base+row-2,8,8,p);
                pen(TEAL,2);c.drawLine(l,base+row-4,h,base+row-4,p);
            }
            if(cursor>=start && cursor<limit) {
                float l=edges[cursor],cell=widths[cursor];
                pen(0xffd7f3eb,0);c.drawRoundRect(l,base+5,l+cell,base+row-6,8,8,p);
                pen(TEAL,2);c.drawLine(l+5,base+row-7,l+cell-5,base+row-7,p);
            }
            float endOfStaff=endX(r);
            pen(0xff82909a,.9f);
            for(int j=0;j<5;j++)c.drawLine(9,y+j*10,endOfStaff,y+j*10,p);
            if(barAt(start))c.drawLine(9,y,9,y+40,p);
            // A viewport, excerpt or system break is not a musical barline.
            if(limit==data.notes.size()){
                pen(INK,1.2f);c.drawLine(endOfStaff-5,y,endOfStaff-5,y+40,p);
                pen(INK,3.1f);c.drawLine(endOfStaff,y,endOfStaff,y+40,p);
            }else if(barAt(limit)){
                pen(INK,1.25f);c.drawLine(endOfStaff,y,endOfStaff,y+40,p);
            }
            clef(c,y,r);
            for(int i=start;i<limit;){
                int last=beamEnd(i,limit);
                if(barAt(i)) {
                    float line=edges[i];
                    if(i>start){pen(INK,1.25f);c.drawLine(line,y,line,y+40,p);}
                    label(c,String.valueOf(data.notes.get(i).bar+1),i==start?19:line,y-(i==start||cellNarrow(i)?23:11),0xff607981,10);
                }
                if(last>i)group.place(i,last,cursor);
                for(int j=i;j<=last;j++){
                    if(focusFirst<0 && (j==a || j==b))label(c,j==a?(a==b?"AB":"A"):"B",x(j)-15,base+15,GOLD,10);
                    drawNote(c,shown(j,cursor),x(j),y,base,j==cursor,widths[j],last>i);
                }
                if(last>i)group.draw(c,i,last,y,cursor);
                i=last+1;
            }
            // A tie joins two equal pitches. Keep its ink close to the heads,
            // separate from the longer teal bowing slur below the system.
            for(int k=start;k<limit;k++){
                Note note=data.notes.get(k);float head=headY(k);
                if(k==start&&k>0&&data.notes.get(k-1).tie)
                    tie(c,left(r)-2,x(k)-4,head,note.step);
                if(note.tie)tie(c,x(k)+4,k+1<limit?x(k+1)-4:endOfStaff,head,note.step);
            }
            // Draw one continuous arc for each run, carrying it across line/page breaks.
            int i=start;
            while(i<limit) {
                boolean carry=i==start && i>0 && data.notes.get(i-1).slur;
                int j=i;
                while(j<limit && data.notes.get(j).slur)j++;
                if(carry || j!=i) {
                    float l=carry?left(r):x(i),h=j==limit?endOfStaff:x(j),sy=base+row-32;
                    pen(TEAL,1.5f);path.reset();path.moveTo(l,sy);
                    path.quadTo((l+h)/2,sy+14,h,sy);c.drawPath(path,p);
                }
                i=j+1;
            }
        }
        for(Stroke stroke:data.ink)drawStroke(c,stroke,first,end);
        if(current!=null)drawStroke(c,current,first,end);
    }
    private void tie(Canvas c,float x1,float x2,float y,int step){
        if(x2<=x1)return;
        int dir=step>=4?-1:1;float base=y+dir*5;
        path.reset();path.moveTo(x1,base);path.quadTo((x1+x2)/2,base+dir*Math.min(12,(x2-x1)*.45f),x2,base);
        pen(INK,1.5f);c.drawPath(path,p);
    }
    private void drawStroke(Canvas c,Stroke s,int first,int end) {
        int r=line(s.anchor);
        if(s.anchor<starts[0] || s.anchor>=starts[count] || r<first || r>=end || s.xy.isEmpty())return;
        float x=x(s.anchor),y=staff(r);
        pen(0xffb63a46,2.1f);
        if(s.xy.size()==2) {pen(0xffb63a46,0);c.drawCircle(x+s.xy.get(0),y+s.xy.get(1),1.5f,p);return;}
        path.reset();path.moveTo(x+s.xy.get(0),y+s.xy.get(1));
        for(int i=2;i<s.xy.size();i+=2)path.lineTo(x+s.xy.get(i),y+s.xy.get(i+1));
        c.drawPath(path,p);
    }
    private Note shown(int i,int cursor){return i==cursor&&preview!=null?preview:data.notes.get(i);}
    private static final float STEM_X=5.7f,BEAM=4.3f,SECOND=7.6f;
    // One scratch geometry per page; the cursor can move a pitch without
    // rebuilding the layout or changing the prepared musical grouping.
    private final Beam group=new Beam();
    private final class Beam {
        int dir;
        float x1,x2,y1,y2,slope,above,below;
        float stem(int i){return x(i)-dir*STEM_X;}
        float edge(float x){return y1+(x-x1)*slope;}
        void place(int first,int last,int cursor){
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE,sum=0;
            above=23;below=12;
            for(int i=first;i<=last;i++){
                Note n=shown(i,cursor);
                low=Math.min(low,n.step);high=Math.max(high,n.step);sum+=n.step-4;
                if(n.finger>=0||n.position>0)above=Math.max(above,40);
                if(n.triplet())above=55;
                if(n.region>0)below=Math.max(below,26);
                if(n.slur||i>0&&data.notes.get(i-1).slur)below=38;
            }
            // Outer notes decide the common stem direction; use the group's
            // center of gravity to resolve symmetric intervals.
            dir=low+high>8||low+high==8&&sum>=0?1:-1;
            x1=stem(first);x2=stem(last);
            float span=x2-x1,limit=Math.min(10,span*.19f);
            float rise=(shown(first,cursor).step-shown(last,cursor).step)*2.4f;
            slope=Math.max(-limit,Math.min(limit,rise))/span;
            // Fit the beam to the closest note, keeping secondary beams clear
            // of heads, and take stems at least as far as the middle staff line.
            float reach=Float.NEGATIVE_INFINITY;
            for(int i=first;i<=last;i++){
                Note n=shown(i,cursor);
                float y=(8-n.step)*5;
                float outer=Math.max(20*dir,y*dir+(levels(n)==2?32:29));
                reach=Math.max(reach,outer-dir*(stem(i)-x1)*slope);
            }
            y1=dir*reach;y2=edge(x2);
        }
        void strip(Canvas c,float start,float end,float staff,float offset){
            float l=start-.8f,r=end+.8f;
            float a=staff+edge(l)-dir*offset,b=staff+edge(r)-dir*offset;
            pen(INK,0);path.reset();path.moveTo(l,a);path.lineTo(r,b);
            path.lineTo(r,b-dir*BEAM);path.lineTo(l,a-dir*BEAM);path.close();c.drawPath(path,p);
        }
        void draw(Canvas c,int first,int last,float staff,int cursor){
            for(int i=first;i<=last;i++){
                float x=stem(i),y=staff+(8-shown(i,cursor).step)*5;
                pen(i==cursor?TEAL:INK,1.6f);c.drawLine(x,y,x,staff+edge(x)-dir,p);
            }
            strip(c,x1,x2,staff,0);
            for(int i=first;i<=last;i++){
                if(levels(data.notes.get(i))<2)continue;
                int j=i;
                while(j<last&&levels(data.notes.get(j+1))==2)j++;
                if(j>i)strip(c,stem(i),stem(j),staff,SECOND);
                else {
                    // A lone sixteenth among eighths has a short inward hook.
                    float x=stem(i),hook=Math.min(13,(x2-x1)/(last-first)*.35f);
                    boolean back=i==last||i>first&&data.notes.get(i-1).dotted();
                    strip(c,back?x-hook:x,back?x:x+hook,staff,SECOND);
                }
                i=j;
            }
        }
    }
    private void drawNote(Canvas c,Note n,float x,float staff,float base,boolean active,float cell,boolean beamed) {
        int color=active?TEAL:INK,len=n.base(),s=n.step;
        float y=staff+(8-s)*5;
        if(n.triplet())label(c,"3",x,base+50,INK,12);
        if(n.dotted()){pen(color,0);c.drawCircle(x+11,y-((s&1)==0?5:0),2,p);}
        if(n.pitch==0){rest(c,x,staff,len,color);return;}
        pen(color,1.2f);
        for(int j=10;j<=s;j+=2)c.drawLine(x-9,staff+(8-j)*5,x+9,staff+(8-j)*5,p);
        for(int j=-2;j>=s;j-=2)c.drawLine(x-9,staff+(8-j)*5,x+9,staff+(8-j)*5,p);
        if(n.accidental!=0)accidental(c,n.accidental,x-14,y,color);
        c.save();c.rotate(-20,x,y);pen(color,len>=24?2:0);
        c.drawOval(x-6.4f,y-4.1f,x+6.4f,y+4.1f,p);c.restore();
        if(len<48&&!beamed) {
            int dir=s>=4?1:-1;
            float sx=x-dir*STEM_X,sy=y+dir*29;
            pen(color,1.6f);c.drawLine(sx,y,sx,sy,p);
            for(int j=0;j<(len<=3?2:len<=6?1:0);j++) {
                float y0=sy-dir*j*7;
                path.reset();path.moveTo(sx,y0);path.cubicTo(sx+3,y0-dir*8,sx+13,y0-dir*8,sx+8,y0-dir*17);
                pen(color,2.3f);c.drawPath(path,p);
            }
        }
        if(n.finger>=0)label(c,String.valueOf(n.finger),x+(n.position==0?0:10),base+34,TEAL,13);
        if(n.position>0)label(c,ScoreData.POSITIONS[n.position],x-(n.finger>=0?7:0),base+34,INK,12);
        if(n.region>0){
            String region=Lang.title(ScoreData.REGIONS[n.region]);
            // The English label can be wider than a dense note cell in the score or PDF.
            p.setTextSize(11);
            float width=p.measureText(region);
            label(c,region,x,base+row-11,GOLD,width>cell-4?11*(cell-4)/width:11);
        }
        if(n.bow!=0) {
            pen(GOLD,1.9f);float b=base+9;
            path.reset();
            if(n.bow==1){path.moveTo(x-5,b+9);path.lineTo(x-5,b);path.lineTo(x+5,b);path.lineTo(x+5,b+9);}
            else {path.moveTo(x-5,b);path.lineTo(x,b+10);path.lineTo(x+5,b);}
            c.drawPath(path,p);
        }
    }
    private void rest(Canvas c,float x,float y,int length,int color) {
        if(length>=24) {
            float t=y+(length>=48?10:15);
            pen(color,0);c.drawRect(x-6,t,x+6,t+5,p);
        } else if(length>=12) {
            pen(color,2.8f);path.reset();path.moveTo(x-3,y+6);path.lineTo(x+4,y+15);
            path.lineTo(x-3,y+21);path.lineTo(x+4,y+28);path.quadTo(x-8,y+24,x-2,y+34);c.drawPath(path,p);
        } else {
            pen(color,1.8f);c.drawLine(x+5,y+10,x-2,y+32,p);
            for(int i=0;i<(length<=3?2:1);i++) {
                float px=x-i*3,py=y+12+i*8;
                pen(color,0);c.drawCircle(px-3,py,2.8f,p);
                pen(color,1.6f);path.reset();path.moveTo(px-4,py+1);path.quadTo(px,py+7,px+5,py-2);c.drawPath(path,p);
            }
        }
    }
    private static final float PRINT_SCALE=.64f;
    private int perPage() {return Math.max(1,(int)(742/(PRINT_SCALE*row)));}
    int pageCount() {return (rows()+perPage()-1)/perPage();}
    void printPage(Canvas c,String title,int n) {
        c.save();c.clipRect(30,12,565,53);
        label(c,title==null?"ViolinMate":title,297,38,INK,16);c.restore();
        label(c,"ViolinMate    ·    "+(n+1)+" / "+pageCount(),297,821,TEAL,10);
        c.save();c.clipRect(20,53,575,802);c.translate(30,55);c.scale(PRINT_SCALE,PRINT_SCALE);
        int first=n*perPage();
        c.translate(0,-first*row);
        draw(c,first,Math.min(rows(),first+perPage()),-1,-1,-1,null);
        c.restore();
    }
    static void export(ScoreData score,OutputStream out,String title) throws IOException {
        ScorePage page=new ScorePage();page.layout(score,835);
        PdfDocument doc=new PdfDocument();
        try {
            for(int n=0;n<page.pageCount();n++) {
                PdfDocument.Page sheet=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,n+1).create());
                try {page.printPage(sheet.getCanvas(),title,n);}
                finally {doc.finishPage(sheet);}
            }
            doc.writeTo(out);
        } finally {doc.close();}
    }
}
