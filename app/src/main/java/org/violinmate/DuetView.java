package org.violinmate;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.function.IntConsumer;
import static org.violinmate.Lang.tr;

/** Read-only ensemble score. One column per onset, not per note or per staff.
 * All horizontal coordinates (including hit tests and playback) share this grid.
 * Like ScorePage, a staff space is 10 units; y grows down the page. */
final class DuetView extends View {
    private static final int INK=0xff203543,LINE=0xff82909a,TEAL=0xff007d72,GOLD=0xffa25b22;
    private static final int[] SHARP={8,5,9,6,3,7,4},FLAT={4,7,3,6,2,5,1};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float density;
    private final int slop;
    private final ArrayList<Column> columns=new ArrayList<>();
    private final ArrayList<SystemRow> rows=new ArrayList<>();
    private Duet duet;
    private int display,spacing,firstStaff,lastStaff,tick,from=-1,to=-1;
    private float scale=1,origin,content,downX,downY;
    private int scrollStart;
    private boolean drag,follow;
    IntConsumer onSeek;

    DuetView(Context c){
        super(c);
        density=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        setBackgroundColor(Color.WHITE);setClickable(true);
        paint.setTextAlign(Paint.Align.CENTER);
    }

    void bind(Duet d,int mode,int spacingMode){
        if(duet==d&&display==mode&&spacing==spacingMode)return;
        if(duet!=d){tick=0;from=to=-1;}
        boolean rebuild=duet!=d||display!=mode;
        duet=d;display=mode;spacing=spacingMode;
        firstStaff=mode==3?2:0;lastStaff=mode==1?1:2;
        setContentDescription(mode==1?tr("钢琴双手谱","Piano grand staff"):mode==3?
                tr("小提琴分谱","Violin part"):tr("钢琴与小提琴总谱","Piano and violin score"));
        if(rebuild)collect();
        rows.clear();follow=true;requestLayout();invalidate();
    }
    void position(int absoluteTick){
        if(tick==absoluteTick)return;
        int old=lineAt(tick);tick=absoluteTick;
        if(tick>=0&&!drag&&lineAt(tick)!=old)reveal();
        invalidate();
    }
    void range(int startTick,int endTick){
        if(startTick<0||endTick<=startTick)startTick=endTick=-1;
        if(from==startTick&&to==endTick)return;
        from=startTick;to=endTick;invalidate();
    }

    private static final class Column {
        final int tick,bar;
        final Chord[] staff=new Chord[3];
        float width,left,x,right;
        Column(int time,int number){tick=time;bar=number;}
    }
    private static final class Chord {
        final Column column;
        final ArrayList<ScoreData.Note> heads=new ArrayList<>(1);
        Chord next,prev;
        int low,high,level,dir;
        float x,stemX,beamY,lane;
        boolean beam,slur,fullRest,linked,beamLeft,beamRight;
        Chord(Column column){this.column=column;}
        ScoreData.Note note(){return heads.get(0);}
        boolean rest(){return note().pitch==0;}
        void prepare(int staff,boolean whole){
            // E4 is step 0 in ScoreData; the bass clef's bottom line is G2.
            if(staff==1)for(ScoreData.Note n:heads)if(n.pitch!=0)n.step+=12;
            heads.sort((a,b)->Integer.compare(a.step,b.step));
            low=note().step;high=heads.get(heads.size()-1).step;
            dir=low+high>=8?1:-1;
            level=rest()?0:note().base()<=3?2:note().base()<=6?1:0;
            fullRest=rest()&&whole;
        }
    }
    private static final class SystemRow {
        int first,end,startTick,endTick;
        float top,bottom,right,header;
        final float[] staff=new float[3],slurY=new float[3];
    }

