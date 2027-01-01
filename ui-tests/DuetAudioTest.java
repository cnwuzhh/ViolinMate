package org.violinmate;

import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** PCM checks are deterministic; the shadow emulates partial device writes. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,shadows=PlayerCallbackTest.Track.class)
public class DuetAudioTest {
    private static final int RATE=Playback.RATE;
    private final SampleBank bank=new SampleBank();

    private Playback performance(Playback.Score score,int bpm,int first,int end,int volume){
        Playback result=new Playback(bank,score,bpm,4,4,volume,false,false,first,end,first,0,1,0,440);
        File app=new File("app/src/main/assets");
        File assets=app.isDirectory()?app:new File("src/main/assets");
        result.prepare(path->new FileInputStream(new File(assets,path)));
        return result;
    }
    private static short[] read(Playback music,int frames){
        short[] samples=new short[frames];assertEquals(frames,music.render(samples));return samples;
    }
    private static double energy(short[] samples){
        double sum=0;for(short x:samples)sum+=(double)x*x;
        return Math.sqrt(sum/samples.length);
    }
    private static double level(short[] samples,double frequency){
        double a=0,b=0;
        for(int i=0;i<samples.length;i++){
            double phi=i*2*Math.PI*frequency/RATE;
            a+=samples[i]*Math.cos(phi);b+=samples[i]*Math.sin(phi);
        }
        return Math.hypot(a,b)/samples.length;
    }

    @Test public void chordsBothHandsAndViolinMixAtTheSameFrame(){
        int[] pitches={36,60,64,67,76},staves={1,0,0,0,2};
        Playback.Score together=new Playback.Score();int[] expected=new int[RATE/2];
        for(int j=0;j<pitches.length;j++){
            Playback.Score one=new Playback.Score();
            for(Playback.Score score:new Playback.Score[]{together,one})
                score.add(0,12,pitches[j],staves[j],false,false);
            short[] track=read(performance(one,120,0,12,20),expected.length);
            assertTrue(energy(track)>80);
            for(int i=0;i<expected.length;i++)expected[i]+=track[i];
        }
        short[] actual=read(performance(together,120,0,12,20),expected.length);
        for(int i=0;i<expected.length;i++)assertEquals(expected[i],actual[i],5);
        assertEquals(0,energy(read(performance(together,120,0,12,0),expected.length)),0);
    }

    @Test public void bassKeepsItsFundamentalAndDoesNotTransposeAtHalfSpeed(){
        Playback.Score bass=new Playback.Score();bass.add(0,24,36,1,false,false);
        short[] normal=read(performance(bass,120,0,24,80),RATE/2);
        short[] slow=read(performance(bass,60,0,24,80),RATE/2);
        assertArrayEquals(normal,slow);
        double hz=SampleBank.frequency(36,440);
        assertTrue(level(normal,hz)>500);
        assertTrue(level(normal,hz)>4*level(normal,hz*Math.pow(2,1./12)));
    }

    @Test public void tiesSurviveInterleavedHandsRangeCutsAndRests(){
        Playback.Score tied=new Playback.Score(),held=new Playback.Score();
        tied.add(0,12,64,0,true,false);held.add(0,24,64,0,false,false);
        for(Playback.Score score:new Playback.Score[]{tied,held}){
            score.add(0,12,67,0,false,false);score.add(6,6,36,1,false,false);
        }
        tied.add(12,12,64,0,false,false);
        for(int start:new int[]{0,15}){
            int count=(int)Math.round((24-start)*RATE/24.0);
            Playback a=performance(tied,120,start,24,90),b=performance(held,120,start,24,90);
            short[] samples=read(a,count);assertTrue(energy(samples)>50);
            assertArrayEquals(samples,read(b,count));assertEquals(0,a.render(new short[64]));
        }
        Playback silent=performance(tied,120,24,36,100);
        assertEquals(0,energy(read(silent,RATE/2)),0);
        assertEquals(24,silent.tick(0));assertEquals(35,silent.tick(RATE/2-1));
    }

    @Test public void bowContinuesAcrossSlurredSixteenths(){
        Playback.Score slurred=new Playback.Score(),separate=new Playback.Score();
        slurred.add(0,3,69,2,false,true);separate.add(0,3,69,2,false,false);
        for(Playback.Score x:new Playback.Score[]{slurred,separate})x.add(3,3,72,2,false,false);
        Playback connected=performance(slurred,96,0,6,100),changed=performance(separate,96,0,6,100);
        int transition=(int)Math.round(RATE*60.*3/(96*12));
        read(connected,transition);read(changed,transition);
        assertTrue(energy(read(connected,300))>energy(read(changed,300)));
    }

