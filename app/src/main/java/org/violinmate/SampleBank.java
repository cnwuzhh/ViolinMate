package org.violinmate;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** WAV assets are deliberately canonical mono PCM16; no external decoder or network. */
final class SampleBank {
    interface Source { InputStream open(String file) throws IOException; }
    interface Voice { double sample(long age); }
    private static final int RATE = 22050;
    private static final int[] VIOLIN = {55,57,60,64,67,69,72,76,79,81,84,88,91,93,96};
    private static final int[] PIANO = {53,57,61,65,69,73,77,81,85,89,93,97};
    private final short[][] piano = new short[128][], violin = new short[128][];
    private static final Voice REST = age -> 0;

    private static int root(int key, boolean bowed) {
        int[] keys = bowed ? VIOLIN : PIANO;
        int best = keys[0];
        for (int k : keys) if (Math.abs(k - key) < Math.abs(best - key)) best = k;
        return best;
    }

    // Only read files before starting AudioTrack. Loads at most 4.1 MiB across both banks.
    void prepare(Source source, int[][] notes, int first, int last, boolean bowed) {
        boolean[] required = new boolean[128];
        for (int i=first;i<=last;i++) {
            int key=notes[i][0];
            if (key>0 && key<128) required[key]=true;
        }
        prepare(source,required,bowed);
    }

    synchronized void prepare(Source source, boolean[] required, boolean bowed) {
        short[][] bank = bowed ? violin : piano;
        boolean[] attempted = new boolean[128];
        for (int key = 1; key < required.length && !Thread.currentThread().isInterrupted(); key++) {
            if (!required[key]) continue;
            int k = root(key, bowed);
            if (bank[k] != null || attempted[k]) continue;
            attempted[k] = true;
            try (InputStream input = source.open("instruments/" + (bowed ? "v" : "p") + k + ".wav")) {
                bank[k] = decode(input);
            } catch (IOException | RuntimeException ignored) {
                // A missing or damaged asset only affects notes mapped to that root.
            }
        }
    }

    static short[] decode(InputStream input) throws IOException {
        DataInputStream stream = new DataInputStream(input);
        byte[] header = new byte[44];
        stream.readFully(header);
        ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int bytes = h.getInt(40);
        if (h.getInt(0) != 0x46464952 || h.getInt(8) != 0x45564157 || h.getInt(12) != 0x20746d66
                || h.getInt(16) != 16 || h.getShort(20) != 1 || h.getShort(22) != 1
                || h.getInt(24) != RATE || h.getShort(34) != 16 || h.getInt(36) != 0x61746164
                || bytes < 2 * RATE || bytes > 10 * RATE || bytes % 2 != 0) {
            throw new IOException("Invalid PCM sample");
        }
        short[] samples = new short[bytes / 2];
        byte[] block = new byte[8192];
        ByteBuffer buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
        for (int offset = 0; offset < bytes; offset += block.length) {
            int count = Math.min(bytes - offset, block.length);
            stream.readFully(block, 0, count);
            buffer.asShortBuffer().get(samples, offset / 2, count / 2);
        }
        return samples;
    }

    static double frequency(int midi, int reference) {
        return reference * Math.pow(2, (midi - 69) / 12.0);
    }

    Voice voice(int key, boolean bowed, int reference) {
        if (key <= 0) return REST;
        int k = root(key, bowed);
        short[] data = (bowed ? violin : piano)[k];
        double hz = frequency(key, reference);
        if (!bowed && key < PIANO[0] - 6) return bass(data, hz);
        if (data == null || Math.abs(key - k) > 6) return synth(hz, bowed);
        double step = hz / frequency(k, 440) * RATE / Playback.RATE;
        // Keep the bow attack, crossfade a central sustained region on long tones.
        int end = data.length - RATE / 4, cycle = end - RATE / 2;
        int fade = RATE / 10;
        return age -> {
            double x = age * step;
            if (bowed && x >= end) x = end - cycle + (x - end) % cycle;
            if (x >= data.length - 1) return 0;
            double y = interpolate(data, x);
            if (bowed && x >= end - fade) {
                double t = (x - end + fade) / fade;
                y += t * (interpolate(data, x - cycle) - y);
            }
            return y / 42500.0;
        };
    }

    // The bundled upright starts at F3. Reuse its recorded hammer and soundboard
    // at the second partial rather than stretching a hammer transient over several
    // octaves. Add the missing fundamental and slightly inharmonic low strings.
    private static Voice bass(short[] data, double hz) {
        double step = 2*hz/frequency(PIANO[0],440)*RATE/Playback.RATE;
        double omega = 2*Math.PI*hz/Playback.RATE;
        return age -> {
            double phase=age*omega, t=age/(double)Playback.RATE;
            double attack=Math.min(1,t/.012);
            double fundamental=.19*Math.sin(phase)+.052*Math.sin(phase*1.0016);
            double strings=.062*Math.sin(phase*3.002)+.025*Math.sin(phase*4.006);
            double x=age*step;
            double upright=data==null ? .1*Math.sin(phase*2.0007)*Math.exp(-2.0*t)*attack
                    : x<data.length-1 ? interpolate(data,x)/77000.0 : 0;
            return upright+attack*(fundamental*Math.exp(-1.12*t)+strings*Math.exp(-2.3*t));
        };
    }

    private static double interpolate(short[] data, double x) {
        int i = (int)x;
        return data[i] + (data[i + 1] - data[i]) * (x - i);
    }

    private static Voice synth(double hz, boolean bowed) {
        return age -> {
            double t = age / (double)Playback.RATE, a = 2 * Math.PI * hz * t;
            if (bowed) {
                a += hz * 0.00065 * Math.sin(2 * Math.PI * 5.4 * t) * Math.min(1, t * 4);
                double wave = Math.sin(a) + .45 * Math.sin(2*a) + .32 * Math.sin(3*a)
                        + .21 * Math.sin(4*a) + .14 * Math.sin(5*a) + .09 * Math.sin(7*a);
                return .32 * wave * Math.min(1, t / .041);
            }
            double wave = Math.sin(a) + .17 * Math.sin(a * 1.0014)
                    + Math.exp(-2.8*t) * (.39 * Math.sin(a*2.0008) + .22 * Math.sin(a*3.003))
                    + .17 * Math.exp(-15*t) * Math.sin(a*5.012);
            return .43 * wave * Math.min(1, t / .004) * Math.exp(-1.25*t);
        };
    }
}
