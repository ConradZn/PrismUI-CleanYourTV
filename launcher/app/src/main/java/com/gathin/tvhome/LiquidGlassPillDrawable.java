package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Interactive 1:1 native-resolution Liquid Glass pill background for top-bar buttons (Inputs, Wi-Fi, Settings).
 */
final class LiquidGlassPillDrawable extends Drawable {

    private final View owner;
    private final PrismBackdropView backdrop;
    private final LiquidGlassLens lens;
    private final float density;
    private final RectF rect = new RectF();
    private final int[] ownerLoc = new int[2];
    private final int[] backdropLoc = new int[2];
    private boolean focused;

    LiquidGlassPillDrawable(View owner, PrismBackdropView backdrop, float density) {
        this.owner = owner;
        this.backdrop = backdrop;
        this.density = density;
        // Full 1:1 native resolution: 8dp curved bezel, 9dp optical bend, dark clear crystal tint
        this.lens = new LiquidGlassLens(8f, 9f, 0.28f, density);
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean next = false;
        for (int s : state) {
            if (s == android.R.attr.state_focused || s == android.R.attr.state_pressed) {
                next = true;
                break;
            }
        }
        if (next != focused) {
            focused = next;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        rect.set(b);
        float radius = rect.height() * 0.5f;
        owner.getLocationInWindow(ownerLoc);
        backdrop.getLocationInWindow(backdropLoc);
        float screenLeft = ownerLoc[0] - backdropLoc[0];
        float screenTop = ownerLoc[1] - backdropLoc[1];
        lens.draw(canvas, rect, radius, screenLeft, screenTop,
                backdrop.getWidth(), backdrop.getHeight(),
                backdrop.refractionBitmap(), backdrop.version(), density, focused);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
