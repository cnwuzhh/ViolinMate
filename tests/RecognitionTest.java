import java.lang.reflect.Method;
import java.util.Arrays;
import org.violinmate.Listener;
import org.violinmate.Scan;

/** Host JVM smoke tests. Include android.jar on the classpath; no emulator needed. */
public final class RecognitionTest {
    public static void main(String[] args) throws Exception {
        Method pitch = Listener.class.getDeclaredMethod("pitch", short[].class, double[].class);
        pitch.setAccessible(true);
        short[] signal = new short[2400];
        for (double hz : new double[]{0, 196, 293.665, 440, 659.255, 880, 1318.51}) {
            for (int i = 0; i < signal.length; i++) {
                double a = i * hz * 2 * Math.PI / 44100;
                signal[i] = (short) (200 + 8000 * Math.sin(a) + 3000 * Math.sin(2 * a));
            }
            double actual = (double) pitch.invoke(null, signal, new double[350]);
            if (!(Math.abs(actual - hz) <= hz * 0.002)) throw new AssertionError(actual + " vs " + hz);
        }
        Method read = Scan.class.getDeclaredMethod("read", byte[].class, int.class, int.class, int.class);
        read.setAccessible(true);
        int w = 600, h = 400;
        byte[] page = new byte[w * h];
        Arrays.fill(page, (byte) 255);
        if (((int[]) read.invoke(null, page, w, h, 128)).length != 0) throw new AssertionError();
        for (int bottom : new int[]{140, 340}) {
            for (int line = 0; line < 5; line++) {
                int row = (bottom - 16 * line) * w;
                Arrays.fill(page, row + 10, row + w - 10, (byte) 0);
            }
            for (int n = 0; n < 6; n++) {
                int cx = 60 + n * 90, cy = bottom + 16 - n * 16;
                if (bottom == 340) cy -= 8;
                for (int y = -7; y <= 7; y++) for (int x = -10; x <= 10; x++) {
                    if (x * x / 100.0 + y * y / 49.0 <= 1) page[(cy + y) * w + cx + x] = 0;
                }
                for (int y = cy - 45; y <= cy; y++) page[y * w + cx + 9] = 0;
            }
        }
        int[] notes = (int[]) read.invoke(null, page, w, h, 128);
        if (!Arrays.equals(notes, new int[]{60,64,67,71,74,77,62,65,69,72,76,79}))
            throw new AssertionError(Arrays.toString(notes));
        System.out.println("Recognition tests passed");
    }
}
