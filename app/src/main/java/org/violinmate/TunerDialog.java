package org.violinmate;

import static org.violinmate.Lang.tr;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** Owns the microphone and reference tone only while this dialog is visible. */
final class TunerDialog extends AlertDialog {
    private static final int INK=0xff18302d, GREEN=0xff006957, SOFT=0xffdef3ec,
            MUTED=0xff536863, EDGE=0xffdbe5df, RED=0xffb93429, PAPER=Color.WHITE;
    private static final int[] STRINGS={0,55,62,69,76};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ScoreView score;
    private final Player audio;
    private final Listener mic;
    private final IntConsumer onReferenceChanged;
    private final TunerView meter;
    private final ProgressBar level;
    private final TextView status;
    private final Button[] strings=new Button[STRINGS.length];
    private final Button referenceButton, inputButton, toneButton;
    private int reference, locked;
    private boolean listening, playing;
    private double lastHz;

    static AlertDialog show(Main a, ScoreView score, Player audio, Listener mic, int reference,
                            IntConsumer onReferenceChanged) {
        TunerDialog d=new TunerDialog(a,score,audio,mic,reference,onReferenceChanged);
        d.show();
        return d;
    }

    private TunerDialog(Main a, ScoreView score, Player audio, Listener mic, int reference,
                        IntConsumer onReferenceChanged) {
        super(a,android.R.style.Theme_Material_Light_Dialog_Alert);
        this.score=score;this.audio=audio;this.mic=mic;
        this.reference=Math.max(440,Math.min(443,reference));
        this.onReferenceChanged=onReferenceChanged;
        Configuration config=a.getResources().getConfiguration();
        boolean compact=config.screenHeightDp<520 && config.screenWidthDp>=560;
        LinearLayout form=layout(false);
        int pad=dp(compact?10:16);
        form.setPadding(pad,pad,pad,pad);
        LinearLayout top=layout(true);
        form.addView(top,-1,-2);
        TextView title=text(tr("小提琴调音器", "Violin tuner"),19,INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        referenceButton=button("",v->changeReference());
        top.addView(referenceButton,dp(104),dp(44));
        Button close=button("×",v->dismiss());
        close.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);close.setTextSize(24);close.setContentDescription(tr("关闭", "Close"));style(close,PAPER,INK,false);
        top.addView(close,dp(44),dp(44));

        LinearLayout body=layout(compact);
        form.addView(body,-1,-2);
        LinearLayout gauge=layout(false);
        meter=new TunerView(getContext());
        meter.setBackground(shape(0xfff2f7f5,false));
        gauge.addView(meter,-1,dp(compact?188:config.screenWidthDp>450?242:206));
        level=new ProgressBar(getContext(),null,android.R.attr.progressBarStyleHorizontal);
        level.setProgressTintList(ColorStateList.valueOf(GREEN));
        level.setProgressBackgroundTintList(ColorStateList.valueOf(EDGE));
        level.setContentDescription(tr("输入音量", "Input level"));
        gauge.addView(level,-1,dp(12));
        LinearLayout controls=layout(false);
        LinearLayout keys=layout(true);
        for(int i=0;i<STRINGS.length;i++){
            final int midi=STRINGS[i];
            Button key=button(i==0?tr("自动", "Auto"):TunerView.name(midi).substring(0,1),v->selectString(midi));
            if(midi!=0)key.setContentDescription(tr("锁定琴弦 ", "Lock string ")+TunerView.name(midi));
            strings[i]=key;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);
            if(i>0)lp.leftMargin=dp(4);
            keys.addView(key,lp);
        }
        if(compact){
            body.addView(gauge,new LinearLayout.LayoutParams(0,-2,1.15f));
            controls.setPadding(dp(12),0,0,0);
            body.addView(controls,new LinearLayout.LayoutParams(0,-2,1));
            controls.addView(keys,-1,-2);
        }else{
            keys.setPadding(0,dp(8),0,dp(12));
            body.addView(keys,-1,-2);body.addView(gauge,-1,-2);body.addView(controls,-1,-2);
        }
        status=text("",13,MUTED);status.setMinHeight(dp(36));
        controls.addView(status,-1,-2);
        inputButton=button("",v->toggleInput());
        controls.addView(inputButton,-1,dp(48));
        toneButton=button(tr("播放标准音", "Play reference tone"),v->toggleTone());
        LinearLayout.LayoutParams toneParams=new LinearLayout.LayoutParams(-1,dp(46));
        toneParams.topMargin=dp(8);controls.addView(toneButton,toneParams);
        TextView privacy=text(tr("仅本机测音，不保存、不上传。", "Audio stays on this device and is not saved."),12,MUTED);
        privacy.setPadding(0,dp(7),0,0);privacy.setGravity(Gravity.CENTER);
        controls.addView(privacy,-1,-2);
        ScrollView scroll=new ScrollView(getContext());scroll.addView(form,-1,-2);
        setView(scroll);
        selectString(0);
    }

    @Override protected void onStart(){
        super.onStart();
        Window w=getWindow();
        Configuration cfg=getContext().getResources().getConfiguration();
        int max=cfg.screenHeightDp<520&&cfg.screenWidthDp>=560?720:482;
        w.setBackgroundDrawable(shape(PAPER,false));
        w.setLayout(dp(Math.min(max,cfg.screenWidthDp-20)),-2);
    }
    @Override protected void onStop(){
        handler.removeCallbacksAndMessages(null);
        listening=playing=false;
        mic.stop();audio.stop();
        super.onStop();
    }

    private void selectString(int midi){
        locked=midi;
        for(int i=0;i<strings.length;i++){
            boolean active=STRINGS[i]==midi;
            strings[i].setSelected(active);
            style(strings[i],active?SOFT:PAPER,active?GREEN:INK,!active);
        }
        refresh();
    }
    private void changeReference(){
        reference=reference==443?440:reference+1;
        onReferenceChanged.accept(reference);refresh();
    }
    private void refresh(){
        referenceButton.setText("A = "+reference+" Hz");
        referenceButton.setContentDescription(tr("调整 A4 参考频率，440 至 443 Hz", "Change A4 reference, 440 to 443 Hz")+" · "+reference+" Hz");
        referenceButton.setEnabled(!playing);
        for(Button b:strings)b.setEnabled(!playing);
        inputButton.setEnabled(!playing||listening);
        inputButton.setText(listening?tr("停止收音", "Stop listening"):tr("开启麦克风", "Enable microphone"));
        style(inputButton,listening?RED:GREEN,PAPER,false);
        toneButton.setText(playing?tr("停止标准音", "Stop reference tone"):tr("播放标准音", "Play reference tone"));
        status.setText(playing?(listening?tr("正在播放标准音 · 暂停收音", "Reference playing · Mic paused"):tr("正在播放标准音", "Playing reference tone")):
                lastHz<0?tr("请检查麦克风权限或占用后重试", "Check microphone access and try again."):listening?tr("正在收音 · 请单独拉一根空弦", "Listening · Play one open string"):tr("开启麦克风后，请拉一根空弦", "Enable the mic and play one open string."));
        if(!listening||playing)level.setProgress(0);
        meter.update(lastHz,locked,reference,playing?tr("标准音", "Reference tone"):listening?tr("等待琴声", "Waiting for a note"):tr("对准绿色区域", "Aim for the green zone"));
    }
    private void toggleInput(){
        listening=!listening;lastHz=0;
        if(listening)startInput();else mic.stop();
        refresh();
    }
    private void startInput(){
        mic.startWithLevel((hz,rms)->{
            if(!isShowing()||!listening||playing)return;
            lastHz=hz;
            if(hz<0){listening=false;mic.stop();refresh();return;}
            // Expand the low end of the meter so a quiet open string is still visible.
            level.setProgress((int)Math.min(100,250*Math.sqrt(rms)));
            meter.update(hz,locked,reference);
        });
    }
    private void toggleTone(){
        if(playing){finishTone();return;}
        playing=true;mic.stop();lastHz=0;refresh();
        audio.tone(score,meter.target(),reference);
        // Playback.referenceTone lasts 3 s. Stop explicitly before the acoustic tail guard.
        handler.postDelayed(this::finishTone,3200);
    }
    private void finishTone(){
        handler.removeCallbacksAndMessages(null);
        audio.stop();toneButton.setEnabled(false);
        handler.postDelayed(()->{
            if(!isShowing())return;
            playing=false;toneButton.setEnabled(true);
            if(listening)startInput();
            refresh();
        },200);
    }

    private int dp(int n){return Math.round(n*getContext().getResources().getDisplayMetrics().density);}
    private LinearLayout layout(boolean row){
        LinearLayout l=new LinearLayout(getContext());
        l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private TextView text(String s,int size,int color){
        TextView v=new TextView(getContext());v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private Button button(String s,View.OnClickListener click){
        Button b=new Button(getContext());b.setAllCaps(false);b.setText(s);b.setTextSize(14);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);
        b.setSingleLine();b.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setOnClickListener(click);b.setStateListAnimator(null);b.setElevation(0);
        style(b,PAPER,INK,true);return b;
    }
    private GradientDrawable shape(int color,boolean edge){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(10));
        if(edge)d.setStroke(dp(1),EDGE);
        return d;
    }
    private void style(Button b,int fill,int color,boolean edge){
        b.setTextColor(color);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22006957),shape(fill,edge),null));
    }
}
