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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Pure GPU Liquid Glass capsule drawable for PrismUI V2 top bar pills & slide-out menu bar.
 *
 * <p>Zero CPU pixel loops — draws dark-neutral translucent glass, subtle top specular sheen, and a
 * crisp 1dp directional glass rim at 60 fps even over live 720p hardware video playback.</p>
 */
final class PrismGlassDrawable extends Drawable {

    private final float density;
    private final boolean itemMode;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean focused;
    private int lastW = -1, lastH = -1;

    /**
     * @param itemMode true for an individual button inside the slide-out menu bar (transparent when
     *                 unfocused, bright glass pill when focused); false for an outer glass capsule.
     */
    PrismGlassDrawable(float density, boolean itemMode) {
        this.density = density;
        this.itemMode = itemMode;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density * 0.9f));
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

        if (b.width() != lastW || b.height() != lastH) {
            lastW = b.width();
            lastH = b.height();
            if (itemMode) {
                fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x44FFFFFF, 0x26FFFFFF, Shader.TileMode.CLAMP));
                rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x70FFFFFF, 0x22FFFFFF, Shader.TileMode.CLAMP));
            } else if (focused) {
                fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0xA6282E3A, 0xB8181C24, Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(0, rect.top, 0, rect.top + rect.height() * 0.48f,
                        0x28FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x75FFFFFF, 0x26FFFFFF, Shader.TileMode.CLAMP));
            } else {
                fill.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x801A1E28, 0x9910131A, Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(0, rect.top, 0, rect.top + rect.height() * 0.45f,
                        0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x4CFFFFFF, 0x18FFFFFF, Shader.TileMode.CLAMP));
            }
        }

        canvas.drawRoundRect(rect, radius, radius, fill);
        if (!itemMode) {
            canvas.drawRoundRect(rect, radius, radius, sheen);
        }
        canvas.drawRoundRect(rect, radius, radius, rim);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
