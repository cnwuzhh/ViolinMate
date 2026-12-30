package org.violinmate;

import java.io.*;

/** Pure JVM checks; run with assertions enabled from the project root (SAMPLES.md). */
public class PlayerTest {
    private static final int R = Playback.RATE;
    private static final SampleBank BANK = new SampleBank();
    private static final File ASSETS = new File("app/src/main/assets");

    private static int peak(short[] data, int start, int end) {
        int peak = 0;
        for (int i = start; i < end; i++) peak = Math.max(peak, Math.abs((int)data[i]));
        return peak;
    }

    private static short[] read(Playback p, int frames) {
        short[] data = new short[frames];
        int n = p.render(data);
        assert n == frames : n + " of " + frames;
        return data;
    }

    private static void samples() throws Exception {
        int[][] range = new int[42][2];
        for (int i = 0; i < range.length; i++) range[i] = new int[]{55 + i, 12};
        for (boolean bowed : new boolean[]{false, true}) {
            int[] calls = {0};
            BANK.prepare(file -> {
                calls[0]++;
                return new FileInputStream(new File(ASSETS, file));
            }, range, 0, 41, bowed);
            assert calls[0] == (bowed ? 15 : 12) : calls[0];
            SampleBank missing = new SampleBank();
            missing.prepare(file -> new ByteArrayInputStream(new byte[50]), range, 0, 41, bowed);
            for (int[] note : range) {
                SampleBank.Voice real = BANK.voice(note[0], bowed, 442);
                SampleBank.Voice synth = missing.voice(note[0], bowed, 442);
                double energy = 0, error = 0;
                for (int i = 0; i < R / 3; i++) {
                    double sample = real.sample(i);
                    energy += sample * sample;
                    error += Math.abs(sample - synth.sample(i));
                }
                assert energy > 1 && error > 1 : note[0];
            }
        }
        SampleBank.Voice violin = BANK.voice(69, true, 440);
        double sustain = 0;
        for (int i = 8*R; i < 9*R; i++) sustain += Math.abs(violin.sample(i));
        assert sustain > 100;
    }

    private static void score() {
        // One sustained attack, but still advance the visual cursor at a tie.
        Playback tied=new Playback(BANK,new int[][]{{69,12,1},{69,12}},120,4,4,true,false,false,0,1,0,1,0,440);
        Playback held=new Playback(BANK,new int[][]{{69,24}},120,4,4,true,false,false,0,0,0,1,0,440);
        assert java.util.Arrays.equals(read(tied,R),read(held,R));
        assert tied.cursor(R/2-1)==0 && tied.cursor(R/2)==1;
        Playback clipped=new Playback(BANK,new int[][]{{69,12,1},{69,12}},120,4,4,true,false,false,0,0,0,1,0,440);
        Playback separate=new Playback(BANK,new int[][]{{69,12}},120,4,4,true,false,false,0,0,0,1,0,440);
        assert java.util.Arrays.equals(read(clipped,R/2),read(separate,R/2));
        int[][] notes = {{71, 6}, {0, 6}, {69, 12}, {71, 12}};
        // 6/8, beat = eighth, 120 BPM. Six count-in clicks, one rest, one quarter note.
        Playback p = new Playback(BANK, notes, 120, 6, 8, false, false, false, 1, 2, 1, 1, 0, 440);
        short[] out = read(p, 9*R/2);
        assert p.render(new short[256]) == 0;
        assert p.cursor(3*R-1) == -1 && p.cursor(3*R) == 1;
        assert p.cursor(7*R/2-1) == -1 && p.cursor(7*R/2) == 2;
        for (int b = 0; b < 6; b++) assert peak(out, b*R/2, b*R/2+1200) > 5000;
        assert peak(out, 3*R, 7*R/2) == 0;
        assert peak(out, 7*R/2, 4*R) > 2000;
        // First cycle 1.5 s at 60 BPM, second 0.75 s at 120 BPM. No repeated count-in.
        p = new Playback(BANK, notes, 60, 2, 4, true, true, true, 1, 2, 1, 1, 60, 440);
        read(p, 5*R);
        assert p.cursor(2*R) == 1 && p.cursor(5*R/2) == 2;
        assert p.cursor(7*R/2) == 1 && p.cursor(15*R/4) == 2;
        assert p.cursor(17*R/4) == 1;
        // Fractional frames on triplet boundaries must not accumulate rounding drift.
        int[][] triplets = new int[300][2];
        for (int[] n : triplets) n[1] = 4;
        p = new Playback(BANK, triplets, 137, 4, 4, true, false, false, 0, 299, 0, 3, 0, 440);
        short[] block = new short[512];
        while (p.render(block) > 0) { /* drain */ }
        assert p.frames() == Math.round(100 * 60.0 * R / 137);
    }

    private static void metronomeAndTone() {
        Playback p = new Playback(BANK, null, 120, 3, 4, true, false, false, 0, -1, 0, 3, 0, 440);
        short[] out = read(p, 5*R);
        for (int i = 0; i < 30; i++) {
            int volume = peak(out, i*R/6, i*R/6+2000);
            assert i%9 == 0 ? volume > 9500 : i%3 == 0 ? volume > 6500 && volume < 9000 : volume > 3500 && volume < 6000;
        }
        p = Playback.referenceTone(69, 443);
        out = read(p, 3*R);
        int count = 0;
        for (int i = R; i < 2*R; i++) if (out[i] <= 0 && out[i+1] > 0) count++;
        assert count == 443 : count;
        assert p.render(new short[10]) == 0;
    }

    public static void main(String[] args) throws Exception {
        samples();
        score();
        metronomeAndTone();
        System.out.println("PlayerTest passed");
    }
}
