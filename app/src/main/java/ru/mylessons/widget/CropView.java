package ru.mylessons.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Рамка в форме виджета: фото двигается пальцем и увеличивается щипком, как при выборе аватарки. */
public class CropView extends View {

    public interface Overlay {
        void draw(Canvas c, RectF frame);
    }

    private Bitmap bmp;
    private float aspect = 2f;
    private float radiusFrac = 0.07f;
    private final RectF frame = new RectF();
    private float scale = 1f, tx, ty;
    private Overlay overlay;

    private float[] pending;
    private boolean hasPending;

    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ScaleGestureDetector scaleDetector;
    private float lastX, lastY;
    private int activeId = -1;

    public CropView(Context c, AttributeSet a) {
        super(c, a);
        shade.setColor(0xC0000000);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(dp(2));
        border.setColor(0xCCFFFFFF);
        scaleDetector = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float f = d.getScaleFactor();
                float px = d.getFocusX(), py = d.getFocusY();
                tx = px - (px - tx) * f;
                ty = py - (py - ty) * f;
                scale *= f;
                constrain();
                invalidate();
                return true;
            }
        });
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    public void setBitmap(Bitmap b) {
        bmp = b;
        layoutFrame();
        applyCrop(null);
        invalidate();
    }

    public boolean hasBitmap() {
        return bmp != null;
    }

    public void setAspect(float aspect, float radiusFrac) {
        this.aspect = aspect;
        this.radiusFrac = radiusFrac;
        layoutFrame();
        invalidate();
    }

    public void setOverlay(Overlay o) {
        overlay = o;
        invalidate();
    }

    /** crop: {l, t, w, h} — доли картинки; null — по центру. */
    public void setCrop(float[] crop) {
        if (getWidth() == 0 || bmp == null) {
            pending = crop;
            hasPending = true;
            return;
        }
        applyCrop(crop);
        invalidate();
    }

    public float[] getCrop() {
        if (bmp == null || frame.isEmpty()) return null;
        float bw = bmp.getWidth() * scale, bh = bmp.getHeight() * scale;
        return new float[]{(frame.left - tx) / bw, (frame.top - ty) / bh, frame.width() / bw, frame.height() / bh};
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float[] keep = hasPending ? pending : getCrop();
        hasPending = false;
        layoutFrame();
        applyCrop(keep);
    }

    private void layoutFrame() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float pad = dp(20);
        float aw = w - 2 * pad, ah = h - 2 * pad;
        float fw = aw, fh = fw / aspect;
        if (fh > ah) {
            fh = ah;
            fw = fh * aspect;
        }
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f);
    }

    private void applyCrop(float[] crop) {
        if (bmp == null || frame.isEmpty()) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        if (crop == null) {
            scale = Math.max(frame.width() / bw, frame.height() / bh);
            tx = frame.centerX() - bw * scale / 2f;
            ty = frame.centerY() - bh * scale / 2f;
        } else {
            scale = frame.width() / (crop[2] * bw);
            tx = frame.left - crop[0] * bw * scale;
            ty = frame.top - crop[1] * bh * scale;
        }
        constrain();
    }

    /** Фото всегда закрывает рамку целиком, увеличение не больше 8×. */
    private void constrain() {
        if (bmp == null || frame.isEmpty()) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        float min = Math.max(frame.width() / bw, frame.height() / bh);
        float max = min * 8f;
        float target = Math.max(min, Math.min(max, scale));
        if (target != scale) {
            float cx = (frame.centerX() - tx) / scale, cy = (frame.centerY() - ty) / scale;
            scale = target;
            tx = frame.centerX() - cx * scale;
            ty = frame.centerY() - cy * scale;
        }
        tx = Math.min(frame.left, Math.max(tx, frame.right - bw * scale));
        ty = Math.min(frame.top, Math.max(ty, frame.bottom - bh * scale));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bmp == null) return false;
        scaleDetector.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activeId = e.getPointerId(0);
                lastX = e.getX();
                lastY = e.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int idx = e.getActionIndex();
                if (e.getPointerId(idx) == activeId) {
                    int other = idx == 0 ? 1 : 0;
                    activeId = e.getPointerId(other);
                    lastX = e.getX(other);
                    lastY = e.getY(other);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                int idx = e.findPointerIndex(activeId);
                if (idx < 0) break;
                float x = e.getX(idx), y = e.getY(idx);
                if (!scaleDetector.isInProgress()) {
                    tx += x - lastX;
                    ty += y - lastY;
                    constrain();
                    invalidate();
                }
                lastX = x;
                lastY = y;
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activeId = -1;
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bmp == null || frame.isEmpty()) return;

        canvas.save();
        canvas.translate(tx, ty);
        canvas.scale(scale, scale);
        canvas.drawBitmap(bmp, 0, 0, bmpPaint);
        canvas.restore();

        float r = frame.width() * radiusFrac;
        Path round = new Path();
        round.addRoundRect(frame, r, r, Path.Direction.CW);

        // затемняем всё, что за рамкой
        Path outside = new Path();
        outside.setFillType(Path.FillType.EVEN_ODD);
        outside.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
        outside.addRoundRect(frame, r, r, Path.Direction.CW);
        canvas.drawPath(outside, shade);

        // внутри рамки — примерный вид виджета
        if (overlay != null) {
            canvas.save();
            canvas.clipPath(round);
            overlay.draw(canvas, frame);
            canvas.restore();
        }
        canvas.drawPath(round, border);
    }
}
