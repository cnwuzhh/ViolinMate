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

    /** Switching images fits the new page. Refreshes of the same page retain the user's zoom. */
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
            UI.post(() -> {
                if (request != generation) {
                    // Never published to a Canvas, so safe to recycle immediately.
                    if (decoded != null) decoded.recycle();
                    return;
                }
                image = decoded;
                if (decoded == null) {
                    file = null; // permit retry of this path
                    status = tr("原图不可用", "Source image unavailable");
                }
                resetZoom();
            });
        });
    }

    static Bitmap decode(File photo) {
        try {
            if (!photo.isFile()) return null;
            // Decode only the local reference page, bounding the bitmap allocation.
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

    private float fitScale() {
        return Math.min((float) getWidth() / image.getWidth(), (float) getHeight() / image.getHeight());
    }

    /** Return to an overview of the entire reference image. */
    public void resetZoom() {
        manual = false;
        if (image != null && getWidth() > 0 && getHeight() > 0) {
            scale = fitScale();
            dx = dy = 0;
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
        file = null;
        manual = moving = false;
        status = tr("暂无原图", "No source image");
        invalidate();
    }
}
