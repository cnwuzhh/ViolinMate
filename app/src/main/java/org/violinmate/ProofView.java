package org.violinmate;

import static org.violinmate.Lang.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A single page of original notation. All public calls are on the UI thread. */
public final class ProofView extends View {
    // Serial decoding also bounds peak memory when changing pages rapidly.
    private static final ExecutorService READER = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final ScaleGestureDetector pinch;
    private final int slop;
    private volatile long generation;
    private File file;
    private Bitmap image;
    private List<Scan.Head> heads = Collections.emptyList();
    private int index = -1, first = -1, last = -1;
    private String status = tr("暂无原图", "No source image");
    private float scale = 1, dx, dy;
    private float lastX, lastY;
    private boolean manual, moving;

    public ProofView(Context context) {
        super(context);
        setBackgroundColor(0xfff4f2ed);
        setContentDescription(tr("乐谱原图，双指缩放，单指拖动", "Source image. Pinch to zoom, drag to pan."));
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector gesture) {
                if (image == null || getWidth() == 0 || getHeight() == 0) return false;
                float fit = fitScale();
                float zoom = Math.max(fit, Math.min(Math.max(fit * 10, 5), scale * gesture.getScaleFactor()));
                float x = gesture.getFocusX(), y = gesture.getFocusY();
                dx = x - (x - dx) * zoom / scale;
                dy = y - (y - dy) * zoom / scale;
                scale = zoom;
                manual = true;
                constrain();
                invalidate();
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    /** A different file starts with no location. locate() may follow immediately. */
    public void load(File photo) {
        if (photo != null && photo.equals(file)) return;
        release();
        if (photo == null) return;
        file = photo;
        status = tr("正在读取原图…", "Loading source image…");
        long request = generation;
        READER.execute(() -> {
            if (request != generation) return;
            Bitmap decoded = decode(photo);
            List<Scan.Head> found = request == generation && decoded != null
                    ? Scan.locate(decoded) : Collections.emptyList();
            UI.post(() -> {
                if (request != generation) {
                    // Never published to a Canvas, so safe to recycle immediately.
                    if (decoded != null) decoded.recycle();
                    return;
                }
                image = decoded;
                heads = found;
                if (decoded == null) {
                    file = null; // permit retry of this path
                    status = tr("原图不可用", "Source image unavailable");
                }
                resetZoom();
            });
        });
    }

    private static Bitmap decode(File photo) {
        try {
            if (!photo.isFile()) return null;
            // LibraryFiles stores upright JPEGs from Photo.read. Keep their original
            // sampling grid so the shared recognizer sees the same size at import.
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(photo.getPath(), opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = 1;
            while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 3000)
                opts.inSampleSize *= 2;
            opts.inJustDecodeBounds = false;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(photo.getPath(), opts);
        } catch (RuntimeException | OutOfMemoryError failure) {
            return null;
        }
    }

    /** Page-local, zero based, inclusive indices; never guess a missing note. */
    public void locate(int noteIndexOnPage, int firstNoteInBarOnPage, int lastNoteInBarOnPage) {
        index = noteIndexOnPage;
        first = firstNoteInBarOnPage;
        last = lastNoteInBarOnPage;
        if (!manual) resetZoom();
        else invalidate();
    }

    private boolean selected() { return index >= 0 && index < heads.size(); }
    private boolean validBar() { return first >= 0 && first <= index && index <= last && last < heads.size(); }

    private float fitScale() {
        return Math.min((float) getWidth() / image.getWidth(), (float) getHeight() / image.getHeight());
    }

    /** Follow the current note again, or fit the entire photo if no location is known. */
    public void resetZoom() {
        manual = false;
        if (image != null && getWidth() > 0 && getHeight() > 0) {
            scale = fitScale();
            dx = dy = 0;
            if (selected()) {
                Scan.Head h = heads.get(index);
                int a = index, b = index;
                if (validBar()) {
                    while (a > first && heads.get(a - 1).bottom == h.bottom) a--;
                    while (b < last && heads.get(b + 1).bottom == h.bottom) b++;
                }
                float left = heads.get(a).x, right = heads.get(b).x;
                float top = Math.min(h.bottom - 4 * h.gap, h.y) - 2.5f * h.gap;
                float bottom = Math.max(h.bottom, h.y) + 2.5f * h.gap;
                float wanted = Math.min(getHeight() / (bottom - top),
                        getWidth() / Math.max(right - left + 5 * h.gap, 14 * h.gap));
                scale = Math.max(scale, Math.min(wanted, Math.max(5, scale * 10)));
                dx = (getWidth() - (left + right) * scale) / 2;
                dy = (getHeight() - (top + bottom) * scale) / 2;
            }
            constrain();
        }
        invalidate();
    }

    private static float clamp(float offset, float spare) {
        return spare >= 0 ? spare / 2 : Math.max(spare, Math.min(0, offset));
    }
    private void constrain() {
        dx = clamp(dx, getWidth() - scale * image.getWidth());
        dy = clamp(dy, getHeight() - scale * image.getHeight());
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (!manual || image == null || w == 0 || h == 0) { resetZoom(); return; }
        float newScale = Math.max(scale, fitScale());
        dx = w * .5f - (oldW * .5f - dx) * newScale / scale;
        dy = h * .5f - (oldH * .5f - dy) * newScale / scale;
        scale = newScale;
        constrain();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (image == null) {
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity);
            ink.setColor(0xff52645c);
            canvas.drawText(status, getWidth() / 2f, (getHeight() - ink.ascent() - ink.descent()) / 2, ink);
            return;
        }
        canvas.save();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale);
        box.set(0, 0, image.getWidth(), image.getHeight());
        ink.setColor(0xffffffff);
        canvas.drawBitmap(image, null, box, ink);
        if (selected()) {
            if (validBar()) {
                // Draw separate bands for a bar spanning a line break, never a box
                // over the intervening whitespace or unrelated notes on either line.
                for (int a = first; a <= last;) {
                    Scan.Head h = heads.get(a);
                    float gap = h.gap, top = h.bottom - 4 * gap, bottom = h.bottom;
                    int b = a;
                    while (b <= last && heads.get(b).bottom == h.bottom) {
                        float y = heads.get(b++).y;
                        top = Math.min(top, y);
                        bottom = Math.max(bottom, y);
                    }
                    float l = h.x - 1.25f * gap, r = heads.get(b - 1).x + 1.25f * gap;
                    if (a > 0 && heads.get(a - 1).bottom == h.bottom)
                        l = Math.max(l, (heads.get(a - 1).x + h.x) / 2);
                    if (b < heads.size() && heads.get(b).bottom == h.bottom)
                        r = Math.min(r, (heads.get(b - 1).x + heads.get(b).x) / 2);
                    box.set(l, top - 1.35f * gap, r, bottom + 1.35f * gap);
                    ink.setColor(0x44ffbf25);
                    canvas.drawRoundRect(box, gap / 3, gap / 3, ink);
                    a = b;
                }
            }
            Scan.Head h = heads.get(index);
            ink.setColor(0x5500a575);
            canvas.drawCircle(h.x, h.y, h.gap, ink);
            ink.setColor(0xff006854);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(Math.max(2 / scale, h.gap * .12f));
            canvas.drawCircle(h.x, h.y, h.gap, ink);
            ink.setStyle(Paint.Style.FILL);
        }
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (image == null) return false;
        pinch.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                moving = false;
                lastX = e.getX(); lastY = e.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                moving = true;
                break;
            case MotionEvent.ACTION_POINTER_UP:
                int remaining = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(remaining); lastY = e.getY(remaining);
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() != 1) break;
                float x = e.getX(), y = e.getY();
                if (!moving && Math.hypot(x - lastX, y - lastY) <= slop) break;
                moving = manual = true;
                dx += x - lastX; dy += y - lastY;
                lastX = x; lastY = y;
                constrain();
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!moving && e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                break;
        }
        return true;
    }

    public void release() {
        generation++;
        // RenderThread may still reference a displayed bitmap; drop it rather than
        // recycling behind a hardware display list.
        image = null;
        heads = Collections.emptyList();
        file = null;
        index = first = last = -1;
        manual = moving = false;
        status = tr("暂无原图", "No source image");
        invalidate();
    }
}
