package org.violinmate;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static org.violinmate.Lang.tr;

/** The editable treble score stays authoritative. The accompaniment is reconstructed
 * from the immutable original, never from the single-voice practice projection. */
final class Ensemble {
    private static final ExecutorService loader=Executors.newSingleThreadExecutor();
    private final Main a;
    private final ScoreView score;
    private final SharedPreferences local;
    final DuetView sheet;
    private int request,revision=-1,focusTick=-1,focusIndex=-1;
    private Duet source;
    Duet music;
    private int[] ticks;
    boolean together,piano,remind;
    int volume,display;
    String problem="",status="";
    Ensemble(Main a,ScoreView score){
        this.a=a;this.score=score;local=a.getSharedPreferences("catalog_device",0);
        volume=ScoreData.bound(local.getInt("duetVolume",80),0,100);
        remind=local.getBoolean("entryCue",true);
        display=ScoreData.bound(local.getInt("duetView",0),0,2);
        sheet=new DuetView(a);sheet.setVisibility(View.GONE);
        sheet.onSeek=t->{
            if(!a.running&&music!=null){seek(t);a.ui.update();}
        };
    }
    void reset(){
        request++;source=music=null;revision=-1;status=problem="";ticks=null;
        together=piano=false;forgetPosition();sheet.setVisibility(View.GONE);
    }
    void load(String id,Duet parsed){
        if(id==null||score.data().duetPart<0)return;
        int index=score.data().duetPart,token=++request;
        piano=local.getBoolean("piano:"+id,false);
        if(parsed!=null){attach(parsed);return;}
        File original=new File(a.getFilesDir(),id+".original");
        loader.execute(()->{
            try(InputStream in=new FileInputStream(original)){
                Duet result=MusicXml.readDuet(LibraryFiles.readSource(in),index);
                if(result==null)throw new IOException(tr("原件不含可用的合练分谱","No matching duet parts in the original."));
                a.runOnUiThread(()->{if(valid(token,id)){attach(result);if(!a.running)a.refresh();}});
            }catch(Exception e){
                a.runOnUiThread(()->{if(valid(token,id)){
                    problem=tr("无法读取伴奏，仍可单练","Accompaniment unavailable. Solo practice is still available.");
                    if(!a.running)a.refresh();
                }});
            }
        });
    }
    private boolean valid(int token,String id){return token==request&&!a.isFinishing()&&!a.isDestroyed()&&id.equals(a.id);}
    void attach(Duet parsed){source=parsed;revision=-1;sync();}
    void save(Bundle state){state.putBoolean("together",together);state.putInt("duetTick",focusTick);state.putInt("duetNote",focusIndex);}
    void restore(Bundle state){
        if(score.data().duetPart>=0&&a.screen==Studio.PRACTICE){
            together=state.getBoolean("together");focusTick=state.getInt("duetTick",-1);focusIndex=state.getInt("duetNote",-1);
        }
    }
    static String mismatch(ScoreData d,Duet duet){
        if(d.beats!=duet.beats||d.unit!=duet.unit)return tr("拍号与伴奏不一致","Time signature differs from the accompaniment");
        int t=0;
        for(ScoreData.Note n:d.notes){
            if(t>=duet.length()||n.bar!=duet.bar(t)||n.ticks<=0||n.ticks>duet.bars[n.bar+1]-t)
                return tr("请核对小节时值：","Check the duration of bar ")+(Math.min(n.bar,duet.bar(t))+1);
            t+=n.ticks;
        }
        return t==duet.length()?"":tr("与伴奏的总时长不一致","Duration differs from the accompaniment");
    }
    void sync(){
        if(source==null||revision==score.generation()||a.editing()||a.quick)return;
        revision=score.generation();ScoreData d=score.data();problem=mismatch(d,source);
        if(!problem.isEmpty()){music=null;together=false;forgetPosition();return;}
        ArrayList<Duet.Event> events=new ArrayList<>();
        for(Duet.Event e:source.events)if(e.staff!=2)events.add(e);
        MusicXml.Song lead=new MusicXml.Song();lead.notes=score.fullNotes();lead.partIndex=source.violin.partIndex;
        lead.beats=d.beats;lead.unit=d.unit;lead.fifths=d.fifths;lead.tempo=d.sourceTempo;
        ticks=new int[score.size()+1];
        for(int i=0;i<score.size();i++){
            ScoreData.Note n=d.notes.get(i);ticks[i+1]=ticks[i]+n.ticks;
            events.add(new Duet.Event(ticks[i],n.ticks,n.pitch,2,n.tie,n.slur,n.beamNext));
        }
        events.sort(Comparator.comparingInt(e->e.tick));
        music=new Duet(lead,source.pianoIndex,source.bars,Collections.unmodifiableList(events));
    }
    boolean ready(){return music!=null&&a.screen==Studio.PRACTICE&&!a.quick;}
    boolean active(){return ready()&&together;}
    boolean keys(){return ready()&&piano;}
    int layout(){
        if(!ready())return 0;
        if(together&&display==1)return 2;
        return (together&&display==2?!piano:piano)?1:0;
    }
    void render(){
        int mode=layout();boolean alt=mode!=0;
        sheet.setVisibility(alt?View.VISIBLE:View.GONE);score.setVisibility(alt?View.GONE:View.VISIBLE);
        if(!alt)return;
        sheet.bind(music,mode,score.spacingMode());
        sheet.range(a.hasRange()?ticks[a.start]:-1,a.hasRange()?ticks[a.end+1]:-1);
        sheet.position(position());
    }
    void toggle(){
        a.stop();a.endQuick();sync();if(!ready()){a.hint(problem);return;}
        together=!together;a.record=false;a.files.show(0,false);a.refresh();
    }
    void swap(){piano=!piano;local.edit().putBoolean("piano:"+a.id,piano).apply();a.record=false;a.refresh();}
    void volume(int n){volume=n;local.edit().putInt("duetVolume",n).apply();}
    void reminders(boolean on){remind=on;local.edit().putBoolean("entryCue",on).apply();}
    void cycle(){display=(display+1)%3;local.edit().putInt("duetView",display).apply();a.refresh();}
    String displayName(){return display==0?tr("我的分谱","My part"):display==1?tr("完整总谱","Full score"):tr("伴奏分谱","Partner");}
    String instrument(boolean keys){return keys?tr("钢琴","Piano"):tr("小提琴","Violin");}
    int time(int note){return ticks[note];}
    void forgetPosition(){focusIndex=focusTick=-1;}
    int position(){int i=score.index();return i==focusIndex&&focusTick>=ticks[i]&&focusTick<ticks[i+1]?focusTick:ticks[i];}
    void seek(int tick){
        if(music==null)return;
        tick=ScoreData.bound(tick,0,music.length()-1);
        if(a.hasRange()&&(tick<time(a.start)||tick>=time(a.end+1)))return;
        int i=Arrays.binarySearch(ticks,tick);focusIndex=i<0?-i-2:i;focusTick=tick;
        if(score.index()!=focusIndex)score.select(focusIndex);
        if(sheet.getVisibility()==View.VISIBLE)sheet.position(tick);
    }
    void cursor(int tick,boolean mix){
        int beat=48/music.unit;
        if(tick<0){a.countIn((-tick+beat-1)/beat);return;}
        seek(tick);
        int bar=music.bar(tick),phase=(tick-music.bars[bar])/beat+1;
        String label=mix?tr("合奏示范","Both parts"):together?instrument(!piano)+tr("伴奏"," backing"):instrument(piano)+tr("示范"," demo");
        status=label+"   "+(bar+1)+" / "+(music.bars.length-1)+tr(" 小节  "," bars  ")+phase+"/"+music.beats;
        if(remind&&together&&!mix&&!piano&&score.target()==0){
            int next=score.firstSound(score.index(),a.hasRange()?a.end:score.size()-1);
            if(next<score.size()&&(!a.hasRange()||next<=a.end)){
                int left=(time(next)-tick+beat-1)/beat;
                if(left>0&&left<=music.beats*2)status=tr("还有 "+left+" 拍进弓","Enter in "+left+" beats")+"   "+Main.barLabel(score.barNumber(next)+1)+"  "+TunerView.name(score.data().notes.get(next).pitch);
            }
        }
        a.ui.liveStatus(status);
    }
}
