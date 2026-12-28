package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Basic offline reader for upright, dark-on-light, monophonic treble staves. */
public final class Scan {
    private Scan() {}
    private static final int LIMIT = 2400;
    private static final int[] NATURALS = {0, 2, 4, 5, 7, 9, 11};

    /** Natural MIDI notes in reading order. Key signatures and accidentals are not interpreted. */
    public static int[] recognize(Bitmap bitmap) {
        return pitches(locate(bitmap));
    }

    // Keep pitches and photo coordinates in exactly the same reading order. All
    // geometry is in the original input bitmap's pixel space, even after scaling.
    static final class Head {
        final int pitch;
        final float x, y, bottom, gap;
        Head(int pitch, float x, float y, float bottom, float gap) {
            this.pitch = pitch;
            this.x = x;
            this.y = y;
            this.bottom = bottom;
            this.gap = gap;
        }
    }

    static List<Head> locate(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return java.util.Collections.emptyList();
        Bitmap small = null;
        try {
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            double scale = Math.min(1.0, (double) LIMIT / Math.max(w, h));
            w = (int) Math.round(w * scale);
            h = (int) Math.round(h * scale);
            if (w < 32 || h < 20) return java.util.Collections.emptyList();
            // Never allocate a source-sized pixel array or take ownership of the input.
            Bitmap source = bitmap;
            if (scale != 1 || bitmap.getConfig() != Bitmap.Config.RGB_565) {
                small = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
                Canvas canvas = new Canvas(small);
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(bitmap, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
                source = small;
            }
            byte[] gray = new byte[w * h];
            int[] histogram = new int[256], row = new int[w];
            for (int y = 0; y < h; y++) {
                source.getPixels(row, 0, w, 0, y, w, 1);
                for (int x = 0; x < w; x++) {
                    int c = row[x];
                    int value = (77 * Color.red(c) + 150 * Color.green(c) + 29 * Color.blue(c)) >> 8;
                    histogram[value]++;
                    gray[y * w + x] = (byte) value;
                }
            }
            return detect(gray, w, h, threshold(histogram, gray.length),
                    (float) bitmap.getWidth() / w, (float) bitmap.getHeight() / h);
        } catch (RuntimeException | OutOfMemoryError failure) {
            return java.util.Collections.emptyList();
        } finally {
            if (small != null) small.recycle();
        }
    }

    // Otsu's between-class variance, with a floor for antialiased edges.
    private static int threshold(int[] histogram, int size) {
        long total = 0, sum = 0;
        for (int i = 0; i < 256; i++) total += (long) i * histogram[i];
        int count = 0, best = 0;
        double peak = 0;
        for (int i = 0; i < 255; i++) {
            count += histogram[i];
            sum += (long) i * histogram[i];
            if (count == 0 || count == size) continue;
            double delta = (double) total * count - (double) sum * size;
            double variance = delta * delta / ((double) count * (size - count));
            if (variance > peak) {
                peak = variance;
                best = i;
            }
        }
        return Math.max(120, Math.min(220, best));
    }

    private static int[] read(byte[] pixels, int w, int h, int cutoff) {
        return pitches(detect(pixels, w, h, cutoff, 1, 1));
    }

    private static int[] pitches(List<Head> heads) {
        int[] notes = new int[heads.size()];
        for (int i = 0; i < notes.length; i++) notes[i] = heads.get(i).pitch;
        return notes;
    }

    private static List<Head> detect(byte[] pixels, int w, int h, int cutoff, float sx, float sy) {
        int[] projection = new int[h];
        int peak = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((pixels[y * w + x] & 255) <= cutoff) projection[y]++;
            }
            peak = Math.max(peak, projection[y]);
        }
        int bar = Math.max(w / 4, (int) (peak * 0.55));
        List<Double> lines = new ArrayList<>();
        for (int y = 0; y < h;) {
            if (projection[y] < bar) { y++; continue; }
            int first = y++;
            while (y < h && projection[y] >= bar) y++;
            lines.add((first + y - 1) / 2.0);
        }
        List<Head> result = new ArrayList<>();
        for (int i = 0; i + 4 < lines.size(); i++) {
            double top = lines.get(i), bottom = lines.get(i + 4), gap = (bottom - top) / 4;
            if (gap < 4 || gap > w / 6.0) continue;
            boolean regular = true;
            for (int j = 1; j < 4; j++) {
                if (Math.abs(lines.get(i + j) - top - j * gap) > Math.max(1, gap * 0.14))
                    regular = false;
            }
            if (!regular) continue;
            int start = Math.max(0, (int) (top - 3 * gap));
            int end = Math.min(h, (int) Math.ceil(bottom + 3 * gap));
            if (i > 0) start = Math.max(start, (int) ((top + lines.get(i - 1)) / 2));
            if (i + 5 < lines.size()) end = Math.min(end, (int) ((bottom + lines.get(i + 5)) / 2));
            heads(pixels, w, cutoff, projection, bar, start, end, bottom, gap, result, sx, sy);
            i += 4;
        }
        return result;
    }

    private static void heads(byte[] pixels, int w, int cutoff, int[] projection, int bar,
                              int start, int end, double bottom, double gap, List<Head> notes,
                              float sx, float sy) {
        int[] weight = new int[w], low = new int[w], high = new int[w];
        Arrays.fill(low, end);
        // Keep head-sized horizontal runs, dropping staff lines, ledger lines and thin stems.
        for (int y = start; y < end; y++) {
            if (projection[y] >= bar) continue;
            for (int x = 0; x < w;) {
                if ((pixels[y * w + x] & 255) > cutoff) { x++; continue; }
                int left = x++;
                while (x < w && (pixels[y * w + x] & 255) <= cutoff) x++;
                int width = x - left;
                if (width < gap * 0.45 || width > gap * 1.85) continue;
                for (int k = left; k < x; k++) {
                    weight[k]++;
                    low[k] = Math.min(low[k], y);
                    high[k] = y;
                }
            }
        }
        int min = Math.max(2, (int) Math.ceil(gap * 0.24));
        for (int x = 0; x < w;) {
            if (weight[x] < min) { x++; continue; }
            int left = x, first = end, last = start, area = 0;
            while (x < w && weight[x] >= min) {
                first = Math.min(first, low[x]);
                last = Math.max(last, high[x]);
                area += weight[x++];
            }
            double width = (x - left) / gap, height = (last - first + 1) / gap;
            if (width < 0.55 || width > 1.85 || height < 0.5 || height > 1.5
                    || area < 0.28 * gap * gap || width < height * 0.65) continue;
            // Bottom line = E4 (two diatonic steps above middle C).
            int degree = 2 + (int) Math.round((2 * bottom - first - last) / gap);
            int pitch = 60 + 12 * Math.floorDiv(degree, 7) + NATURALS[Math.floorMod(degree, 7)];
            notes.add(new Head(pitch, (left + x) * .5f * sx, (first + last + 1) * .5f * sy,
                    (float) bottom * sy, (float) gap * sy));
        }
    }
}
