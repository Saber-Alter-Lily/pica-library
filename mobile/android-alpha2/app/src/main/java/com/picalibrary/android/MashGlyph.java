package com.picalibrary.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Small two-ink emblems on a 24-unit grid; the reader thumb stays bright over dark pages. */
final class MashGlyph extends Drawable {
    private static final int THUMB = -1;
    private final int kind, size, ink, accent;
    private final boolean selected;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int alpha = 255;

    static Drawable nav(Context c, int tab, boolean selected) {
        return new MashGlyph(c, tab, selected);
    }

    static Drawable thumb(Context c) {
        return new MashGlyph(c, THUMB, true);
    }

    private MashGlyph(Context c, int kind, boolean selected) {
        this.kind = kind;
        this.selected = selected;
        size = Ui.dp(c, kind == THUMB ? 20 : 24);
        ink = selected ? Ui.PRIMARY : Ui.MUTED;
        accent = selected ? (Ui.dark() ? 0xffff96b4 : 0xffb44264) : Ui.MUTED;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getAlpha() { return alpha; }
    @Override public void setAlpha(int value) {
        alpha = Math.max(0, Math.min(255, value));
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    private Paint pen(int color, float stroke) {
        paint.setColor(color);
        paint.setAlpha(Color.alpha(color) * alpha / 255);
        paint.setStyle(stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        paint.setStrokeWidth(stroke);
        return paint;
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int saved = canvas.save();
        float scale = Math.min(b.width(), b.height()) / 24f;
        canvas.translate(b.exactCenterX(), b.exactCenterY());
        canvas.scale(scale, scale);
        canvas.translate(-12, -12);
        float line = selected ? 1.85f : 1.6f;
        switch (kind) {
            case THUMB: readerShield(canvas); break;
            case 0: book(canvas, line); break;
            case 1: compass(canvas, line); break;
            case 2: orbit(canvas, line); break;
            case 3: gear(canvas, line); break;
        }
        canvas.restoreToCount(saved);
    }

    private void book(Canvas c, float line) {
        path.rewind();
        path.moveTo(2, 5);
        path.quadTo(7, 3, 12, 6);
        path.quadTo(17, 3, 22, 5);
        path.lineTo(22, 19);
        path.quadTo(17, 17, 12, 20);
        path.quadTo(7, 17, 2, 19);
        path.close();
        if (selected) c.drawPath(path, pen(Ui.PRIMARY_SOFT, 0));
        path.moveTo(12, 6);
        path.lineTo(12, 20);
        c.drawPath(path, pen(ink, line));
        c.drawLine(5, 9, 9, 9.5f, pen(ink, 1.3f));
        path.rewind();
        path.moveTo(15, 4.65f);
        path.lineTo(19.2f, 4.2f);
        path.lineTo(19.2f, 13.85f);
        path.lineTo(17.1f, 11.65f);
        path.lineTo(15, 13.85f);
        path.close();
        c.drawPath(path, pen(accent, selected ? 0 : 1.25f));
    }

    private void diamond(Canvas c, float halfW, float halfH, int color) {
        path.rewind();
        path.moveTo(12, 12 - halfH);
        path.lineTo(12 + halfW, 12);
        path.lineTo(12, 12 + halfH);
        path.lineTo(12 - halfW, 12);
        path.close();
        c.drawPath(path, pen(color, 0));
    }

    private void compass(Canvas c, float line) {
        for (int i = 0; i < 4; i++) {
            c.drawArc(3.5f, 3.5f, 20.5f, 20.5f, 18 + 90 * i, 54, false, pen(ink, line));
        }
        path.rewind();
        path.moveTo(12, 1.25f);
        path.lineTo(14.4f, 9.6f);
        path.lineTo(23, 12);
        path.lineTo(14.4f, 14.4f);
        path.lineTo(12, 23);
        path.lineTo(9.6f, 14.4f);
        path.lineTo(1, 12);
        path.lineTo(9.6f, 9.6f);
        path.close();
        c.drawPath(path, pen(accent, selected ? 0 : 1.3f));
        if (selected) diamond(c, 1.65f, 2.4f, Ui.NAV);
    }

    private void orbit(Canvas c, float line) {
        if (selected) c.drawCircle(12, 12, 8.5f, pen(Ui.PRIMARY_SOFT, 0));
        c.drawCircle(12, 12, 8.5f, pen(ink, line));
        c.drawOval(8.3f, 3.5f, 15.7f, 20.5f, pen(ink, 1.35f));
        int saved = c.save();
        c.rotate(-26, 12, 12);
        c.drawOval(1, 8.8f, 23, 15.2f, pen(accent, 1.5f));
        c.drawCircle(21.5f, 10.4f, selected ? 2 : 1.4f, pen(accent, 0));
        c.restoreToCount(saved);
    }

    private void gear(Canvas c, float line) {
        c.drawCircle(12, 12, 7.45f, pen(ink, line));
        int saved = c.save();
        for (int i = 0; i < 8; i++) {
            c.drawLine(12, 2, 12, 4.1f, pen(ink, line + 0.65f));
            c.rotate(45, 12, 12);
        }
        c.restoreToCount(saved);
        path.rewind();
        path.moveTo(12, 7.6f);
        path.lineTo(15.8f, 9);
        path.quadTo(15.8f, 14.8f, 12, 16.6f);
        path.quadTo(8.2f, 14.8f, 8.2f, 9);
        path.close();
        c.drawPath(path, pen(accent, selected ? 0 : 1.45f));
    }

    private void readerShield(Canvas c) {
        path.rewind();
        path.moveTo(12, 1.6f);
        path.lineTo(21, 5);
        path.quadTo(21, 17, 12, 22.4f);
        path.quadTo(3, 17, 3, 5);
        path.close();
        c.drawPath(path, pen(0xffad96e6, 0));
        c.drawPath(path, pen(0xfff8f3ff, 1.9f));
        diamond(c, 5, 7, 0xff6b5095);
        diamond(c, 3.1f, 4.6f, Color.WHITE);
    }
}
