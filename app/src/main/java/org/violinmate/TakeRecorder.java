package org.violinmate;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.IntConsumer;
import static org.violinmate.Lang.tr;

/** Opt-in practice audio, scoped to one score in this activity. No files or persistence.
 * All commands are issued on the UI thread. Only the microphone thread feeds PCM. */
final class TakeRecorder {
    interface Retry { void run(int fromBar, int toBar, boolean follow); }
    IntConsumer position;
    Retry retry;

    private static final int RATE = 22050, BLOCK = 8192;
    // Bound the active pass and the previous replay independently; never grow a contiguous array.
    private static final int LIMIT = (int)Math.min(600L * RATE, Runtime.getRuntime().maxMemory() / 16);
    private final Main a;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener duet = new Listener();
    private Input input;
    private Take latest;
    private AlertDialog dialog;
    private volatile Thread worker;

    TakeRecorder(Main a) { this.a = a; }

    /** Offsets are actual capture frame counts, not inferred from BPM. A player can
     * spend an arbitrary time finding a pitch, or skip ahead without playing. */
    static final class Take {
        final String song;
        final boolean follow;
        boolean piano;
        final ArrayList<short[]> blocks = new ArrayList<>();
        final ArrayList<Integer> bars = new ArrayList<>(), starts = new ArrayList<>();
        int size, low, high;
        boolean loop;
        private int pending = -1, carry;
        private boolean odd, rewind;

        Take(String song, boolean follow) { this.song = song; this.follow = follow; }
        void newPass() { rewind = true; }
        void mark(int bar) {
            if (bar < 0) return;
            if (bar < pending) rewind = true;
            pending = bar;
        }
        // Defer committing a boundary until the first new sample. Skip empty bars, and
        // don't throw away a completed pass when Stop lands on the loop transition.
        boolean append(short[] data, int offset, int count) {
            if (count == 0 || pending < 0) return true;
            if (rewind) {
                blocks.clear(); bars.clear(); starts.clear(); size = 0;
                odd = rewind = false;
            }
            if (size == LIMIT) return false;
            int end = offset + count;
            if ((odd || count > 1) && (bars.isEmpty() || bars.get(bars.size()-1) != pending)) {
                bars.add(pending); starts.add(size);
            }
            while (offset < end) {
                if (!odd) { carry = data[offset++]; odd = true; }
                if (offset == end) break;
                if (size == LIMIT) return false;
                if (size % BLOCK == 0) blocks.add(new short[BLOCK]);
                // 44.1 kHz mono -> 22.05 kHz. Preserve pairs across partial reads.
                blocks.get(size / BLOCK)[size % BLOCK] = (short)((carry + data[offset++]) / 2);
                odd = false; size++;
            }
            return true;
        }
        int end(int inclusive) { return inclusive+1 == starts.size() ? size : starts.get(inclusive+1); }
    }

