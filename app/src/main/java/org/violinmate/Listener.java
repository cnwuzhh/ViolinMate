package org.violinmate;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.util.Objects;
import java.util.function.DoubleConsumer;

/** Monophonic violin input. The caller must obtain RECORD_AUDIO before start(). */
public final class Listener {
    private static final int RATE = 44100;
    private static final int HOP = 2048;
    private static final int MIN_LAG = RATE / 3200;
    private static final int MAX_LAG = RATE / 130;
    private final Handler main = new Handler(Looper.getMainLooper());
    // The duet input and pitch listener never open a device over a retiring session.
    private static final Object microphone = new Object();
    private volatile long generation;
    private TakeRecorder recorder;

    public Listener() {}

    interface PcmSink {
        // Only newly read samples, not the overlapping YIN window; consume before returning.
        void samples(short[] pcm, int offset, int length);
        void failed();
    }

    void setRecorder(TakeRecorder recorder) { this.recorder = recorder; }
    void startPcm(PcmSink sink) { launch(null, Objects.requireNonNull(sink)); }

    public interface FrameCallback {
        void onFrame(double hz, double level);
    }

    /** Replaces any previous session. Reports Hz, 0 for silence/unvoiced, -1 on failure. */
    public void start(DoubleConsumer onHz) {
        Objects.requireNonNull(onHz);
        // Bind to this session once. A read completing after a rapid restart cannot enter a new take.
        launch((hz, level) -> onHz.accept(hz), recorder == null ? null : recorder.followSink());
    }

    /** Same pitch contract; the tuner never records practice audio. */
    public void startWithLevel(FrameCallback onHz) {
        launch(Objects.requireNonNull(onHz), null);
    }

    private synchronized void launch(FrameCallback onHz, PcmSink sink) {
        long id = ++generation;
        new Thread(() -> {
            // Serialize teardown and reopen, even on a rapid stop/start.
            synchronized (microphone) {
                if (generation != id) return;
                try {
                    record(id, onHz, sink);
                } catch (RuntimeException failure) {
                    if (id == generation && sink != null) sink.failed();
                    if (onHz != null) post(id, onHz, -1, 0);
                }
            }
        }, "ViolinMate-mic").start();
    }

    /** Invalidate queued callbacks immediately. The worker releases the mic after its read. */
    public synchronized void stop() {
        ++generation;
    }

    private void post(long id, FrameCallback callback, double hz, double level) {
        main.post(() -> {
            if (generation == id) callback.onFrame(hz, level);
        });
    }

    private void record(long id, FrameCallback callback, PcmSink sink) {
        int channel = AudioFormat.CHANNEL_IN_MONO;
        int format = AudioFormat.ENCODING_PCM_16BIT;
        int minBytes = AudioRecord.getMinBufferSize(RATE, channel, format);
        if (minBytes <= 0) throw new IllegalStateException("Unsupported audio format");
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, channel,
                format, Math.max(minBytes, HOP * 4));
        try {
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException();
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                throw new IllegalStateException();
            short[] frame = new short[callback == null ? 512 : HOP + MAX_LAG];
            double[] difference = callback == null ? null : new double[MAX_LAG + 1];
            int filled = 0;
            while (id == generation) {
                int count = mic.read(frame, filled, frame.length - filled, AudioRecord.READ_BLOCKING);
                if (count <= 0) throw new IllegalStateException("Microphone read failed");
                if (id != generation) return;
                if (sink != null) sink.samples(frame, filled, count);
                if (callback == null) continue;
                filled += count;
                if (filled != frame.length) continue;
                double energy = 0;
                for (int i = 0; i < HOP; i++) energy += frame[i] * (double) frame[i];
                post(id, callback, pitch(frame, difference), Math.sqrt(energy / HOP) / 32768.0);
                System.arraycopy(frame, HOP, frame, 0, MAX_LAG);
                filled = MAX_LAG;
            }
        } finally {
            try {
                if (mic.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) mic.stop();
            } finally {
                mic.release();
            }
        }
    }

    // YIN cumulative mean normalized difference, then interpolate the first good minimum.
    private static double pitch(short[] x, double[] d) {
        double sum = 0, energy = 0;
        for (int i = 0; i < HOP; i++) {
            sum += x[i];
            energy += (double) x[i] * x[i];
        }
        if (energy - sum * sum / HOP < HOP * 80.0 * 80) return 0;
        double total = 0;
        d[0] = 1;
        for (int lag = 1; lag <= MAX_LAG; lag++) {
            double error = 0;
            for (int i = 0; i < HOP; i++) {
                double delta = x[i] - x[i + lag];
                error += delta * delta;
            }
            total += error;
            d[lag] = total == 0 ? 1 : error * lag / total;
            int p = lag - 1;
            if (p < MIN_LAG || d[p] >= 0.16 || d[p] > d[p - 1] || d[p] >= d[lag]) continue;
            double offset = 0.5 * (d[p - 1] - d[lag]) / (d[p - 1] + d[lag] - 2 * d[p]);
            return RATE / (p + offset);
        }
        return 0;
    }
}