    // Build one spelling context per staff. A chord's additional pitches do not
    // consume clock time: explicit bar boundaries, never accumulated durations,
    // determine accidental resets and the grid used below.
    private void collect(){
        columns.clear();
        if(duet==null||duet.bars.length<2)return;
        ScoreData[] parts={new ScoreData(),new ScoreData(),new ScoreData()};
        Chord[] previous=new Chord[3];
        for(ScoreData part:parts)part.meter(duet.beats,duet.unit,duet.fifths);
        int event=0,violinIndex=0;
        for(int bar=0;bar+1<duet.bars.length;bar++){
            int start=duet.bars[bar],end=duet.bars[bar+1],present=0;
            Column first=new Column(start,bar),col=first;columns.add(first);
            while(event<duet.events.size()&&duet.events.get(event).tick<end){
                Duet.Event e=duet.events.get(event++);int s=e.staff;
                if(s<firstStaff||s>lastStaff||e.tick<start)continue;
                if(e.tick!=col.tick){col=new Column(e.tick,bar);columns.add(col);}
                Chord chord=col.staff[s];
                if(chord==null){
                    chord=col.staff[s]=new Chord(col);
                    chord.prev=previous[s];if(previous[s]!=null)previous[s].next=chord;
                    previous[s]=chord;
                }
                // A sounding voice wins over a simultaneous rest in another voice.
                if(!chord.heads.isEmpty()&&e.pitch==0)continue;
                if(!chord.heads.isEmpty()&&chord.rest())chord.heads.clear();
                ScoreData.Note n=new ScoreData.Note(e.pitch);n.ticks=e.duration;n.tie=e.tie;
                if(s==2&&duet.violin.notes!=null&&violinIndex<duet.violin.notes.length){
                    int[] row=duet.violin.notes[violinIndex++];
                    if(row.length>=7&&row[0]==e.pitch&&row[1]==e.duration){
                        ScoreData.Note src=new ScoreData.Note(row);n.bow=src.bow;n.finger=src.finger;n.position=src.position;
                    }
                }
                n.boundary=(present&(1<<s))==0?1:-1;present|=1<<s;
                chord.beam|=e.beam;chord.slur|=e.slur;
                chord.heads.add(n);parts[s].notes.add(n);
            }
            for(int s=firstStaff;s<=lastStaff;s++)if((present&(1<<s))==0){
                Chord rest=first.staff[s]=new Chord(first);ScoreData.Note n=new ScoreData.Note(0);
                n.ticks=end-start;n.step=4;rest.heads.add(n);previous[s]=null;
            }
        }
        for(int s=firstStaff;s<=lastStaff;s++)parts[s].prepare();
        for(Column col:columns)for(int s=firstStaff;s<=lastStaff;s++){
            Chord chord=col.staff[s];if(chord==null)continue;
            chord.prepare(s,col.tick==duet.bars[col.bar]&&chord.note().ticks>=duet.bars[col.bar+1]-col.tick);
        }
    }

