package org.violinmate;

import java.util.ArrayList;
import java.util.Arrays;

/** Single-rate, single-output mixer. All score times use 12 ticks per quarter.
 * No disk access, UI work, or per-sample allocations in the render loop. */
final class Playback {
    static final int RATE = 44100;
    private static final int TICKS_PER_WHOLE = 48;
    private static final double TAU = 2 * Math.PI;
    private static final short[][] CLICKS = {click(1760, .34), click(1110, .25), click(790, .16)};

    private static short[] click(double hz, double gain) {
        short[] sound = new short[RATE / 24];
        for (int i = 0; i < sound.length; i++) {
            double t = i / (double)RATE;
            sound[i] = (short)(32767 * gain * Math.sin(TAU * hz * t) * Math.exp(-130 * t));
        }
        return sound;
    }

    /** A single attack. Ties extend its duration, even over barlines. */
    private static final class Attack {
        final int tick, pitch;
        final boolean violin, legato;
        int end;
        boolean slur;
        Attack(int tick, int end, int pitch, boolean violin, boolean legato) {
            this.tick=tick; this.end=end; this.pitch=pitch; this.violin=violin; this.legato=legato;
        }
    }

    /** Build off the audio path from events ordered by onset. Other notes of a
     * chord, and the opposite hand, must not consume a pending tie. */
    static final class Score {
        final ArrayList<Attack> attacks = new ArrayList<>();
        private final Attack[][] pending = new Attack[3][128];
        private final int[] slurEnd = {-1,-1,-1};
        int[] noteTicks, bars;
        void add(int tick, int duration, int pitch, int staff, boolean tie, boolean slur) {
            if (duration<=0 || pitch<=0 || pitch>127) return;
            Attack a=pending[staff][pitch];
            if (a!=null && a.end==tick) a.end+=duration;
            else {
                a=new Attack(tick,tick+duration,pitch,staff==2,slurEnd[staff]==tick);
                attacks.add(a);
            }
            a.slur=slur;
            pending[staff][pitch]=tie?a:null;
            if (slur) slurEnd[staff]=a.end;
        }
        private static Score single(int[][] notes, boolean violin) {
            if (notes==null) return null;
            Score score=new Score();
            score.noteTicks=new int[notes.length+1];
            for (int i=0;i<notes.length;i++) {
                int[] n=notes[i]; int tick=score.noteTicks[i], duration=Math.max(1,n[1]);
                score.add(tick,duration,n[0],violin?2:0,n.length>2&&n[2]==1,n.length>3&&n[3]==1);
                score.noteTicks[i+1]=tick+duration;
            }
            return score;
        }
    }

    /** Device head and render head advance independently through the same
     * tempo map. Keep fractional boundaries when repeating or changing tempo. */
    private final class Pass {
        int start, tempo;
        long number;
        double origin, perTick, end;
        void set(int from, int bpm, double at) {
            start=from; tempo=bpm; origin=at;
            perTick=RATE*60.0*unit/(TICKS_PER_WHOLE*bpm);
            end=origin+(endTick-start)*perTick;
        }
        void repeat() {
            number++;
            set(loopTick,tempo<240?Math.min(240,tempo+speedStep):tempo,end);
        }
        long at(int tick) { return Math.round(origin+(tick-start)*perTick); }
    }

    private final SampleBank bank;
    private final Score score;
    private final int meter, unit, subdivision, speedStep, reference, endTick, loopTick;
    private final boolean loop;
    private final double volume, intro;
    private final Pass render = new Pass(), head = new Pass();
    private final Sound[] voices = new Sound[48];
    private int active, nextAttack, lastCursor=-1, nextBar;
    private long barFrame=Long.MAX_VALUE;
    private long frame, pulse, nextClick;
    private double clickOrigin, pulseFrames;
    private short[] pulseSound;
    private int clickAge;
    private volatile boolean audible, preClicks;
    private SampleBank.Voice tone;

    // Legacy note-index API uses an inclusive end. Null notes mean metronome only.
    Playback(SampleBank bank,int[][] notes,int bpm,int beats,int unit,boolean violin,
             boolean click,boolean loop,int start,int end,int countInBars,
             int subdivision,int speedStep,int reference) {
        this(bank,notes,bpm,beats,unit,violin,click,loop,start,end,countInBars,
                subdivision,speedStep,reference,start);
        // Preserve the original standalone JVM API's audible lead-in. Player
        // explicitly applies the live switch to both lead-in and music.
        preClicks=true;
    }

    Playback(SampleBank bank,int[][] notes,int bpm,int beats,int unit,boolean violin,
             boolean click,boolean loop,int start,int end,int countInBars,
             int subdivision,int speedStep,int reference,int repeatFrom) {
        this(bank,Score.single(notes,violin),bpm,beats,unit,100,click,loop,start,end+1,repeatFrom,
                countInBars,subdivision,speedStep,reference);
    }

