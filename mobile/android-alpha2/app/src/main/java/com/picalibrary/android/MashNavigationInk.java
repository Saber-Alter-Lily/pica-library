package com.picalibrary.android;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.widget.Button;
import androidx.core.graphics.ColorUtils;

/** Thin fixed selection mark, independent of the transient touch ripple. */
final class MashNavigationInk extends Drawable {
    private final float density;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path star = new Path();

    static void apply(Button button, boolean selected) {
        button.setStateListAnimator(null);
        button.setElevation(0f);
        int tint = ColorUtils.setAlphaComponent(Ui.PRIMARY, Ui.dark() ? 40 : 28);
        Drawable indicator = selected ? new MashNavigationInk(button) : null;
        RippleDrawable feedback = new RippleDrawable(ColorStateList.valueOf(tint), indicator,
                Ui.rounded(Color.WHITE, 20, button.getContext()));
        feedback.setRadius(Ui.dp(button.getContext(), 25));
        button.setBackground(feedback);
    }

    private MashNavigationInk(Button button) {
        density = button.getResources().getDisplayMetrics().density;
        pen.setColor(Ui.PRIMARY);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeWidth(1.05f);
        star.moveTo(0, 0);
        star.lineTo(2.6f, 2.2f);
        star.lineTo(0, 4.4f);
        star.lineTo(-2.6f, 2.2f);
        star.close();
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int saved = c.save();
        c.translate(b.exactCenterX(), b.top);
        c.scale(density, density);
        float end = Math.min(17, b.width() / (2 * density) - 2);
        if (end > 5) {
            c.drawLine(-end, 2.2f, -5, 2.2f, pen);
            c.drawLine(5, 2.2f, end, 2.2f, pen);
        }
        c.drawPath(star, pen);
        c.restoreToCount(saved);
    }
    @Override public void setAlpha(int alpha) { pen.setAlpha(alpha); invalidateSelf(); }
    @Override public int getAlpha() { return pen.getAlpha(); }
    @Override public void setColorFilter(ColorFilter filter) { pen.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