    @Test public void mutedCountdownAndLiveSwitchKeepBeatPhase(){
        Playback.Score empty=new Playback.Score();int beat=RATE/2;
        Playback p=new Playback(bank,empty,120,4,4,0,false,false,0,48,0,1,1,0,440);
        assertEquals(-48,p.tick(0));assertEquals(-1,p.tick(4*beat-1));assertEquals(0,p.tick(4*beat));
        assertEquals(0,energy(read(p,beat/2)),0);
        p.click(true);assertEquals(0,energy(read(p,beat/2)),0);
        assertTrue(energy(read(p,128))>1000);
        p.click(false);assertEquals(0,energy(read(p,4*beat-128)),0);
        p.click(true);assertTrue(energy(read(p,128))>1000);
        Playback solo=new Playback(bank,null,120,4,4,false,false,false,0,-1,0,1,0,440);
        solo.click(false);assertTrue(energy(read(solo,128))>1000);
    }

    @Test public void pickupBarAndHalfFrameUseTheSameDeviceClock(){
        Playback.Score score=new Playback.Score();score.bars=new int[]{0,3,51};
        Playback p=new Playback(bank,score,120,4,4,0,true,false,0,51,0,0,1,0,440);
        int boundary=(int)Math.round(RATE/8.0);
        read(p,boundary);assertEquals(2,p.tick(boundary-1));assertEquals(3,p.tick(boundary));
        assertTrue(energy(read(p,128))>1000);
    }

    @Test public void firstPassCanBePartialAndRepeatedPassesAccelerateWithoutDrift(){
        Playback.Score score=new Playback.Score();score.add(0,6,55,1,false,false);
        Playback p=new Playback(bank,score,60,4,4,100,false,true,12,24,0,0,1,60,440);
        assertEquals(0,energy(read(p,RATE)),0);assertTrue(energy(read(p,RATE/4))>300);
        assertEquals(12,p.tick(0));assertEquals(23,p.tick(RATE-1));
        assertEquals(0,p.tick(RATE));assertEquals(1,p.pass());
        assertEquals(12,p.tick(RATE+RATE/2));assertEquals(0,p.tick(2*RATE));
        assertEquals(2,p.pass());assertEquals(12,p.tick(2*RATE+RATE/3));
        Playback normal=new Playback(bank,new int[][]{{55,12},{0,12}},60,4,4,false,false,true,1,1,0,1,0,440,0);
        read(normal,2*RATE);assertEquals(1,normal.cursor(0));assertEquals(0,normal.cursor(RATE));
    }

    private static void drain(Player player)throws Exception{
        Field field=Player.class.getDeclaredField("worker");field.setAccessible(true);
        Thread worker=(Thread)field.get(player);worker.join(5000);
        if(worker.isAlive()){player.stop();fail("device did not drain");}
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void uiReceivesAbsoluteDuetTicksThroughSilentBarsAndCountIn()throws Exception{
        ScoreView view=new ScoreView(RuntimeEnvironment.getApplication());view.load(null,new int[]{62,64});
        Player player=new Player();List<Integer> ticks=new ArrayList<>();
        Duet duet=new Duet(new MusicXml.Song(),0,new int[]{0,48},Arrays.asList(
                new Duet.Event(0,12,36,1,false,false,false),new Duet.Event(0,48,0,2,false,false,false)));
        player.playDuet(view,duet,120,12,36,12,true,false,80,false,false,1,1,0,440,
                i->{assertSame(Looper.getMainLooper(),Looper.myLooper());ticks.add(i);},null,()->ticks.add(999));
        drain(player);
        assertEquals(-48,(int)ticks.get(0));assertTrue(ticks.contains(-1));assertTrue(ticks.contains(12));
        assertFalse(ticks.contains(0));assertEquals(35,(int)ticks.get(ticks.size()-2));
        assertEquals(999,(int)ticks.get(ticks.size()-1));
        ticks.clear();view.countListener=ticks::add;
        player.playRange(view,120,4,4,true,false,false,false,1,1,1,1,0,440,0,null);
        drain(player);assertEquals(Arrays.asList(4,3,2,1,0),ticks);assertEquals(1,view.index());
    }
}
