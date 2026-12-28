package org.violinmate;

import static org.violinmate.Lang.tr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import java.util.Locale;

/** Open-string meter. The needle is clamped, but the Hz and cents readouts are not. */
final class TunerView extends View {
    private static final String[] NAME = {"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"};
    private static final int INK=0xff163b34, SUB=0xff46625c, OK=0xff006239, WARN=0xffa54f16;
    static final int SPAN=15, GREEN=5, CENTER=1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path pointer = new Path();
    private int target=69;
    private double cents;
    private boolean voiced;
    private String label, reading, detail, goal;

    TunerView(Context context) {
        super(context);
        update(0,0,440);
    }

    static String name(int midi) { return midi<=0?"—":NAME[midi%12]+(midi/12-1); }
    static double pitch(double hz,int reference) {
        return hz<=0 ? 0 : 69+12*Math.log(hz/reference)/Math.log(2);
    }
    static int nearestString(double midi) {
        // The strings are a perfect fifth apart. Bisect in cents, not Hz.
        return midi < 58.5 ? 55 : midi < 65.5 ? 62 : midi < 72.5 ? 69 : 76;
    }
    int target() { return target; }

    void update(double frequency,int fixed,int a4) {
        update(frequency,fixed,a4,tr("等待琴声", "Waiting for a note"));
    }
    void update(double hz,int fixed,int a4,String idle) {
        voiced=hz>0 && Double.isFinite(hz);
        double midi=voiced?pitch(hz,a4):0;
        if(fixed!=0)target=fixed;
        else if(voiced)target=nearestString(midi);
        // Avoid floating-point drift on the inclusive ±1, ±5 and ±15 boundaries.
        cents=voiced?Math.rint((midi-target)*1e8)/1e6:0;
        double error=Math.abs(cents);
        label=name(target);
        goal=String.format(Locale.ROOT,tr("目标 %.2f Hz", "Target %.2f Hz"),SampleBank.frequency(target,a4));
        reading=voiced?String.format(Locale.ROOT,tr("实测 %.1f Hz    %+.1f 音分", "Input %.1f Hz    %+.1f cents"),hz,cents):tr("实测 — Hz    — 音分", "Input — Hz    — cents");
        if(!voiced)detail=hz<0?tr("麦克风不可用", "Mic unavailable"):idle;
        else if(error<=CENTER)detail=tr("已对准中心", "On target");
        else if(error<=GREEN)detail=tr("音准良好", "In tune");
        else if(error>100)detail=cents<0?tr("偏低 · 请核对琴弦", "Flat · Check the string"):tr("偏高 · 请核对琴弦", "Sharp · Check the string");
        else detail=cents<0?tr("偏低 · 调高一点", "Flat · Tune up slightly"):tr("偏高 · 调低一点", "Sharp · Tune down slightly");
        setContentDescription(String.join(tr("，", ", "), label, goal, reading, detail));
        invalidate();
    }
    private void text(Canvas c,String s,float x,float y,int size,int color) {
        paint.setColor(color); paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(s,x,y,paint);
    }
    static float fraction(double cents) {
        return (float)(.5+Math.max(-SPAN,Math.min(SPAN,cents))/(2.0*SPAN));
    }
    @Override protected void onDraw(Canvas c) {
        float scale=Math.min(getWidth()/320f,getHeight()/206f);
        if(scale<=0)return;
        c.save();c.translate((getWidth()-320*scale)/2,(getHeight()-206*scale)/2);c.scale(scale,scale);
        boolean inTune=voiced&&Math.abs(cents)<=GREEN;
        int color=!voiced?SUB:inTune?OK:WARN;
        text(c,goal,160,16,13,SUB);
        paint.setFakeBoldText(true);text(c,label,160,53,38,INK);paint.setFakeBoldText(false);
        text(c,reading,160,75,15,INK);
        final int left=16, width=288, top=91, bottom=131;
        paint.setColor(0xffdfe9e6);box.set(left,top,left+width,bottom);c.drawRoundRect(box,7,7,paint);
        float low=left+width*fraction(-GREEN),high=left+width*fraction(GREEN);
        paint.setColor(inTune?0xff83e4a6:0xffa6ebbc);c.drawRect(low,top,high,bottom,paint);
        paint.setStrokeWidth(1.5f);paint.setColor(0xff26975c);
        c.drawLine(low,top,low,bottom,paint);c.drawLine(high,top,high,bottom,paint);
        for(int y=top;y<bottom;y+=7)c.drawLine(160,y,160,y+4,paint);
        paint.setStrokeWidth(1);
        for(int i=-SPAN;i<=SPAN;i++){
            float x=left+width*fraction(i);
            if(i!=0 && Math.abs(i)!=GREEN){
                int h=i%5==0?10:5;
                paint.setColor(0x88536e68);c.drawLine(x,111-h,x,111+h,paint);
            }
            if(i%5==0)text(c,(i>0?"+":"")+i,x,148,12,Math.abs(i)<=GREEN?OK:SUB);
        }
        if(voiced){
            float x=left+width*fraction(cents);
            paint.setColor(0xffffffff);paint.setStrokeWidth(7);c.drawLine(x,87,x,135,paint);
            paint.setColor(color);paint.setStrokeWidth(4);c.drawLine(x,87,x,135,paint);
            c.save();c.translate(x,87);
            if(Math.abs(cents)>SPAN)c.rotate(cents>0?-90:90);
            pointer.rewind();pointer.moveTo(-7,-5);pointer.lineTo(7,-5);pointer.lineTo(0,5);pointer.close();
            c.drawPath(pointer,paint);c.restore();
        }
        paint.setFakeBoldText(true);text(c,detail,160,173,17,color);paint.setFakeBoldText(false);
        text(c,tr("绿色区间 ±5 音分 · 中线为目标音高", "Green: ±5 cents · Center: target pitch"),160,195,12,SUB);
        c.restore();
    }
}