    // Polyphonic range is [start,end), with the first pass optionally starting mid-selection.
    Playback(SampleBank bank,Score score,int bpm,int beats,int unit,int volume,boolean click,
             boolean loop,int start,int end,int repeatFrom,int countInBars,int subdivision,
             int speedStep,int reference) {
        this.bank=bank; this.score=score; this.volume=Math.max(0,Math.min(100,volume))*.01;
        this.unit=unit>0?unit:4; this.meter=Math.max(1,beats);
        this.subdivision=Math.max(1,Math.min(16,subdivision));
        this.speedStep=Math.max(0,Math.min(240,speedStep)); this.reference=reference>0?reference:440;
        if (score!=null && score.noteTicks!=null) {
            start=score.noteTicks[start]; end=score.noteTicks[end]; repeatFrom=score.noteTicks[repeatFrom];
        }
        endTick=end; loopTick=Math.max(0,Math.min(start,repeatFrom));
        this.loop=loop && end>start;
        bpm=Math.max(20,Math.min(400,bpm));
        double beat=RATE*60.0/bpm;
        intro=score==null?0:Math.max(0,countInBars)*beat*meter;
        render.set(start,bpm,intro); head.set(start,bpm,intro);
        pulseFrames=beat/this.subdivision;
        click(click);
        for(int i=0;i<voices.length;i++)voices[i]=new Sound();
    }

    static Playback referenceTone(int midi,int reference) {
        Playback p=new Playback(null,new int[0][],60,4,4,false,false,false,0,-1,0,1,0,reference);
        double omega=TAU*SampleBank.frequency(midi,p.reference)/RATE;
        p.tone=age->.35*Math.sin(omega*age)*Math.min(1,age/440.0);
        return p;
    }

    void prepare(SampleBank.Source source) {
        if(score==null || volume==0)return;
        for(int staff=0;staff<=1;staff++){
            boolean violin=staff==1;
            boolean[] required=new boolean[128];
            for(Attack a:score.attacks)if(a.violin==violin && a.end>loopTick && a.tick<endTick)required[a.pitch]=true;
            bank.prepare(source,required,violin);
        }
    }

    void click(boolean enabled) {
        preClicks=enabled;
        audible=score==null||enabled;
    }

    private int barOffset(int tick) {
        if(score.bars==null) return tick%(meter*TICKS_PER_WHOLE/unit);
        int i=Arrays.binarySearch(score.bars,tick);
        return tick-score.bars[Math.max(0,i>=0?i:-i-2)];
    }

    private void beginPass() {
        active=nextAttack=0;
        pulseSound=null;
        // A selection can start between beats. Do not invent a downbeat there.
        int offset=barOffset(render.start);
        pulseFrames=RATE*60.0/(render.tempo*subdivision);
        clickOrigin=render.origin-offset*render.perTick;
        pulse=((long)offset*unit*subdivision+TICKS_PER_WHOLE-1)/TICKS_PER_WHOLE;
        nextClick=Math.round(clickOrigin+pulse*pulseFrames);
        if(score.bars!=null){
            int bar=Arrays.binarySearch(score.bars,render.start);
            nextBar=bar>=0?bar+1:-bar-1;
            barFrame=nextBar<score.bars.length?render.at(score.bars[nextBar]):Long.MAX_VALUE;
        }
        while(nextAttack<score.attacks.size() && score.attacks.get(nextAttack).end<=render.start)nextAttack++;
    }

    /** Returns the absolute audible tick (negative ticks remaining during count-in).
     * Call with monotonically increasing device playback-head frames. */
    int tick(long played) {
        if(played<Math.round(intro))return Math.min(-1,(int)Math.floor((played-intro+.5)/head.perTick));
        while(loop && played>=Math.round(head.end))head.repeat();
        int tick=head.start+(int)Math.floor((played-head.origin)/head.perTick);
        // Use the same rounding as the attack scheduler at exact half frames.
        if(head.at(tick+1)<=played)tick++;
        return Math.max(head.start,Math.min(endTick-1,tick));
    }
    long pass(){return head.number;}
    int countIn(long played) {
        return played>=Math.round(intro)?0:(int)Math.ceil((intro-played-.5)/(RATE*60.0/head.tempo));
    }
    int cursor(long played) {
        if(score==null || score.noteTicks==null || endTick==0)return -1;
        int tick=tick(played);
        if(tick<0)return -1;
        int index=Arrays.binarySearch(score.noteTicks,tick);
        if(index<0)index=-index-2;
        if(index==lastCursor)return -1;
        return lastCursor=index;
    }
    long frames(){return frame;}

