package org.violinmate;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import static org.violinmate.Lang.tr;

/** Read-only library artwork. Neither preview size needs an active ScoreView. */
final class CatalogArt {
    private CatalogArt() {}

    static View cover(Main a,String title,int index){
        return new Cover(a,title==null||title.trim().isEmpty()?tr("未命名","Untitled"):title,Math.floorMod(index,4));
    }
    static View preview(Main a,String id,boolean small){return new Preview(a,id,small);}

    private static final class Cover extends View {
        private static final int[] PAPER={0xff164e48,0xfff1dfbb,0xffcde1dd,0xff253c56};
        private static final int[] INK={0xffffedba,0xff523f29,0xff0f5148,0xffebd8b7};
        private final int style;
        private final String title;
        private final float dp;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint heading=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint italic=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Path bounds=new Path(),pattern=new Path();
        private Shader spine;
        private StaticLayout lines;
        private String subtitle;

        Cover(Main a,String title,int index){
            super(a);this.title=title;style=index;dp=getResources().getDisplayMetrics().density;
            setContentDescription(title);
            heading.setTypeface(Typeface.DEFAULT_BOLD);heading.setColor(INK[index]);
            italic.setTypeface(Typeface.create("serif",Typeface.ITALIC));italic.setColor(INK[index]);
        }
        private String imprint(){
            switch(title){
                case "沃尔法特":return "Wohlfahrt";
                case "音阶与琶音":return "Scales";
                case "换弦练习":return "Études";
                case "里丁协奏曲":return "Rieding";
                default:return "Violin";
            }
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            if(w<=0||h<=0)return;
            float unit=Math.min(w/205f,h/168f),r=Math.min(dp*6,unit*7);
            bounds.reset();
            bounds.addRoundRect(0,0,w,h-4*unit,new float[]{r*.5f,r*.5f,r,r,r,r,r*.5f,r*.5f},Path.Direction.CW);
            spine=new LinearGradient(0,0,w*.091f,0,
                    new int[]{0x30000000,0x08ffffff,0x24ffffff,0x33000000,0x00000000},
                    new float[]{0,.34f,.51f,.66f,1},Shader.TileMode.CLAMP);
            // Motifs live in a normalized rectangle; text remains undistorted.
            pattern.reset();
            if(style==1){
                for(int i=0;i<16;i++)pattern.addRect(i*14-3,82-i*5,i*14+4,100,Path.Direction.CW);
            }else if(style==2){
                for(int i=0;i<12;i++)pattern.addCircle(32+i*14,57,41,Path.Direction.CW);
            }else{
                for(int i=0;i<13;i++){
                    float y=47+i*3.7f;
                    pattern.moveTo(-6,y);pattern.quadTo(63,-27+i*7,126,y);
                    pattern.quadTo(189,121+i*.4f,247,27+i*1.1f);
                }
                if(style==3){Matrix tilt=new Matrix();tilt.setRotate(-12,105,50);tilt.postTranslate(13,8);pattern.transform(tilt);}
            }
            float size=Math.min(23*dp,Math.min(w*.122f,h*.15f));
            int available=Math.max(1,(int)(w*.81f));
            heading.setTextSize(size);
            boolean wrap=heading.measureText(title)>available;
            if(wrap)heading.setTextSize(size*.82f);
            lines=StaticLayout.Builder.obtain(title,0,title.length(),heading,available)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
            italic.setTextSize(size*.82f);
            subtitle=lines.getLineCount()==1?TextUtils.ellipsize(imprint(),italic,available,TextUtils.TruncateAt.END).toString():null;
        }
        @Override protected void onDraw(Canvas c){
            if(lines==null)return;
            float w=getWidth(),h=getHeight(),unit=Math.min(w/205,h/168);
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xffbdc9c4);
            c.save();c.translate(0,4*unit);c.drawPath(bounds,paint);
            c.translate(0,-1.4f*unit);paint.setColor(Color.WHITE);c.drawPath(bounds,paint);c.restore();
            paint.setColor(PAPER[style]);c.drawPath(bounds,paint);
            c.save();c.clipPath(bounds);
            c.save();c.translate(0,h*.45f);c.scale(w/210,h*.55f/100);
            paint.setColor(INK[style]);paint.setAlpha(202);paint.setStrokeWidth(1);
            paint.setStyle(style==1?Paint.Style.FILL:Paint.Style.STROKE);c.drawPath(pattern,paint);c.restore();
            paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);paint.setShader(spine);
            c.drawRect(0,0,w*.1f,h,paint);paint.setShader(null);
            c.translate(w*.12f,h*.085f);lines.draw(c);
            if(subtitle!=null)c.drawText(subtitle,0,lines.getHeight()-italic.ascent()+unit,italic);
            c.restore();
        }
    }

    // The cache holds only short, prepared excerpts. A weak reference identifies
    // the exact preference revision without retaining entire scores or drawings.
    private static final ExecutorService READER=Executors.newSingleThreadExecutor();
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final LruCache<String,Excerpt> CACHE=new LruCache<>(32);
    private static final int LIMIT=18;
    private static final class Excerpt {
        final WeakReference<String> revision;
        final ScoreData data;
        final boolean empty;
        Excerpt(String raw){
            revision=new WeakReference<>(raw);
            ScoreData part=null;boolean blank=raw.trim().isEmpty();
            if(!blank)try{
                ScoreData full=ScoreData.decode(raw);
                ScoreData score=new ScoreData();score.meter(full.beats,full.unit,full.fifths);
                // Keep a lookahead so ScorePage won't print an artificial final bar.
                for(int i=0;i<Math.min(LIMIT+1,full.notes.size());i++){
                    ScoreData.Note n=full.notes.get(i);
                    n.bow=n.position=n.region=0;n.finger=-1;
                    score.notes.add(n);
                }
                score.prepare();part=score;
            }catch(JSONException e){blank="Empty score".equals(e.getMessage());}
            catch(RuntimeException | StackOverflowError invalid){/* Never repair or replace malformed storage here. */}
            data=part;empty=blank;
        }
    }
    private static final class Preview extends View {
        private final SharedPreferences scores;
        private final String id;
        private final boolean small;
        private final float dp;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScorePage page=new ScorePage();
        private String source,message;
        private ScoreData excerpt;
        private float scale,top,inset;
        private boolean requested;

        Preview(Main a,String id,boolean small){
            super(a);this.id=id;this.small=small;
            dp=getResources().getDisplayMetrics().density;
            scores=a.getSharedPreferences("violin_score_v1",0);
            setMinimumWidth(a.dp(small?80:240));setMinimumHeight(a.dp(small?52:100));
        }
        private void apply(Excerpt result){
            excerpt=result==null?null:result.data;
            message=excerpt!=null?null:result==null||result.empty?tr("暂无曲谱","No score"):tr("无法预览","Unavailable");
            setContentDescription(message==null?tr("谱面预览","Score preview"):message);
            arrange();invalidate();
        }
        // Defer parsing until a row is actually visible. Detached rows never
        // retain an Activity on the worker and stale requests cannot win races.
        private void request(){
            String raw;
            try{raw=id==null?null:scores.getString(id,null);}
            catch(ClassCastException badType){raw="?";}
            if(requested&&source==raw)return;
            requested=true;source=raw;
            if(raw==null){apply(null);return;}
            Excerpt hit=CACHE.get(id);
            if(hit!=null&&hit.revision.get()==raw){apply(hit);return;}
            excerpt=null;message=tr("载入中","Loading");
            final String saved=raw,key=id;
            WeakReference<Preview> target=new WeakReference<>(this);
            READER.execute(()->{
                if(target.get()==null)return;
                Excerpt cached=CACHE.get(key);
                Excerpt result=cached!=null&&cached.revision.get()==saved?cached:new Excerpt(saved);
                CACHE.put(key,result);
                UI.post(()->{
                    Preview v=target.get();
                    if(v!=null&&v.source==saved)v.apply(result);
                });
            });
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){arrange();}
        private void arrange(){
            if(excerpt==null||getWidth()==0||getHeight()==0)return;
            inset=small?0:dp*7;
            float title=small?0:dp*25,h=getHeight()-title,w=getWidth()-2*inset;
            float desired=small?.335f:.61f;
            float lead=84+10*Math.abs(excerpt.fifths);
            int count=ScoreData.bound((int)((w/(desired*dp)-lead)/44),1,Math.min(LIMIT,excerpt.notes.size()));
            float width=Math.max(w/(desired*dp),lead+44*count);
            page.focus(0,count-1);page.layout(excerpt,width);
            scale=Math.max(0,Math.min(w/width,(h-4*dp)/(page.row-53)));
            top=title+(h-scale*(page.row+12))*.5f;
        }
        @Override protected void onDraw(Canvas c){
            request();
            float w=getWidth(),h=getHeight(),r=(small?6:8)*dp;
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);c.drawRoundRect(0,0,w,h,r,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp);paint.setColor(0xffdfe7e4);
            c.drawRoundRect(dp*.5f,dp*.5f,w-dp*.5f,h-dp*.5f,r,r,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xff536863);
            if(message!=null){
                paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize((small?11:14)*dp);
                if(paint.measureText(message)>w*.92f)paint.setTextSize(paint.getTextSize()*.92f*w/paint.measureText(message));
                c.drawText(message,w*.5f,(h-paint.ascent()-paint.descent())*.5f,paint);return;
            }
            if(!small){
                paint.setTextAlign(Paint.Align.LEFT);paint.setTextSize(13*dp);
                c.drawText(tr("谱面预览","Score preview"),14*dp,23*dp,paint);
            }
            c.save();c.clipRect(dp*2,small?dp*2:dp*27,w-dp*2,h-dp*2);
            c.translate(inset,top);c.scale(scale,scale);page.draw(c,0,1,-1,-1,-1,null);c.restore();
        }
    }
}