    private int endTick(int i){return i<columns.size()?columns.get(i).tick:duet.length();}
    private boolean boundary(int i){return i==0||i==columns.size()||columns.get(i-1).bar!=columns.get(i).bar;}
    private void widths(float base){
        for(int i=0;i<columns.size();i++){
            Column col=columns.get(i);int delta=endTick(i+1)-col.tick;
            float w=base*(delta>=24?2.2f:delta>=12?1.52f:delta>=6?1.12f:1);
            for(Chord chord:col.staff)if(chord!=null){
                int signs=0;boolean second=false;
                for(int j=0;j<chord.heads.size();j++){
                    ScoreData.Note n=chord.heads.get(j);if(n.accidental!=0)signs++;
                    if(j>0&&n.step-chord.heads.get(j-1).step<=1)second=true;
                }
                float required=18+(second?19:0)+(chord.note().dotted()?9:0);
                if(signs>0)required+=20+Math.min(2,signs-1)*16;
                if(chord.level>0&&!chord.beam&&(chord.prev==null||!chord.prev.beam))required=Math.max(required,31);
                w=Math.max(w,required);
            }
            col.width=w+(boundary(i)?4:0);
        }
    }
    // Prefer intact measures. Only a measure wider than a whole system may
    // wrap; choose a common beam boundary when the staves permit it.
    private int fit(int first,float room){
        float used=0;int lastBar=first,lastBeam=first,i=first;
        while(i<columns.size()&&used+columns.get(i).width<=room*1.045f){
            Column c=columns.get(i++);used+=c.width;
            if(boundary(i))lastBar=i;
            boolean joined=false;
            for(Chord chord:c.staff)if(chord!=null&&chord.beam)joined=true;
            if(!joined)lastBeam=i;
        }
        return lastBar>first?lastBar:lastBeam>first?lastBeam:Math.max(first+1,i);
    }
    private void layoutGrid(float width){
        rows.clear();content=0;
        for(int i=0;i<columns.size();){
            SystemRow row=new SystemRow();row.first=i;row.startTick=columns.get(i).tick;
            row.header=(display==3?52:62)+Math.abs(duet.fifths)*10+(i==0?23:0);
            float room=width-row.header-10;row.end=fit(i,room);row.endTick=endTick(row.end);
            float used=0;for(int j=i;j<row.end;j++)used+=columns.get(j).width;
            float stretch=Math.min(room/used,2.4f);float edge=row.header;
            if(i>0&&row.end==columns.size())stretch=Math.min(1.55f,stretch);
            for(;i<row.end;i++){
                Column c=columns.get(i);c.left=edge;edge+=stretch*c.width;c.right=edge;c.x=(edge+c.left)/2;
                for(Chord chord:c.staff)if(chord!=null){
                    chord.linked=chord.beamLeft=chord.beamRight=false;chord.x=c.x;chord.dir=chord.low+chord.high>=8?1:-1;
                }
            }
            row.right=edge;row.top=content;placeStaves(row);rows.add(row);content=row.bottom;
        }
    }
    private static float head(int step){return (8-step)*5;}
    private static boolean connects(Chord a,int end){
        return a.beam&&a.level>0&&a.next!=null&&a.next.level>0&&a.next.column.bar==a.column.bar
                &&a.next.column.tick<end&&a.column.tick+a.note().ticks==a.next.column.tick;
    }
    private void placeStaves(SystemRow row){
        float y=row.top+10;
        for(int s=firstStaff;s<=lastStaff;s++){
            float above=19,below=21;boolean slur=false;
            for(int i=row.first;i<row.end;i++){
                Column col=columns.get(i);Chord ch=col.staff[s];if(ch==null)continue;
                if(ch.fullRest){
                    int j=i+1;while(j<row.end&&!boundary(j))j++;
                    ch.x=(col.left+columns.get(j-1).right)/2;
                }
                if(!ch.linked&&connects(ch,row.endTick))placeBeam(ch,row.endTick);
                if(!ch.linked){ch.stemX=ch.x-ch.dir*5.7f;ch.beamY=head(ch.dir>0?ch.low:ch.high)+ch.dir*30;}
                float top=head(ch.high)-10,base=head(ch.low)+10;
                if(!ch.rest()&&ch.note().base()<48){top=Math.min(top,ch.beamY-3);base=Math.max(base,ch.beamY+3);}
                if(ch.slur||ch.prev!=null&&ch.prev.slur)slur=true;
                if(ch.note().finger>=0||ch.note().position>0||ch.note().bow!=0||ch.note().triplet()){
                    ch.lane=Math.min(-8,top-1);
                    top=ch.lane-12-(ch.note().bow!=0&&(ch.note().finger>=0||ch.note().position>0)?13:0);
                }
                above=Math.max(above,-top);below=Math.max(below,base-40);
            }
            y+=above;row.staff[s]=y;
            row.slurY[s]=y+40+below-10;
            y+=40+below+(slur?12:6);
        }
        row.bottom=y+7;
    }
    private void placeBeam(Chord first,int end){
        Chord last=first;int high=first.high,low=first.low;
        while(connects(last,end)){last=last.next;low=Math.min(low,last.low);high=Math.max(high,last.high);}
        int dir=low+high>=8?1:-1;
        float span=last.x-first.x,limit=Math.min(10,span*.18f);
        float slope=Math.max(-limit,Math.min(limit,(first.low-last.low)*2.4f))/span;
        float base=Float.NEGATIVE_INFINITY;
        for(Chord a=first;;a=a.next){
            float reach=dir*head(dir>0?a.low:a.high)+(a.level>1?33:29);
            base=Math.max(base,Math.max(dir*20,reach)-dir*slope*(a.x-first.x));
            if(a==last)break;
        }
        for(Chord a=first;;a=a.next){
            a.linked=true;a.beamLeft=a!=first;a.beamRight=a!=last;a.dir=dir;a.stemX=a.x-dir*5.7f;a.beamY=dir*base+slope*(a.x-first.x);
            if(a==last)break;
        }
    }