    private static final class Sound {
        SampleBank.Voice voice;
        long on,off,until,skip;
        double level,attack,release;
        boolean piano;
        double sample(long frame) {
            long age=frame-on;
            double gain=Math.min(1,age*attack);
            if(frame>=off){
                double remaining=(until-frame)*release;
                gain*=piano?remaining*remaining*remaining:remaining;
            }
            return voice.sample(skip+age)*gain*level;
        }
    }

    private void attack(Attack a) {
        if(a.end<=render.start || volume==0)return;
        // Bound even pathological input. Prefer a newly struck note over the
        // tail closest to finishing when the available polyphony is exhausted.
        int slot=active;
        if(active==voices.length){
            slot=0;
            for(int i=1;i<active;i++)if(voices[i].until<voices[slot].until)slot=i;
        }else active++;
        Sound v=voices[slot];
        v.voice=bank.voice(a.pitch,a.violin,reference);
        v.on=frame; v.piano=!a.violin;
        long end=render.at(Math.min(a.end,endTick));
        boolean resumed=a.tick<render.start;
        long duration=end-frame;
        int beat=TICKS_PER_WHOLE/unit,offset=barOffset(a.tick);
        double accent=offset==0?1.07:offset%beat==0?.98:.91;
        double phrase=1+.045*Math.sin(a.tick*.091+a.pitch*.21);
        v.level=volume*accent*phrase*(a.violin?.93:.78);
        if(a.violin){
            // Bow changes keep the recorded attack. Joined notes crossfade into
            // the sustained portion instead of repeating the bow transient.
            v.skip=a.legato||resumed?RATE/6:duration<RATE/5?RATE/25:0;
            v.attack=1.0/Math.min(duration*.25,RATE*(a.legato?.018:.009));
            long fade=Math.min(duration/3,RATE/45);
            v.until=a.slur && end<Math.round(render.end)?end+fade:end;
            v.off=v.until-fade;
        }else{
            v.skip=resumed?Math.min(frame-render.at(a.tick),RATE):0;
            v.attack=1.0/(RATE*(resumed?.008:.001));
            v.off=end;
            v.until=end+RATE/(a.pitch<53?4:6);
        }
        v.release=1.0/Math.max(1,v.until-v.off);
    }

    private double mix(){
        double sample=0;
        for(int i=0;i<active;){
            Sound v=voices[i];
            if(frame>=v.until){voices[i]=voices[--active];voices[active]=v;continue;}
            sample+=v.sample(frame);i++;
        }
        // Clip tails at the exact range boundary, including before a loop.
        double fade=Math.min(1,(render.end-frame)/(RATE*.012));
        sample*=fade;
        double over=Math.abs(sample)-.72;
        if(over>0)sample=Math.copySign(.72+over/(1+over/.26),sample);
        return sample;
    }

    private boolean started;
    int render(short[] pcm) {
        int count=0;
        while(count<pcm.length){
            double sample=0;
            boolean pre=frame<Math.round(intro);
            if(tone!=null){
                if(frame>=3L*RATE)break;
                sample=tone.sample(frame)*Math.min(1,(3L*RATE-frame)/(RATE*.02));
            }else if(score!=null&&!pre){
                if(frame>=Math.round(render.end)){
                    if(!loop)break;
                    render.repeat();started=false;
                }
                if(!started){beginPass();started=true;}
                while(nextAttack<score.attacks.size()){
                    Attack a=score.attacks.get(nextAttack);
                    if(render.at(a.tick)>frame)break;
                    nextAttack++;attack(a);
                }
                sample=mix();
            }
            sample*=32767;
            // Advance the beat grid even when muted. Re-enabling never replays
            // missed pulses or starts a new clock.
            if(frame>=barFrame){
                // A pickup or implicit measure need not span the full meter.
                clickOrigin=render.origin+(score.bars[nextBar]-render.start)*render.perTick;
                pulse=0;nextClick=barFrame;
                barFrame=++nextBar<score.bars.length?render.at(score.bars[nextBar]):Long.MAX_VALUE;
            }
            boolean enabled=pre?preClicks:audible;
            if(frame>=nextClick){
                int type=pulse%subdivision!=0?2:(pulse/subdivision)%meter==0?0:1;
                pulseSound=enabled?CLICKS[type]:null;clickAge=0;
                nextClick=Math.round(clickOrigin+ ++pulse*pulseFrames);
            }
            if(!enabled)pulseSound=null;
            if(pulseSound!=null && clickAge<pulseSound.length)sample+=pulseSound[clickAge++];
            pcm[count++]=(short)Math.max(-32767,Math.min(32767,sample));
            frame++;
        }
        return count;
    }
}
