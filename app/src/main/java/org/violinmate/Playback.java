package org.violinmate;

import java.util.ArrayDeque;

/** One PCM timeline for the music, metronome, count-in and visual cursor. */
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

    private static final class Cue {
        final long frame;
        final int index;
        Cue(long frame, int index) { this.frame = frame; this.index = index; }
    }

    private final ArrayDeque<Cue> cues = new ArrayDeque<>();
    private final int[][] notes;
    private final int meter, unit, subdivision, first, last, speedStep, reference;
    private final boolean violin, click, loop;
    private final SampleBank bank;
    private final double intro;
    private int bpm, position;
    private double beatFrames, origin;
    private long frame, noteStart, noteEnd, ticks, pulse, nextClick;
    private short[] pulseSound;
    private int clickAge;
    private SampleBank.Voice voice;

    // A null score denotes a free-running metronome. All ranges include both endpoints.
    Playback(SampleBank bank, int[][] notes, int bpm, int beats, int unit, boolean violin,
             boolean click, boolean loop, int start, int end, int countInBars,
             int subdivision, int speedStep, int reference) {
        this.bank = bank;
        this.notes = notes;
        this.bpm = Math.max(20, Math.min(400, bpm));
        this.meter = Math.max(1, beats);
        this.unit = unit > 0 ? unit : 4;
        this.violin = violin;
        this.click = notes == null || click;
        this.loop = loop;
        this.first = this.position = start;
        this.last = end;
        this.subdivision = Math.max(1, Math.min(16, subdivision));
        this.speedStep = Math.max(0, Math.min(240, speedStep));
        this.reference = reference > 0 ? reference : 440;
        beatFrames = RATE * 60.0 / this.bpm;
        intro = notes == null ? 0 : Math.max(0, countInBars) * beatFrames * meter;
        noteEnd = Math.round(intro);
    }

    // Tuning reference uses a steady sine rather than a recording with natural pitch drift.
    static Playback referenceTone(int midi, int reference) {
        Playback p = new Playback(null, new int[0][], 60, 4, 4, false, false, false,
                0, -1, 0, 1, 0, reference);
        double omega = TAU * SampleBank.frequency(midi, p.reference) / RATE;
        p.noteEnd = RATE * 3;
        p.voice = age -> .35 * Math.sin(omega * age) * Math.min(1, age / 440.0);
        return p;
    }

    // Round only absolute event boundaries, never the duration of each note/pulse.
    private void beginPass(double at) {
        origin = at;
        ticks = pulse = 0;
        nextClick = Math.round(at);
        pulseSound = null;
        beatFrames = RATE * 60.0 / bpm;
        position = first;
    }

    private double boundary() {
        return origin + ticks * beatFrames * unit / TICKS_PER_WHOLE;
    }

    private boolean continues(int i){
        return i>=first&&i<last&&notes[i].length>2&&notes[i][2]==1&&notes[i][0]>0&&notes[i][0]==notes[i+1][0];
    }
    private boolean advance() {
        if (notes.length == 0) return false;
        if (ticks == 0) {
            beginPass(intro);
        } else if (position > last) {
            if (!loop) return false;
            if (bpm < 240) bpm = Math.min(240, bpm + speedStep);
            beginPass(boundary());
        }
        int[] note = notes[position];
        boolean sustain=continues(position-1);
        cues.addLast(new Cue(frame, position++));
        if(!sustain)noteStart = frame;
        ticks += Math.max(1, note[1]);
        noteEnd = Math.round(boundary());
        if(!sustain)voice = bank.voice(note[0], violin, reference);
        return true;
    }

    /** Drain only cues reached by the audio device; late UI ticks skip stale highlights. */
    int cursor(long played) {
        int index = -1;
        while (!cues.isEmpty() && cues.peekFirst().frame <= played) index = cues.removeFirst().index;
        return index;
    }

    long frames() { return frame; }

    int render(short[] pcm) {
        int count = 0;
        while (count < pcm.length) {
            if (notes != null && frame >= noteEnd && !advance()) break;
            if ((click || frame < Math.round(intro)) && frame >= nextClick) {
                int type = pulse % subdivision != 0 ? 2 : (pulse / subdivision) % meter == 0 ? 0 : 1;
                pulseSound = CLICKS[type];
                clickAge = 0;
                nextClick = Math.round(origin + ++pulse * beatFrames / subdivision);
            }
            double sample = 0;
            if (voice != null) {
                double release = continues(position-1)?1.0:Math.min(1.0, (noteEnd - frame) / (RATE * .020));
                sample = voice.sample(frame - noteStart) * release * 32767;
            }
            if (pulseSound != null && clickAge < pulseSound.length) sample += pulseSound[clickAge++];
            pcm[count++] = (short)Math.max(-32767, Math.min(32767, sample));
            frame++;
        }
        return count;
    }
}
