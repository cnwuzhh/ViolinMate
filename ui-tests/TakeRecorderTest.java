package org.violinmate;

import android.Manifest;
import android.app.AlertDialog;
import android.media.AudioTrack;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.Spinner;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowAudioRecord;
import org.robolectric.shadows.ShadowAudioTrack;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="zh-w360dp-h740dp-port-mdpi",shadows=TakeRecorderTest.Track.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TakeRecorderTest {
    private Main a;
    private TakeRecorder recorder;
    private Listener listener;
    private Feed feed;
    private static final List<Short> audio = new ArrayList<>();
    private static CountDownLatch began;
    private static boolean stall;

    @Implements(AudioTrack.class)
    public static class Track extends ShadowAudioTrack {
        int head;
        @Implementation protected int write(short[] data,int offset,int length,int mode) {
            began.countDown();
            if (stall) return 0;
            int count=Math.min(length,131);
            for (int i=0;i<count;i++) audio.add(data[offset+i]);
            head+=count;
            return count;
        }
        @Implementation @Override protected int getPlaybackHeadPosition() { return head; }
    }
    // One partial read, two complete YIN windows, then wait until teardown.
    private static final class Feed implements ShadowAudioRecord.AudioRecordSource {
        final CountDownLatch captured=new CountDownLatch(1), release=new CountDownLatch(1), exited=new CountDownLatch(1);
        int frames, calls;
        @Override public int readInShortArray(short[] dst,int off,int len,boolean blocking) {
            if (++calls<=3) {
                int n=calls==1?11:len;
                for (int i=0;i<n;i++) dst[off+i]=(short)(frames++);
                return n;
            }
            captured.countDown();
            try { release.await(3,TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            exited.countDown(); return -1;
        }
    }
    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    private static AlertDialog dialog() { return ShadowAlertDialog.getLatestAlertDialog(); }
    private static Spinner pick(String name) { return dialog().getWindow().getDecorView().findViewWithTag(name); }
    private static void click(int id) { dialog().getButton(id).performClick(); }
    private Thread worker() throws Exception {
        Field f=TakeRecorder.class.getDeclaredField("worker");f.setAccessible(true);return (Thread)f.get(recorder);
    }
    private TakeRecorder.Take current() throws Exception {
        Field f=TakeRecorder.class.getDeclaredField("latest");f.setAccessible(true);return (TakeRecorder.Take)f.get(recorder);
    }
    private void permission(boolean allow) {
        if (allow) shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        else shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.RECORD_AUDIO);
    }
    @Before public void setUp() {
        audio.clear();stall=false;began=new CountDownLatch(1);
        a=Robolectric.buildActivity(Main.class).setup().get();a.open("study03");permission(true);
        recorder=new TakeRecorder(a);listener=new Listener();listener.setRecorder(recorder);
        feed=new Feed();ShadowAudioRecord.setSource(feed);
    }
    @After public void tearDown() throws Exception {
        Thread old=worker();recorder.clear();listener.stop();feed.release.countDown();
        if (old!=null) old.join(3000);
        ShadowAudioRecord.clearSource();idle();
    }
    private void input(int bar,int amount,int tone) {
        recorder.mark(bar);short[] data=new short[amount*2];Arrays.fill(data,(short)tone);
        recorder.followSink().samples(data,0,data.length);
    }
    private void makeTake() {
        recorder.start(true);input(3,77,3);input(4,8500,4);input(6,327,6);input(7,63,7);recorder.finish(true);
    }
    @Test public void boundariesUseCapturedFramesNotBpmOrMissingBars() throws Exception {
        recorder.start(true);
        recorder.followSink().samples(new short[240],0,240); // no first cursor cue yet
        input(9,16,5);input(9,39,2);recorder.mark(10);input(13,97,7);recorder.mark(14);
        recorder.finish(false);
        TakeRecorder.Take t=current();
        assertEquals(Arrays.asList(9,13),t.bars);assertEquals(Arrays.asList(0,55),t.starts);
        assertEquals(55,t.end(0));assertEquals(152,t.end(1));assertTrue(t.follow);
    }
    @Test public void automaticAndExplicitRewindsKeepOnlyLastAudiblePass() throws Exception {
        recorder.start(true);input(8,82,4);input(9,11,5);input(8,72,8);input(9,62,9);
        recorder.finish(false);assertEquals(134,current().size);assertEquals(8,current().blocks.get(0)[0]);
        recorder.start(true);input(4,36,1);recorder.newPass();input(4,17,2);
        recorder.newPass();recorder.mark(4);recorder.finish(false);
        assertEquals(17,current().size);assertEquals(2,current().blocks.get(0)[0]);
    }
    @Test public void oldCallbacksPermissionLossAndCancelCannotReplaceLatest() throws Exception {
        makeTake();TakeRecorder.Take first=current();recorder.start(true);Listener.PcmSink stale=recorder.followSink();
        input(1,20,2);recorder.cancel();recorder.start(true);recorder.mark(1);stale.samples(new short[136],0,136);stale.failed();idle();
        assertTrue(recorder.recording());recorder.finish(false);assertSame(first,current());
        recorder.start(true);input(2,70,2);permission(false);input(2,32,3);idle();
        assertFalse(recorder.recording());assertSame(first,current());recorder.start(false);assertFalse(recorder.recording());
        assertEquals(0,feed.calls);a.open("scale");assertFalse(recorder.available());recorder.clear();assertNull(current());
    }
    @Test public void listenerSharesNewSamplesOnlyNotYinOverlap() throws Exception {
        recorder.start(true);recorder.mark(0);listener.start(hz->{});
        assertTrue(feed.captured.await(3,TimeUnit.SECONDS));listener.stop();recorder.finish(false);
        assertTrue(recorder.available());assertEquals(feed.frames/2,current().size);
        for (int i=0;i<current().size;i++)assertEquals(2*i,current().blocks.get(0)[i]);
        assertEquals(4,feed.calls);
    }
    @Test public void tunerDoesNotFeedAnArmedFollowTake() throws Exception {
        recorder.start(true);recorder.mark(0);listener.startWithLevel((hz,level)->{});
        assertTrue(feed.captured.await(3,TimeUnit.SECONDS));listener.stop();recorder.finish(false);
        assertFalse(recorder.available());
    }
    @Test public void duetOwnsOneRawInputAndRetriesInDuetMode() throws Exception {
        assertEquals(0,feed.calls);recorder.start(false);recorder.mark(12);assertNull(recorder.followSink());
        assertTrue(feed.captured.await(3,TimeUnit.SECONDS));final int[] result={-1,-1,-1};
        recorder.retry=(i,j,follow)->{result[0]=i;result[1]=j;result[2]=follow?1:0;};
        recorder.finish(true);assertFalse(current().follow);assertEquals(feed.frames/2,current().size);
        click(AlertDialog.BUTTON_NEUTRAL);idle();assertArrayEquals(new int[]{12,12,0},result);
    }
    @Test public void replayWritesOnlyChosenSamplesAndRestoresActualSelection() throws Exception {
        List<Integer> bars=new ArrayList<>();recorder.position=n->{assertSame(Looper.getMainLooper(),Looper.myLooper());bars.add(n);};
        makeTake();pick("takeFrom").setSelection(1);pick("takeTo").setSelection(2);click(AlertDialog.BUTTON_POSITIVE);
        Thread t=worker();t.join(5000);assertFalse(t.isAlive());idle();
        assertEquals(Arrays.asList(4,6),bars);assertEquals(8827,audio.size());
        for(int i=0;i<audio.size();i++)assertEquals(i<8500?4:6,audio.get(i).intValue());
        assertEquals(1,pick("takeFrom").getSelectedItemPosition());assertEquals(2,pick("takeTo").getSelectedItemPosition());
    }
    @Test public void rejectsReversedBoundsAndRetryUsesZeroBasedBars() {
        final int[] result={-1,-1,-1};recorder.retry=(i,j,follow)->{result[0]=i;result[1]=j;result[2]=follow?1:0;};
        makeTake();AlertDialog d=dialog();pick("takeFrom").setSelection(2);pick("takeTo").setSelection(0);
        click(AlertDialog.BUTTON_POSITIVE);idle();assertSame(d,dialog());assertTrue(d.isShowing());assertEquals(1,began.getCount());
        pick("takeFrom").setSelection(1);pick("takeTo").setSelection(2);click(AlertDialog.BUTTON_NEUTRAL);idle();
        assertArrayEquals(new int[]{4,6,1},result);assertFalse(d.isShowing());
    }
    @Test public void completedWorkerCannotPostLateCuesIntoAnotherSession() throws Exception {
        List<Integer> bars=new ArrayList<>();recorder.position=bars::add;makeTake();
        click(AlertDialog.BUTTON_POSITIVE);Thread old=worker();old.join(3000);assertFalse(old.isAlive());
        recorder.clear();recorder.start(true);input(12,53,8);recorder.finish(false);idle();
        assertTrue(bars.isEmpty());assertEquals(Arrays.asList(12),current().bars);
        assertFalse(dialog().isShowing());assertNull(worker());
    }
    @Test @Config(qualifiers="en-w360dp-h740dp-port-mdpi") public void englishDialogUsesRealBarNumbersAndCanCloseWithoutPlayback() {
        makeTake();assertEquals("Bar 4",pick("takeFrom").getSelectedItem());
        assertEquals("Bar 8",pick("takeTo").getSelectedItem());
        assertEquals("Play range",dialog().getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        click(AlertDialog.BUTTON_NEGATIVE);idle();assertFalse(dialog().isShowing());assertTrue(recorder.available());
        assertEquals(1,began.getCount());
    }
    @Test public void backStopAndLifecycleInvalidateWorkerEvenWhenOutputStalls() throws Exception {
        stall=true;List<Integer> bars=new ArrayList<>();recorder.position=bars::add;makeTake();
        for(int i=0;i<3;i++) {
            recorder.show();began=new CountDownLatch(1);
            ((CheckBox)dialog().getWindow().getDecorView().findViewWithTag("takeLoop")).setChecked(true);
            click(AlertDialog.BUTTON_POSITIVE);AlertDialog d=dialog();Thread t=worker();assertTrue(began.await(3,TimeUnit.SECONDS));
            Button stop=d.getWindow().getDecorView().findViewWithTag("takeStop");assertNotNull(stop);assertTrue(stop.isEnabled());
            if(i==0)d.onBackPressed();else if(i==1)stop.performClick();else recorder.cancel();
            idle();t.join(3000);assertFalse(t.isAlive());assertFalse(d.isShowing());assertNull(worker());
        }
        assertTrue(recorder.available());recorder.clear();assertFalse(recorder.available());
    }
}
