package org.violinmate;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.widget.*;
import static org.violinmate.Lang.tr;

/** Shared by Edit and Review. Stage all choices until Apply, then use one undo step. */
final class HeaderDialog {
    private HeaderDialog(){}
    private static final int[] ACTIONS={99,1,-1,0};
    private static final String[] MAJOR={"C♭","G♭","D♭","A♭","E♭","B♭","F","C","G","D","A","E","B","F♯","C♯"};
    private static String keyName(int fifths){
        return fifths==0?tr("无升降","None"):Math.abs(fifths)+(fifths>0?"♯":"♭");
    }
    static String label(ScoreView score){
        int f=score.fifths();
        return tr("谱头","Meter")+"\n"+score.beats()+"/"+score.unit()+" "+(f==0?"C":keyName(f));
    }
    private static Spinner choice(Main a,LinearLayout form,String name,String tag,String[] options,int index){
        Spinner s=a.spinner(form,name,options,index);s.setTag(tag);s.setContentDescription(name);return s;
    }
    private static void heading(Main a,LinearLayout form,String title){
        TextView v=a.text(title,15);v.setTypeface(Typeface.DEFAULT_BOLD);v.setTextColor(Studio.TEAL);
        v.setBackground(a.box(Studio.PALE));form.addView(v,-1,-2);
    }
    private static CheckBox check(Main a,LinearLayout form,String name,String tag){
        CheckBox c=new CheckBox(a);c.setChecked(false);c.setText(name);c.setTag(tag);c.setMinHeight(a.dp(44));
        c.setTextColor(Studio.INK);form.addView(c,-1,-2);return c;
    }
    static void show(Main a,ScoreView score,Runnable invalidateChecks){
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(a.dp(10),a.dp(8),a.dp(10),a.dp(8));
        heading(a,form,tr("全曲 · 拍号和调号","Whole score · Meter & key"));
        String[] counts=new String[64],keys=new String[15];
        for(int i=0;i<counts.length;i++)counts[i]=String.valueOf(i+1);
        for(int i=0;i<keys.length;i++)keys[i]=keyName(i-7)+" · "+MAJOR[i];
        Spinner beats=choice(a,form,tr("每小节拍数","Beats per bar"),"headerBeats",counts,score.beats()-1);
        Spinner unit=choice(a,form,tr("每拍时值","Beat unit"),"headerUnit",new String[]{
            tr("1 · 全音符","1 · Whole"),tr("2 · 二分音符","2 · Half"),tr("4 · 四分音符","4 · Quarter"),
            tr("8 · 八分音符","8 · Eighth"),tr("16 · 十六分音符","16 · 16th")},Integer.numberOfTrailingZeros(score.unit()));
        Spinner key=choice(a,form,tr("调号","Key"),"headerKey",keys,score.fifths()+7);
        CheckBox repitch=check(a,form,tr("按新调号修正音高","Correct pitches using the new key"),"headerRepitch");
        form.addView(a.text(tr("默认保留实际音高。导入的调号有误时，可勾选修正，例如把 F 改为 F♯。",
                "Keep sounding pitches by default. If the imported key is incorrect, enable this to correct notes such as F to F♯."),13));
        CheckBox rebar=check(a,form,tr("按拍号重排全曲小节线","Rebuild all bars from the meter"),"headerRebar");
        form.addView(a.text(tr("默认保留导入和手动设置的小节线。勾选将清除这些标记，按时值重新分小节。",
                "Keep imported and manual barlines by default. Rebuilding removes those marks and groups notes by duration."),13));
        int index=score.index();boolean canBeam=score.canBeam();
        if(index>0||canBeam)heading(a,form,Main.noteLabel(score.barNumber(index)+1,index-score.barStart(index)+1));
        Spinner bar=index==0?null:choice(a,form,tr("当前音前的小节线","Barline before note"),"headerBar",new String[]{
                tr("不变","Keep"),tr("添加小节线","Add barline"),tr("去掉小节线","Remove barline"),tr("恢复自动","Auto")},0);
        Spinner beam=!canBeam?null:choice(a,form,tr("与下一音的符梁","Beam to next note"),"headerBeam",new String[]{
                tr("不变","Keep"),tr("连接","Join"),tr("断开","Break"),tr("恢复自动","Auto")},0);
        new AlertDialog.Builder(a).setTitle(tr("修正谱头与分组","Meter, key & grouping")).setView(a.scroll(form))
                .setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("应用","Apply"),(dialog,which)->{
            int b=beats.getSelectedItemPosition()+1,u=1<<unit.getSelectedItemPosition(),f=key.getSelectedItemPosition()-7;
            int barAction=bar==null?99:ACTIONS[bar.getSelectedItemPosition()];
            int beamAction=beam==null?99:ACTIONS[beam.getSelectedItemPosition()];
            boolean global=b!=score.beats()||u!=score.unit()||f!=score.fifths()||rebar.isChecked();
            if(!global&&barAction==99&&beamAction==99)return;
            score.meter(b,u,f,f!=score.fifths()&&repitch.isChecked(),rebar.isChecked(),barAction,beamAction);
            if(global||barAction!=99)invalidateChecks.run();
            a.resetSelection();
        }).show();
    }
}
