package org.violinmate;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import java.util.List;

/** Offline reader for dark-on-light monophonic treble staves. */
public final class Scan {
    private Scan() {}
    private static final int LIMIT = 2400;

    /** Natural MIDI notes in reading order (0 for a detected rest). Key signatures and accidentals are not interpreted. */
    public static int[] recognize(Bitmap bitmap) {
        return pitches(locate(bitmap));
    }

    // Keep pitches and photo coordinates in exactly the same reading order. All
    // geometry is in the original input bitmap's pixel space, even after scaling.
    static final class Head {
        final int pitch;
        int line, ticks=12;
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
        return new StaffReader(pixels,w,h,cutoff).read(sx,sy);
    }

    /** Smaller preliminary exercises often precede a full-size study on the same page. */
    static int suggestedLine(List<Head> notes){
        if(notes.isEmpty())return 0;
        float previous=notes.get(0).gap;
        int last=notes.get(notes.size()-1).line;
        for(Head n:notes){
            if(n.line>0 && n.line<last && n.gap>previous*1.23f)return n.line;
            previous=n.gap;
        }
        return 0;
    }
}
