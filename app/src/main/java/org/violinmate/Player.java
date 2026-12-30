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

/** One active demonstration, reference pitch or metronome. Start on the main thread. */
public class Player {
    private static final int BLOCK = 512;
    private final SampleBank bank = new SampleBank();
    private volatile Thread worker;

    public Player() {}

    public synchronized void stop() {
        Thread old = worker;
        worker = null;
        if (old != null) old.interrupt();
    }

    public void play(ScoreView view, int bpm, int beats, int unit, boolean violin, boolean click,
                     boolean loop, boolean metroOnly, int start, int end, int countInBars,
                     int subdivision, int speedStep, int reference, Runnable onCompleted) {
        int[][] notes = metroOnly ? null : view.performance();
        int first = metroOnly ? 0 : Math.max(0, Math.min(start, notes.length - 1));
        int last = metroOnly ? -1 : end < 0 ? notes.length - 1 : Math.max(first, Math.min(end, notes.length - 1));
        Playback music = new Playback(bank, notes, bpm, beats, unit, violin, click, loop,
                first, last, countInBars, subdivision, speedStep, reference);
        AssetManager assets = view.getContext().getAssets();
        Runnable prepare = metroOnly ? null : () -> bank.prepare(assets::open, notes, first, last, violin);
        start(music, metroOnly ? null : view, prepare, onCompleted);
    }

    /** Preview without moving the cursor or using the selected note's full duration. */
    void preview(ScoreView view,int midi,boolean violin,int reference) {
        int[][] notes={{midi,12}};
        Playback music=new Playback(bank,notes,128,4,4,violin,false,false,0,0,0,1,0,reference);
        AssetManager assets=view.getContext().getAssets();
        start(music,null,()->bank.prepare(assets::open,notes,0,0,violin),null);
    }

    public void tone(ScoreView view, int midi, int reference) {
        start(Playback.referenceTone(midi, reference), null, null, null);
    }

    private synchronized void start(Playback music, ScoreView view, Runnable prepare, Runnable completed) {
        stop();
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
                finished = stream(track, music, main, view, version);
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
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min, 8 * BLOCK)).build();
    }

    private boolean stream(AudioTrack track, Playback music, Handler main, ScoreView view, int version)
            throws InterruptedException {
        Thread owner = Thread.currentThread();
        short[] pcm = new short[BLOCK];
        int offset = 0, count = 0, padding = track.getBufferSizeInFrames();
        long played = 0, previous = 0;
        boolean ended = false;
        while (worker == owner) {
            long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            played += (head - previous) & 0xffffffffL;
            previous = head;
            int index = music.cursor(played);
            if (index >= 0 && view != null) {
                main.post(() -> {
                    if (worker != owner) return;
                    if (view.generation() != version) stop();
                    else view.select(index);
                });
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