    private boolean permitted() {
        return a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    private boolean live() { return !a.isFinishing() && !a.isDestroyed(); }
    private final class Input implements Listener.PcmSink {
        final Take take;
        boolean closed, failed, full;
        Input(boolean follow) { take = new Take(a.id, follow); }
        @Override public synchronized void samples(short[] pcm, int off, int count) {
            if (closed || failed || full) return;
            if (!permitted()) { failed(); return; }
            if (!take.append(pcm, off, count)) {
                full = true;
                main.post(() -> {
                    if (input != this) return;
                    if (!take.follow) duet.stop();
                    if (live()) a.hint(tr("已达到临时录音上限，仅保留已录部分", "Recording limit reached. Only captured audio is available."));
                });
            }
        }
        @Override public synchronized void failed() {
            if (closed || failed) return;
            failed = true;
            main.post(() -> {
                if (input != this) return;
                detach();
                if (live()) a.hint(tr("录音中断，请检查麦克风权限及占用", "Recording interrupted. Check microphone access."));
            });
        }
    }

    boolean playedPiano(){return available()&&latest.piano;}
    boolean available() { return latest != null && latest.song.equals(a.id); }
    boolean recording() {
        Input in = input;
        if (in == null) return false;
        synchronized (in) { return !in.full && !in.failed; }
    }
    Listener.PcmSink followSink() { return input != null && input.take.follow ? input : null; }

    // Call before Listener.start for follow, or on the first audible score cue AFTER count-in for duet.
    void start(boolean follow) {
        cancel();
        if (!live() || a.id == null) return;
        if (!permitted()) { a.hint(tr("录音需要麦克风权限", "Allow microphone access to record.")); return; }
        input = new Input(follow);input.take.piano=!follow&&a.band.keys();
        if (!follow) duet.startPcm(input);
    }
    void mark(int zeroBasedBar) {
        Input in = input;
        if (in != null) synchronized (in) { in.take.mark(zeroBasedBar); }
    }
    // Required for a one-bar loop, where bar numbers alone cannot detect a repeat.
    void newPass() {
        Input in = input;
        if (in != null) synchronized (in) { in.take.newPass(); }
    }
    private Take detach() {
        Input in = input;
        if (in == null) return null;
        input = null;
        if (!in.take.follow) duet.stop();
        synchronized (in) {
            in.closed = true;
            if (in.failed || in.take.size == 0 || !in.take.song.equals(a.id)) return null;
            return in.take;
        }
    }
    void finish(boolean show) {
        if (input == null) return;
        Take take = detach();
        if (take == null || !permitted()) {
            if (show && live()) a.hint(tr("未录到可回放的声音", "No audio captured."));
            return;
        }
        latest = take;
        take.high = take.bars.size()-1;
        if (show) show();
    }
    void cancel() {
        detach(); stopReplay();
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }
    void clear() { cancel(); latest = null; }

    private void stopReplay() {
        Thread old = worker;
        worker = null;
        if (old != null) old.interrupt();
    }
    void show() {
        if (!live() || !available() || input != null) return;
        cancel();
        Take t = latest;
        String[] labels = new String[t.bars.size()];
        for (int i=0; i<labels.length; i++) {
            int bar=t.bars.get(i)+1;
            labels[i]=tr("第 "+bar+" 小节", "Bar "+bar);
        }
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL); form.setPadding(a.dp(12),0,a.dp(12),0);
        form.addView(a.text(a.displayTitle(),17));
        String kind=t.follow?tr("跟练", "Follow"):tr("合练", "Duet");
        kind+=" · "+(t.piano?tr("钢琴","Piano"):tr("小提琴","Violin"));
        form.addView(a.text(kind+"　"+String.format(Locale.ROOT,"%.1f",t.size/(double)RATE)+tr(" 秒", " s"),15));
        Spinner from=a.spinner(form,tr("从","From"),labels,t.low), to=a.spinner(form,tr("到","To"),labels,t.high);
        from.setTag("takeFrom"); to.setTag("takeTo");
        CheckBox loop = new CheckBox(a); loop.setText(tr("循环播放","Loop playback")); loop.setChecked(t.loop);
        loop.setTag("takeLoop"); form.addView(loop);
        TextView info=a.text(tr("只回放麦克风录下的声音。临时保留最近一次录音，不上传。",
                "Microphone audio only. Only the latest take is kept temporarily, never uploaded."),14);
        form.addView(info);
        AlertDialog d=new AlertDialog.Builder(a).setTitle(tr("练习回放","Practice replay"))
                .setView(a.scroll(form)).setNegativeButton(tr("返回练习","Back"),null)
                .setNeutralButton(tr("再练一次","Retry"),null).setPositiveButton(tr("播放选段","Play range"),null).create();
        dialog=d; d.setOnDismissListener(ignored -> { if (dialog==d) dialog=null; }); d.show();
        View.OnClickListener action = v -> {
            if (dialog!=d || latest!=t || !available()) return;
            int first=from.getSelectedItemPosition(), last=to.getSelectedItemPosition();
            if (first<0 || first>last) {
                info.setText(tr("结束小节不能早于起始小节。", "End bar must not precede start bar."));
                info.setTextColor(0xffa33524); return;
            }
            t.low=first; t.high=last; t.loop=loop.isChecked(); d.dismiss(); dialog=null;
            if (v==d.getButton(AlertDialog.BUTTON_NEUTRAL)) {
                if (retry!=null) retry.run(t.bars.get(first),t.bars.get(last),t.follow);
            } else play(t);
        };
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(action);
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(action);
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(retry!=null);
    }

