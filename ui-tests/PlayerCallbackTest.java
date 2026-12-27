package org.violinmate;

import android.media.AudioTrack;
import android.os.Looper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAudioTrack;
import java.lang.reflect.Field;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34, shadows = PlayerCallbackTest.Track.class)
public class PlayerCallbackTest {
    // Model a device accepting partial non-blocking writes; no hardware / realtime sleep needed.
    @Implements(AudioTrack.class)
    public static class Track extends ShadowAudioTrack {
        int consumed;
        @Implementation protected int write(short[] pcm, int offset, int size, int mode) {
            int accepted = Math.min(size, 157);
            consumed += accepted;
            return accepted;
        }
        @Implementation @Override protected int getPlaybackHeadPosition() { return consumed; }
    }

    private static void awaitWorker(Player player) throws Exception {
        Field worker = Player.class.getDeclaredField("worker");
        worker.setAccessible(true);
        Thread t = (Thread) worker.get(player);
        t.join(5000);
        if (t.isAlive()) { player.stop(); fail("audio stream stalled"); }
    }

    @Test public void completionAndCancellation() throws Exception {
        ScoreView view = new ScoreView(RuntimeEnvironment.getApplication());
        view.load(null, new int[]{62,64,65});
        Player player = new Player();
        int[] callbacks = {0};
        Runnable done = () -> {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            callbacks[0]++;
        };
        player.play(view, 120, 4, 4, true, false, false, false, 0, 1, 0, 1, 0, 440, done);
        awaitWorker(player);
        assertEquals(0, callbacks[0]);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, callbacks[0]);
        assertEquals(1, view.index());
        player.play(view, 120, 4, 4, false, true, false, false, 0, 2, 0, 1, 0, 440, done);
        awaitWorker(player);
        player.stop(); // cancelled after render finished but before the main-thread callback
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, callbacks[0]);
        assertEquals(1, view.index());
    }
}
