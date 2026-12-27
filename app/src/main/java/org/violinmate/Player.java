package org.violinmate;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.util.Log;

/** Monophonic PCM demonstration player. Start on the UI thread. */
public class Player {
    private static final int RATE=44100, BLOCK=512;
    private static final double TAU=2*Math.PI;
    private volatile Thread worker;

    public Player() {}

    public synchronized void stop() {
        Thread t=worker;
        worker=null;
        if(t!=null) t.interrupt();
    }

    public synchronized void play(ScoreView view,int bpm,int beats,boolean violin,
                                  boolean click,boolean loop,boolean metronomeOnly) {
        stop();
        final int[][] notes=metronomeOnly?null:view.notes();
        final int start=metronomeOnly?0:view.index();
        final int version=metronomeOnly?0:view.generation();
        final double beat=RATE*60.0/Math.max(20,Math.min(400,bpm));
        final int meter=Math.max(1,beats);
        worker=new Thread(() -> {
            AudioTrack track=null;
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                int min=AudioTrack.getMinBufferSize(RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
                track=new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min,8*BLOCK)).build();
                if(worker!=Thread.currentThread()) return;
                track.play();
                stream(track,view,version,notes,start,beat,meter,violin,click || metronomeOnly,loop);
            } catch(InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch(RuntimeException ex) {
                Log.e("ViolinMate","Audio playback failed",ex);
            } finally {
                if(track!=null) {
                    try { if(track.getPlayState()==AudioTrack.PLAYSTATE_PLAYING) { track.pause(); track.flush(); } }
                    finally { track.release(); }
                }
            }
        },"ViolinMate-audio");
        worker.start();
    }

    private void stream(AudioTrack track,ScoreView view,int version,int[][] notes,int start,
                        double beat,int meter,boolean violin,boolean click,boolean loop) throws InterruptedException {
        Thread owner=Thread.currentThread();
        short[] pcm=new short[BLOCK];
        long frame=0,beatNo=0,beatStart=0,nextBeat=Math.round(beat);
        long noteStart=0,noteEnd=0,eighths=0,shownUntil=0,shownEighths=0;
        long played=0,previous=0;
        int pos=start,shown=start;
        double hz=0;
        boolean ended=false;
        int tail=track.getBufferSizeInFrames();
        // Keep display timing tied to consumed frames, not the buffered write position.
        while(worker==owner) {
            long head=Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            played+=(head-previous)&0xffffffffL;
            previous=head;
            if(notes!=null && played>=shownUntil && (loop || shown<notes.length)) {
                if(shown==notes.length) shown=0;
                final int index=shown++;
                shownEighths+=notes[index][1];
                shownUntil=Math.round(shownEighths*beat/2);
                view.post(() -> {
                    if(worker!=owner) return;
                    if(view.generation()!=version) stop();
                    else view.select(index);
                });
            }
            if(ended) {
                if(played>=frame) return;
                // A short final note may not fill the device's startup buffer.
                if(tail>0) {
                    java.util.Arrays.fill(pcm,(short)0);
                    int n=track.write(pcm,0,Math.min(tail,BLOCK),AudioTrack.WRITE_NON_BLOCKING);
                    if(n<0) throw new IllegalStateException("AudioTrack.write: "+n);
                    tail-=n;
                }
                Thread.sleep(5); continue;
            }
            int count=0;
            while(count<BLOCK) {
                if(notes!=null && frame>=noteEnd) {
                    if(pos==notes.length) {
                        if(!loop) { ended=true; break; }
                        pos=0;
                    }
                    noteStart=frame;
                    eighths+=notes[pos][1];
                    noteEnd=Math.round(eighths*beat/2);
                    hz=440*Math.pow(2,(notes[pos++][0]-69)/12.0);
                }
                if(frame>=nextBeat) {
                    beatStart=frame; beatNo++; nextBeat=Math.round((beatNo+1)*beat);
                }
                double sample=0;
                if(notes!=null) {
                    double t=(frame-noteStart)/(double)RATE;
                    double release=Math.min(1,(noteEnd-frame)/(RATE*0.024));
                    sample=tone(hz,t,violin)*release;
                }
                if(click && frame-beatStart<RATE*0.043) {
                    double t=(frame-beatStart)/(double)RATE;
                    boolean accent=beatNo%meter==0;
                    sample+=(accent?0.38:0.26)*Math.sin(TAU*(accent?1760:1100)*t)*Math.exp(-118*t);
                }
                pcm[count++]=(short)(Math.max(-1,Math.min(1,sample))*31000);
                frame++;
            }
            int offset=0;
            while(offset<count && worker==owner) {
                int written=track.write(pcm,offset,count-offset,AudioTrack.WRITE_NON_BLOCKING);
                if(written<0) throw new IllegalStateException("AudioTrack.write: "+written);
                if(written==0) Thread.sleep(3);
                offset+=written;
            }
        }
    }

    private static double tone(double hz,double t,boolean violin) {
        double a=TAU*hz*t;
        if(violin) {
            // Smooth bow onset and a small, delayed vibrato.
            a+=hz*0.00065*Math.sin(TAU*5.4*t)*Math.min(1,t*4);
            double wave=Math.sin(a)+0.45*Math.sin(2*a)+0.32*Math.sin(3*a)
                    +0.21*Math.sin(4*a)+0.14*Math.sin(5*a)+0.09*Math.sin(7*a);
            return 0.32*wave*Math.min(1,t/0.041)*(0.93+0.07*Math.sin(TAU*5.4*t));
        }
        // Slightly stretched partials decay faster than the piano fundamental.
        double wave=Math.sin(a)+0.17*Math.sin(a*1.0014)
                +Math.exp(-2.8*t)*(0.39*Math.sin(a*2.0008)+0.22*Math.sin(a*3.003))
                +0.17*Math.exp(-15*t)*Math.sin(a*5.012);
        return 0.43*wave*Math.min(1,t/0.004)*Math.exp(-1.25*t);
    }
}