    @Override protected void onMeasure(int ws,int hs){
        int width=resolveSize(Math.round(360*density),ws);
        int h=MeasureSpec.getMode(hs)==MeasureSpec.UNSPECIFIED?0:MeasureSpec.getSize(hs);
        int pad=getPaddingTop()+getPaddingBottom();float height=Math.max(0,h-pad);
        float inner=Math.max(1,width-getPaddingLeft()-getPaddingRight()),dp=inner/density;
        float cap=spacing==ScoreView.DENSE?.9f:spacing==ScoreView.COMPACT?1.04f:1.25f;
        // The combined view trades some size for a second visible system on
        // a landscape tablet. Keep 50 dp as the upper bound in every mode.
        if(display==2&&spacing!=ScoreView.ROOMY){
            float ceiling=spacing==ScoreView.DENSE?.82f:spacing==ScoreView.COMPACT?.91f:1.25f;
            cap=Math.min(ceiling,Math.max(.96f,height/density/685f));
        }
        scale=Math.min(inner/260f,density*Math.min(cap,Math.max(.94f,dp/770f)));
        widths(spacing==ScoreView.ROOMY?40:spacing==ScoreView.COMPACT?19.5f:spacing==ScoreView.DENSE?18:
                display==2?20.5f:dp>=720?24:dp>=500?26:28);
        layoutGrid(inner/scale);
        if(height>0&&!rows.isEmpty()){
            float highest=1;for(SystemRow r:rows)highest=Math.max(highest,r.bottom-r.top);
            if(highest*scale>height){
                // A short landscape window must still fit the entire grand staff.
                scale=height/highest;layoutGrid(inner/scale);
                for(SystemRow r:rows)scale=Math.min(scale,height/(r.bottom-r.top));
            }
        }
        setMeasuredDimension(width,resolveSize(pad+(int)Math.ceil(content*scale),hs));
        origin=getPaddingTop()+Math.max(0,(getMeasuredHeight()-pad-content*scale)/2);
        follow=true;
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){if(follow||changed)reveal();}
    private int lineAt(int time){
        if(rows.isEmpty()||time<0)return -1;
        int lo=0,hi=rows.size()-1;
        while(lo<hi){int mid=(lo+hi)>>>1;if(time>=rows.get(mid).endTick)lo=mid+1;else hi=mid;}
        return lo;
    }
    private int limit(){return Math.max(0,(int)Math.ceil(origin+content*scale)+getPaddingBottom()-getHeight());}
    private void scroll(int y){scrollTo(0,Math.max(0,Math.min(limit(),y)));}
    private void reveal(){
        follow=false;int line=lineAt(tick);
        if(line<0){scroll(0);return;}
        SystemRow r=rows.get(line);int y=getScrollY();
        float top=origin+r.top*scale-getPaddingTop(),bottom=origin+r.bottom*scale+getPaddingBottom();
        if(top<y||bottom>y+getHeight())y=Math.round(top);
        scroll(y);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                drag=false;scrollStart=getScrollY();downX=e.getX();downY=e.getY();return true;
            case MotionEvent.ACTION_POINTER_DOWN:drag=true;return true;
            case MotionEvent.ACTION_MOVE:
                if(Math.abs(e.getY()-downY)>slop||Math.abs(e.getX()-downX)>slop)drag=true;
                if(drag)scroll(Math.round(scrollStart+downY-e.getY()));return true;
            case MotionEvent.ACTION_UP:
                if(!drag&&Math.abs(e.getX()-downX)<=slop&&Math.abs(e.getY()-downY)<=slop){
                    seek((e.getX()-getPaddingLeft())/scale,(e.getY()+getScrollY()-origin)/scale);performClick();
                }
                drag=false;return true;
            case MotionEvent.ACTION_CANCEL:drag=false;return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
    private void seek(float x,float y){
        if(onSeek==null||y<0||y>=content)return;
        for(SystemRow row:rows)if(y<row.bottom){
            if(x<row.header||x>row.right)return;
            for(int i=row.first;i<row.end;i++){
                Column col=columns.get(i);
                for(int s=firstStaff;s<=lastStaff;s++){
                    Chord a=col.staff[s];
                    if(a!=null&&a.fullRest&&Math.abs(x-a.x)<10&&Math.abs(y-row.staff[s]-13)<13){
                        onSeek.accept(col.tick);return;
                    }
                }
                if(x<=col.right){onSeek.accept(col.tick);return;}
            }
            return;
        }
    }

    private void pen(int color,float width){
        paint.setColor(color);paint.setStyle(width==0?Paint.Style.FILL:Paint.Style.STROKE);paint.setStrokeWidth(width);
    }
    private void line(Canvas c,float x,float y,float xx,float yy){c.drawLine(x,y,xx,yy,paint);}
    private void label(Canvas c,String value,float x,float y,int color,float size){
        pen(color,0);paint.setTextSize(size);c.drawText(value,x,y,paint);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);if(rows.isEmpty())return;
        c.save();c.clipRect(getPaddingLeft(),getScrollY()+getPaddingTop(),getWidth()-getPaddingRight(),getScrollY()+getHeight()-getPaddingBottom());
        c.translate(getPaddingLeft(),origin);c.scale(scale,scale);
        float top=(getScrollY()-origin)/scale,bottom=top+getHeight()/scale;
        for(SystemRow row:rows){
            if(row.bottom<top)continue;if(row.top>bottom)break;
            drawRow(c,row);
        }
        c.restore();
    }
    private float edge(SystemRow row,int time){
        if(time<=row.startTick)return row.header;if(time>=row.endTick)return row.right;
        for(int i=row.first;i<row.end;i++){
            Column col=columns.get(i);int end=endTick(i+1);
            if(time<end)return col.left+(col.right-col.left)*(time-col.tick)/(end-col.tick);
        }
        return row.right;
    }
    private void drawRow(Canvas c,SystemRow row){
        float top=row.top+4,base=row.bottom-4,staffTop=row.staff[firstStaff],staffEnd=row.staff[lastStaff]+40;
        if(from<row.endTick&&to>row.startTick){
            float l=edge(row,from),r=edge(row,to);pen(0xffecf7f3,0);c.drawRoundRect(l,top,r,base,7,7,paint);
            pen(TEAL,1.8f);line(c,l,base,r,base);
        }
        boolean current=tick>=row.startTick&&tick<row.endTick;
        int active=-1;
        if(current){
            int bar=duet.bar(tick);float l=edge(row,duet.bars[bar]),r=edge(row,duet.bars[bar+1]);
            pen(0xffd7f3eb,0);c.drawRoundRect(l,top+2,r,base-3,8,8,paint);
            pen(TEAL,2);line(c,l+4,base-3,r-4,base-3);
            for(int i=row.first;i<row.end&&columns.get(i).tick<=tick;i++)active=i;
        }
        float left=display==3?9:19;
        pen(INK,1.15f);line(c,left,staffTop,left,staffEnd);
        if(display!=3)brace(c,left-3,staffTop,row.staff[1]+40);
        for(int s=firstStaff;s<=lastStaff;s++){
            float y=row.staff[s];pen(LINE,.9f);
            for(int i=0;i<5;i++)line(c,left,y+i*10,row.right,y+i*10);
            clef(c,left+17,y,s==1,row.first==0);
        }
        for(int i=row.first;i<row.end;i++){
            Column col=columns.get(i);
            if(boundary(i)){
                if(i>row.first){pen(INK,1.2f);line(c,col.left,staffTop,col.left,staffEnd);}
                label(c,String.valueOf(col.bar+1),col.left+4,top+10,0xff55726e,11);
            }
            for(int s=firstStaff;s<=lastStaff;s++){
                Chord ch=col.staff[s];if(ch!=null)drawChord(c,row,ch,s,i==active?TEAL:INK);
            }
        }
        if(boundary(row.end)){
            if(row.end==columns.size()){
                pen(INK,1.1f);line(c,row.right-5,staffTop,row.right-5,staffEnd);pen(INK,3.1f);
            }else pen(INK,1.2f);
            line(c,row.right,staffTop,row.right,staffEnd);
        }
        if(current){float x=edge(row,tick);pen(TEAL,1.6f);line(c,x,top+14,x,base-4);}
    }
    private void brace(Canvas c,float x,float top,float end){
        float mid=(top+end)/2;pen(INK,0);path.reset();path.moveTo(x,top);
        path.cubicTo(x-14,top+12,x+4,mid-9,x-11,mid);
        path.cubicTo(x+4,mid+9,x-14,end-12,x,end);
        path.cubicTo(x-9,end-14,x+6,mid+8,x-7,mid);
        path.cubicTo(x+6,mid-8,x-9,top+14,x,top);c.drawPath(path,paint);
    }
    // Vector shapes use the same coordinates as ScorePage instead of relying
    // on the presence of a particular music font on the device.
    private void clef(Canvas c,float x,float y,boolean bass,boolean first){
        c.save();c.translate(x,y);pen(INK,2.2f);path.reset();
        if(bass){
            path.moveTo(-10,12);path.cubicTo(-13,-3,8,-2,6,12);path.cubicTo(5,22,-4,28,-12,32);
            c.drawPath(path,paint);pen(INK,0);c.drawCircle(-8,12,3.6f,paint);
            c.drawCircle(11,5,1.7f,paint);c.drawCircle(11,15,1.7f,paint);
        }else{
            path.moveTo(1,37);path.cubicTo(-14,29,2,15,10,26);
            path.cubicTo(21,43,-12,50,-13,30);path.cubicTo(-14,15,17,4,5,-17);
            path.cubicTo(-8,-8,4,22,6,50);path.cubicTo(7,62,-10,59,-6,51);
            c.drawPath(path,paint);pen(INK,0);c.drawCircle(-5,51,3,paint);
        }
        c.restore();
        for(int i=0;i<Math.abs(duet.fifths);i++){
            boolean sharp=duet.fifths>0;int step=(sharp?SHARP[i]:FLAT[i])-(bass?2:0);
            accidental(c,sharp?1:-1,x+22+i*10,y+head(step),INK);
        }
        if(first){
            float meter=x+34+Math.abs(duet.fifths)*10;
            label(c,String.valueOf(duet.beats),meter,y+17,INK,18);label(c,String.valueOf(duet.unit),meter,y+37,INK,18);
        }
    }
    private void accidental(Canvas c,int type,float x,float y,int color){
        pen(color,1.35f);
        if(type==-1){
            path.reset();path.moveTo(x-2,y-12);path.lineTo(x-2,y+4);
            path.cubicTo(x+8,y-2,x+2,y-7,x-2,y-2);c.drawPath(path,paint);return;
        }
        line(c,x-2,y-8,x-2,y+(type==1?9:4));line(c,x+2,y-(type==1?9:4),x+2,y+8);
        pen(color,2.1f);float w=type==1?4:2;line(c,x-w,y-2,x+w,y-4);line(c,x-w,y+4,x+w,y+2);
    }
    private void rest(Canvas c,float x,float y,int len,int color){
        if(len>=24){float t=y+(len>=48?10:15);pen(color,0);c.drawRect(x-6,t,x+6,t+5,paint);}
        else if(len>=12){
            pen(color,2.8f);path.reset();path.moveTo(x-3,y+6);path.lineTo(x+4,y+15);
            path.lineTo(x-3,y+21);path.lineTo(x+4,y+28);path.quadTo(x-8,y+24,x-2,y+34);c.drawPath(path,paint);
        }else{
            pen(color,1.8f);line(c,x+5,y+10,x-2,y+32);
            for(int i=0;i<(len<=3?2:1);i++){
                float l=x-i*3,t=y+12+i*8;pen(color,0);c.drawCircle(l-3,t,2.8f,paint);
                pen(color,1.6f);path.reset();path.moveTo(l-4,t+1);path.quadTo(l,t+7,l+5,t-2);c.drawPath(path,paint);
            }
        }
    }
    private void drawChord(Canvas c,SystemRow row,Chord a,int staff,int color){
        float y=row.staff[staff],x=a.x;ScoreData.Note n=a.note();
        if(a.rest()){
            rest(c,x,y,a.fullRest?48:n.base(),color);
            if(n.dotted()&&!a.fullRest){pen(color,0);c.drawCircle(x+11,y+15,2,paint);}return;
        }
        boolean shifted=false;int signs=0;
        for(int i=0;i<a.heads.size();i++){
            ScoreData.Note h=a.heads.get(i);int step=h.step;
            shifted=i>0&&!shifted&&step-a.heads.get(i-1).step<=1;
            float hx=x+(shifted?-a.dir*11:0),hy=y+head(step);
            pen(color,1.2f);
            for(int j=10;j<=step;j+=2)line(c,hx-9,y+head(j),hx+9,y+head(j));
            for(int j=-2;j>=step;j-=2)line(c,hx-9,y+head(j),hx+9,y+head(j));
            if(h.accidental!=0)accidental(c,h.accidental,Math.min(hx,x)-14-8*(signs++%3),hy,color);
            c.save();c.rotate(-20,hx,hy);pen(color,h.base()>=24?2:0);c.drawOval(hx-6.4f,hy-4.1f,hx+6.4f,hy+4.1f,paint);c.restore();
            if(h.dotted()){pen(color,0);c.drawCircle(hx+11,hy-((step&1)==0?5:0),2,paint);}
            if(h.tie&&a.next!=null)arc(c,hx+5,a.next.column.tick>=row.endTick?row.right:a.next.x-5,hy,step>=4?-1:1,INK);
            if(a.prev!=null&&a.prev.column.tick<row.startTick)for(ScoreData.Note prev:a.prev.heads)
                if(prev.tie&&h.pitch==prev.pitch)arc(c,row.header,hx-5,hy,step>=4?-1:1,INK);
        }
        if(n.base()<48)stem(c,a,y,color);
        float lane=y+a.lane;
        if(n.finger>=0)label(c,String.valueOf(n.finger),x,lane,TEAL,12);
        if(n.position>0)label(c,ScoreData.POSITIONS[n.position],x-(n.finger>=0?10:0),lane,INK,10);
        if(n.bow!=0){
            float b=lane-(n.finger>=0||n.position>0?13:0);pen(GOLD,1.7f);path.reset();
            if(n.bow==1){path.moveTo(x-5,b);path.lineTo(x-5,b-8);path.lineTo(x+5,b-8);path.lineTo(x+5,b);}
            else{path.moveTo(x-5,b-9);path.lineTo(x,b);path.lineTo(x+5,b-9);}c.drawPath(path,paint);
        }
        if(n.triplet()&&(a.column.tick-duet.bars[a.column.bar])%(3*n.ticks)==n.ticks)label(c,"3",x+8,lane,INK,11);
        if(a.slur&&(a.prev==null||!a.prev.slur||a.prev.column.tick<row.startTick)){
            Chord last=a;while(last.slur&&last.next!=null&&last.next.column.tick<row.endTick)last=last.next;
            arc(c,a.prev!=null&&a.prev.slur?row.header:x,last.slur?row.right:last.x,row.slurY[staff],1,TEAL);
        }else if(!a.slur&&a.prev!=null&&a.prev.slur&&a.prev.column.tick<row.startTick)arc(c,row.header,x,row.slurY[staff],1,TEAL);
    }
    private void arc(Canvas c,float l,float r,float y,int dir,int color){
        if(r<=l)return;
        float base=y+dir*5;pen(color,1.45f);path.reset();path.moveTo(l,base);
        path.quadTo((l+r)/2,base+dir*Math.min(13,(r-l)*.45f),r,base);c.drawPath(path,paint);
    }
    private void stem(Canvas c,Chord a,float y,int color){
        float sx=a.stemX,sy=y+a.beamY;pen(color,1.6f);line(c,sx,y+head(a.dir>0?a.high:a.low),sx,sy);
        if(!a.linked){
            for(int i=0;i<a.level;i++){
                float t=sy-a.dir*i*7;path.reset();path.moveTo(sx,t);path.cubicTo(sx+3,t-a.dir*8,sx+13,t-a.dir*8,sx+8,t-a.dir*17);
                pen(color,2.3f);c.drawPath(path,paint);
            }
            return;
        }
        boolean right=a.beamRight,left=a.beamLeft;
        if(right)strip(c,a,a.next,y,0,1);
        if(a.level==2){
            if(right&&a.next.level==2)strip(c,a,a.next,y,7.5f,1);
            else if(!left||a.prev.level!=2){
                Chord b=right&&(!left||!a.prev.note().dotted())?a.next:a.prev;
                strip(c,a,b,y,7.5f,Math.min(.4f,12/Math.abs(b.stemX-sx)));
            }
        }
    }
    private void strip(Canvas c,Chord a,Chord b,float y,float offset,float portion){
        float x=a.stemX,t=y+a.beamY-a.dir*offset,xx=x+(b.stemX-x)*portion,tt=t+(b.beamY-a.beamY)*portion;
        pen(INK,0);path.reset();path.moveTo(x,t);path.lineTo(xx,tt);path.lineTo(xx,tt-4.3f*a.dir);
        path.lineTo(x,t-4.3f*a.dir);path.close();c.drawPath(path,paint);
    }
}
