package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Real optical tvOS 27 Liquid Glass capsule drawable for the top-right clock+avatar pill and
 * slide-out Menu Bar. Uses asynchronous {@link LiquidGlassLens} refraction of the live trailer
 * frame behind the pill for zero-jank 60 fps navigation.
 */
final class PrismGlassDrawable extends Drawable {

    private final View owner;
    @Nullable
    private final NetflixTrailerView trailer;
    private final float density;
    private final boolean itemMode;
    @Nullable
    private final LiquidGlassLens lens;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int[] viewLoc = new int[2];
    private final int[] trailerLoc = new int[2];
    private boolean focused;
    private int lastW = -1, lastH = -1;

    PrismGlassDrawable(View owner, @Nullable NetflixTrailerView trailer, float density, boolean itemMode) {
        this.owner = owner;
        this.trailer = trailer;
        this.density = density;
        this.itemMode = itemMode;
        this.lens = (!itemMode && trailer != null)
                ? new LiquidGlassLens(12f, 16f, 0.16f, density, true)
                : null;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density));
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean nowFocused = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_focused || s == android.R.attr.state_pressed) {
                    nowFocused = true;
                    break;
                }
            }
        }
        if (nowFocused != focused) {
            focused = nowFocused;
            lastH = -1;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        if (itemMode && !focused) return;

        float inset = Math.max(0.5f, density * 0.5f);
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        float radius = rect.height() / 2f;

        if (lens != null && trailer != null && trailer.getWidth() > 0 && trailer.getHeight() > 0) {
            owner.getLocationInWindow(viewLoc);
            trailer.getLocationInWindow(trailerLoc);
            float screenLeft = (viewLoc[0] - trailerLoc[0]) + rect.left;
            float screenTop = (viewLoc[1] - trailerLoc[1]) + rect.top;
            lens.draw(canvas, rect, radius, screenLeft, screenTop,
                    trailer.getWidth(), trailer.getHeight(),
                    trailer.refractionBitmap(), trailer.refractionVersion(),
                    density, focused, owner::invalidate);
            return;
        }

        if (b.width() != lastW || b.height() != lastH) {
            lastW = b.width();
            lastH = b.height();
            fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    0x50FFFFFF, 0x2CFFFFFF, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    0x90FFFFFF, 0x30FFFFFF, Shader.TileMode.CLAMP));
        }
        canvas.drawRoundRect(rect, radius, radius, fill);
        canvas.drawRoundRect(rect, radius, radius, rim);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
