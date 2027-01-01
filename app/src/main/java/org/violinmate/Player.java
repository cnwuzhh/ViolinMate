package org.violinmate;

import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import java.util.Arrays;
import java.util.function.IntConsumer;

/** One active demonstration, reference pitch or metronome. Start on the main thread. */
public class Player {
    private static final int BLOCK = 256;
    private final SampleBank bank = new SampleBank();
    private volatile Thread worker;
    private volatile Playback performing;

    /** Update an active performance without flushing its device clock. */
    public void click(boolean enabled) {
        Playback music=performing;
        if(music!=null)music.click(enabled);
    }

    public Player() {}

    public synchronized void stop() {
        Thread old = worker;
        performing = null;
        worker = null;
        if (old != null) old.interrupt();
    }

    public void play(ScoreView view, int bpm, int beats, int unit, boolean violin, boolean click,
                     boolean loop, boolean metroOnly, int start, int end, int countInBars,
                     int subdivision, int speedStep, int reference, Runnable onCompleted) {
        playRange(view,bpm,beats,unit,violin,click,loop,metroOnly,start,end,countInBars,
                subdivision,speedStep,reference,start,onCompleted);
    }

    public void playRange(ScoreView view, int bpm, int beats, int unit, boolean violin, boolean click,
                          boolean loop, boolean metroOnly, int start, int end, int countInBars,
                          int subdivision, int speedStep, int reference, int loopStart, Runnable onCompleted) {
        int[][] notes = metroOnly ? null : view.performance();
        int first = metroOnly ? 0 : Math.max(0, Math.min(start, notes.length - 1));
        int last = metroOnly ? -1 : end < 0 ? notes.length - 1 : Math.max(first, Math.min(end, notes.length - 1));
        int repeatFrom=loop?Math.max(0,Math.min(first,loopStart)):first;
        Playback music = new Playback(bank, notes, bpm, beats, unit, violin, click, loop,
                first, last, countInBars, subdivision, speedStep, reference,repeatFrom);
        AssetManager assets = view.getContext().getAssets();
        Runnable prepare = metroOnly ? null : () -> bank.prepare(assets::open, notes, repeatFrom, last, violin);
        start(music, metroOnly ? null : view, prepare, null, null, onCompleted, true);
    }

    public void playDuet(ScoreView view,Duet duet,int bpm,int startTick,int endTick,int loopTick,
                         boolean piano,boolean violin,int volume,boolean click,boolean loop,
                         int countInBars,int subdivision,int speedStep,int reference,
                         IntConsumer position,Runnable onLoop,Runnable onCompleted) {
        int end=Math.max(0,Math.min(endTick,duet.length()));
        int from=Math.max(0,Math.min(startTick,end));
        int repeatFrom=loop?Math.max(0,Math.min(loopTick,from)):from;
        Playback.Score events=new Playback.Score();
        events.bars=duet.bars;
        for(Duet.Event n:duet.events){
            if(n.tick>=end)break;
            if(n.staff==2?violin:piano)events.add(n.tick,n.duration,n.pitch,n.staff,n.tie,n.slur);
        }
        Playback music=new Playback(bank,events,bpm,duet.beats,duet.unit,volume,click,loop,
                from,end,repeatFrom,countInBars,subdivision,speedStep,reference);
        AssetManager assets=view.getContext().getAssets();
        start(music,view,()->music.prepare(assets::open),position==null?tick->{}:position,onLoop,onCompleted,true);
    }

    /** Convenience overloads for callers without a distinct repeat start or loop hook. */
    public void playDuet(ScoreView view,Duet duet,int bpm,int startTick,int endTick,int loopTick,
                         boolean piano,boolean violin,int volume,boolean click,boolean loop,
                         int countInBars,int subdivision,int speedStep,int reference,
                         IntConsumer position,Runnable onCompleted) {
        playDuet(view,duet,bpm,startTick,endTick,loopTick,piano,violin,volume,click,loop,countInBars,
                subdivision,speedStep,reference,position,null,onCompleted);
    }
    public void playDuet(ScoreView view,Duet duet,int bpm,int startTick,int endTick,
                         boolean piano,boolean violin,int volume,boolean click,boolean loop,
                         int countInBars,int subdivision,int speedStep,int reference,
                         IntConsumer position,Runnable onCompleted) {
        playDuet(view,duet,bpm,startTick,endTick,startTick,piano,violin,volume,click,loop,countInBars,
                subdivision,speedStep,reference,position,null,onCompleted);
    }