    // Keep the score visible. The playback strip is modal: Back, outside tap, Stop and
    // lifecycle cancellation all invalidate the worker before a stale cue can advance.
    private void play(Take t) {
        LinearLayout strip=new LinearLayout(a); strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(a.dp(8),a.dp(6),a.dp(8),a.dp(6));
        TextView label=a.text(tr("回放中","Replaying"),15); label.setTag("takePosition");
        strip.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        Button stop=new Button(a); stop.setText(tr("停止","Stop")); stop.setTag("takeStop");
        stop.setTextColor(Color.WHITE); stop.setBackground(a.box(0xffb63d32)); strip.addView(stop,a.dp(100),a.dp(48));
        AlertDialog d=new AlertDialog.Builder(a).setView(strip).create(); dialog=d;
        Window window=d.getWindow(); window.setGravity(Gravity.BOTTOM); window.setDimAmount(0);
        d.setOnCancelListener(ignored -> { if (dialog==d) stopReplay(); });
        d.setOnDismissListener(ignored -> { if (dialog==d) { stopReplay(); dialog=null; } });
        stop.setOnClickListener(v -> { if (dialog==d) show(); }); d.show();
        int first=t.low, last=t.high; boolean repeat=t.loop;
        Thread task=new Thread(() -> {
            Thread owner=Thread.currentThread(); boolean ok=false;
            try {
                do {
                    stream(owner,t,first,last,bar -> main.post(() -> {
                        if (worker!=owner || dialog!=d || !available() || !d.isShowing()) return;
                        label.setText(tr("回放中　 第 "+(bar+1)+" 小节", "Replay　 Bar "+(bar+1)));
                        if (position!=null) position.accept(bar);
                    }));
                } while (repeat && worker==owner);
                ok=true;
            } catch (InterruptedException cancelled) { owner.interrupt(); return; }
            catch (RuntimeException failure) { /* Release the output and return to the picker. */ }
            boolean success=ok;
            main.post(() -> {
                if (worker!=owner || dialog!=d || !d.isShowing()) return;
                worker=null; show();
                if (!success) a.hint(tr("暂时无法播放录音", "Cannot play recording."));
            });
        },"ViolinMate-replay");
        worker=task; task.start();
    }

    private void stream(Thread owner,Take take,int first,int last,IntConsumer cue) throws InterruptedException {
        int mono=AudioFormat.CHANNEL_OUT_MONO, pcm=AudioFormat.ENCODING_PCM_16BIT;
        int min=AudioTrack.getMinBufferSize(RATE,mono,pcm);
        if (min<=0) throw new IllegalStateException();
        AudioTrack output=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(mono).setEncoding(pcm).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(4096,min)).build();
        try {
            if (owner!=worker) return;
            output.play();
            int origin=take.starts.get(first), offset=origin, end=take.end(last), next=first;
            int padding=output.getBufferSizeInFrames(); short[] zero=new short[512];
            int previous=-1;
            long lastAdvance=System.nanoTime();
            while (owner==worker) {
                int played=origin+output.getPlaybackHeadPosition();
                if (previous!=played) { previous=played; lastAdvance=System.nanoTime(); }
                else if (System.nanoTime()-lastAdvance>5_000_000_000L) throw new IllegalStateException("Audio output stalled");
                while (next<=last && take.starts.get(next)<=played) cue.accept(take.bars.get(next++));
                if (played>=end) return;
                // Pad short selections with silence, never with the following bar.
                boolean pad=offset==end;
                int start=pad?0:offset%BLOCK;
                int count=pad?Math.min(padding,zero.length):Math.min(512,Math.min(end-offset,BLOCK-start));
                int written=count==0?0:output.write(pad?zero:take.blocks.get(offset/BLOCK),start,count,AudioTrack.WRITE_NON_BLOCKING);
                if (written<0) throw new IllegalStateException();
                if (written==0) Thread.sleep(3);
                if (pad) padding-=written; else offset+=written;
            }
        } finally {
            try {
                if (output.getPlayState()==AudioTrack.PLAYSTATE_PLAYING) { output.pause(); output.flush(); }
            } finally { output.release(); }
        }
    }
}
