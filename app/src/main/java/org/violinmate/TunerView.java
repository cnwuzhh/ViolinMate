package org.violinmate;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.Locale;

/** A ±50 cent meter. The reading is not clipped even when the needle is. */
final class TunerView extends View {
    private static final String[] NAME = {"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"};
    private static final int INK=0xff193737, OK=0xff007568, WARN=0xffa34318;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int target, reference;
    private double hz, cents;
    private String label="", reading="", detail="";

    TunerView(Context context) { super(context); }
    static String name(int midi) { return midi<=0?"—":NAME[midi%12]+(midi/12-1); }
    static double pitch(double hz,int reference) {
        return hz<=0 ? 0 : 69+12*Math.log(hz/reference)/Math.log(2);
    }
    void update(double frequency,int fixed,int a4) {
        hz=frequency;
        reference=a4;
        double midi=pitch(hz,a4);
        target=fixed==0?(int)Math.round(midi):fixed;
        cents=(midi-target)*100;
        label=target==0?"自动":name(target);
        reading=hz<0?"麦克风不可用":hz==0?"等待琴声":String.format(Locale.CHINA,"%.1f Hz   ·   %+.0f 音分",hz,cents);
        detail=hz<=0?"请稳定拉奏一根空弦":Math.abs(cents)<=5?"音准良好":cents<0?"偏低 · 调高":"偏高 · 调低";
        setContentDescription(label+"  "+reading+"  "+detail);
        invalidate();
    }
    private void text(Canvas c,String s,float x,float y,int size,int color) {
        p.setColor(color);p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);c.drawText(s,x,y,p);
    }
    @Override protected void onDraw(Canvas c) {
        float scale=Math.min(getWidth()/320f,getHeight()/200f);
        if(scale<=0)return;
        c.save();c.translate((getWidth()-320*scale)/2,0);c.scale(scale,scale);
        int color=hz<=0?INK:Math.abs(cents)<=5?OK:WARN;
        text(c,label,160,38,36,INK);
        text(c,reading,160,64,17,color);
        p.setColor(0xffeaf0ee);box.set(20,86,300,112);c.drawRoundRect(box,6,6,p);
        p.setColor(0xffa0e4cd);c.drawRect(146,86,174,112,p);
        for(int i=-10;i<=10;i++){
            int x=160+i*14;
            p.setStrokeWidth(i==0?2:1);p.setColor(0xff65807b);
            c.drawLine(x,112,x,i%5==0?93:103,p);
            if(i%5==0)text(c,String.valueOf(i*5),x,129,12,INK);
        }
        if(hz>0){
            float x=(float)(160+2.8*Math.min(50,Math.max(-50,cents)));
            p.setColor(color);p.setStrokeWidth(3);c.drawLine(x,80,x,114,p);c.drawCircle(x,80,4,p);
        }
        text(c,detail,160,159,18,color);
        String targetHz=target==0?"G3   D4   A4   E5":String.format(Locale.CHINA,"目标 %.1f Hz",reference*Math.pow(2,(target-69)/12.0));
        text(c,targetHz+"    ·    A = "+reference,160,186,13,INK);
        c.restore();
    }
}