    /** Preview without moving the cursor or using the selected note's full duration. */
    void preview(ScoreView view,int midi,boolean violin,int reference) {
        int[][] notes={{midi,12}};
        Playback music=new Playback(bank,notes,128,4,4,violin,false,false,0,0,0,1,0,reference);
        AssetManager assets=view.getContext().getAssets();
        start(music,null,()->bank.prepare(assets::open,notes,0,0,violin),null,null,null,false);
    }

    public void tone(ScoreView view, int midi, int reference) {
        start(Playback.referenceTone(midi, reference), null, null, null, null, null, false);
    }

    private synchronized void start(Playback music, ScoreView view, Runnable prepare, IntConsumer position,
                                    Runnable onLoop, Runnable completed, boolean liveClick) {
        stop();
        performing = liveClick ? music : null;
        Handler main = new Handler(Looper.getMainLooper());
        int version = view == null ? 0 : view.generation();
        worker = new Thread(() -> {
            Thread owner = Thread.currentThread();
            AudioTrack track = null;
            boolean finished = false;
            try {
                if (prepare != null) prepare.run();
                if (owner != worker) return;
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                track = output();
                if (owner != worker) return;
                track.play();
                finished = stream(track, music, main, view, version, position, onLoop);
            } catch (InterruptedException cancelled) {
                owner.interrupt();
            } catch (RuntimeException problem) {
                Log.e("ViolinMate", "Audio playback failed", problem);
            } finally {
                if (track != null) {
                    try {
                        if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                            track.pause();
                            track.flush();
                        }
                    } finally {
                        track.release();
                    }
                }
                boolean normal = finished;
                main.post(() -> finish(owner, normal, view, version, completed));
            }
        }, "ViolinMate-audio");
        worker.start();
    }

    private synchronized void finish(Thread owner, boolean normal, ScoreView view, int version, Runnable done) {
        if (worker != owner) return; // stopped or replaced even after the last write
        performing = null;
        worker = null;
        if (normal && done != null && (view == null || view.generation() == version)) done.run();
    }

    private static AudioTrack output() {
        int min = AudioTrack.getMinBufferSize(Playback.RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Playback.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min, 8 * BLOCK)).build();
    }

    private boolean stream(AudioTrack track, Playback music, Handler main, ScoreView view, int version,
                           IntConsumer position, Runnable onLoop)
            throws InterruptedException {
        Thread owner = Thread.currentThread();
        short[] pcm = new short[BLOCK];
        int offset = 0, count = 0, padding = track.getBufferSizeInFrames();
        long played = 0, previous = 0, pass=0;
        int lastTick=Integer.MIN_VALUE, lastCount=0;
        boolean ended = false;
        while (worker == owner) {
            long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            played += (head - previous) & 0xffffffffL;
            previous = head;
            if(view!=null){
                final int value=position==null?music.cursor(played):music.tick(played);
                final int remaining=music.countIn(played);
                boolean looped=pass!=music.pass();
                boolean countdown=position==null && remaining!=lastCount;
                boolean changed=position==null?value>=0:value!=lastTick || looped;
                if(changed || countdown || looped){
                    main.post(()->{
                        if(worker!=owner)return;
                        if(view.generation()!=version){stop();return;}
                        if(looped && onLoop!=null)onLoop.run();
                        if(countdown)view.countIn(remaining);
                        if(worker!=owner || !changed)return;
                        if(position!=null)position.accept(value);else view.select(value);
                    });
                    pass=music.pass();lastTick=value;lastCount=remaining;
                }
            }
            if (offset == count && !ended) {
                offset = 0;
                count = music.render(pcm);
                ended = count == 0;
                if (ended) Arrays.fill(pcm, (short)0);
            }
            if (ended && played >= music.frames()) return true;
            // Start even the shortest last note on devices requiring a full output buffer.
            int size = ended ? Math.min(padding, BLOCK) : count - offset;
            int n = size == 0 ? 0 : track.write(pcm, offset, size, AudioTrack.WRITE_NON_BLOCKING);
            if (n < 0) throw new IllegalStateException("AudioTrack.write: " + n);
            if (n == 0) Thread.sleep(3);
            if (ended) padding -= n;
            else offset += n;
        }
        return false;
    }
}
