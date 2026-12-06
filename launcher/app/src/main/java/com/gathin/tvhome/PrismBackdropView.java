package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Subtle animated prismatic ambient backdrop for the PrismUI theme (config.xml / config.json:
 * {@code prism_backdrop}). Renders into a small 160x90 ARGB_8888 bitmap (~58 KB) and stretches it
 * with bilinear filtering for silky optical blur and negligible CPU/GPU cost on 1 GB TVs.
 *
 * Pauses automatically when Home is not visible and draws a single calm frame under reduced_motion.
 */
public class PrismBackdropView extends View {

    private static final int TEX_W = 160;
    private static final int TEX_H = 90;
    private static final long FRAME_MS = 48L;   // ~20 fps: serene, fluid drift without stressing low-end TVs

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blitPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();

    private Bitmap buffer;
    private Canvas bufferCanvas;
    private boolean enabled;
    private boolean reducedMotion;
    private boolean running;
    private long startMs;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running || !enabled || reducedMotion) return;
            renderFrame(SystemClock.uptimeMillis() - startMs);
            invalidate();
            postDelayed(this, FRAME_MS);
        }
    };

    public PrismBackdropView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        orbPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        basePaint.setShader(new LinearGradient(
                0f, 0f, 0f, TEX_H,
                new int[] {0xFF040711, 0xFF070B1A, 0xFF090C1C, 0xFF04060D},
                new float[] {0f, 0.35f, 0.72f, 1f},
                Shader.TileMode.CLAMP));
        vignettePaint.setShader(new LinearGradient(
                0f, 0f, 0f, TEX_H,
                new int[] {0x55000000, 0x00000000, 0x00000000, 0x66000000},
                new float[] {0f, 0.24f, 0.78f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    public void configure(boolean enabled, boolean reducedMotion) {
        this.enabled = enabled;
        this.reducedMotion = reducedMotion;
        if (!enabled) {
            stop();
            setVisibility(GONE);
            releaseBuffer();
            return;
        }
        setVisibility(VISIBLE);
        ensureBuffer();
        if (startMs == 0L) startMs = SystemClock.uptimeMillis();
        renderFrame(0L);
        invalidate();
    }

    public void start() {
        if (!enabled || running) return;
        ensureBuffer();
        if (startMs == 0L) startMs = SystemClock.uptimeMillis();
        renderFrame(SystemClock.uptimeMillis() - startMs);
        invalidate();
        if (reducedMotion) return;
        running = true;
        removeCallbacks(tick);
        postDelayed(tick, FRAME_MS);
    }

    public void stop() {
        running = false;
        removeCallbacks(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        dst.set(0, 0, w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!enabled || buffer == null) return;
        if (dst.isEmpty()) dst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(buffer, null, dst, blitPaint);
    }

    private void ensureBuffer() {
        if (buffer != null) return;
        buffer = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
        bufferCanvas = new Canvas(buffer);
    }

    private void releaseBuffer() {
        bufferCanvas = null;
        if (buffer != null) {
            buffer.recycle();
            buffer = null;
        }
    }

    private void renderFrame(long elapsedMs) {
        if (bufferCanvas == null) return;
        double t = elapsedMs / 1000.0;

        // Deep obsidian-midnight base
        bufferCanvas.drawRect(0f, 0f, TEX_W, TEX_H, basePaint);

        // 1. Prism Cyan / Aqua ribbon drifting gently through upper-left/center
        drawOrb(
                TEX_W * (0.28f + 0.16f * (float) Math.sin(t * 0.21)),
                TEX_H * (0.34f + 0.14f * (float) Math.cos(t * 0.17)),
                TEX_W * 0.44f,
                0x5200D4FF, 0x1A0088CC);

        // 2. Iridescent Violet / Amethyst glow gliding across center-right
        drawOrb(
                TEX_W * (0.70f + 0.15f * (float) Math.cos(t * 0.18 + 1.1)),
                TEX_H * (0.40f + 0.16f * (float) Math.sin(t * 0.15 + 0.7)),
                TEX_W * 0.48f,
                0x587C3AED, 0x1C4C1D95);

        // 3. Soft Rose / Magenta prism accent along right horizon
        drawOrb(
                TEX_W * (0.80f + 0.12f * (float) Math.sin(t * 0.14 + 2.4)),
                TEX_H * (0.72f + 0.10f * (float) Math.cos(t * 0.19 + 0.3)),
                TEX_W * 0.38f,
                0x44EC4899, 0x149D174D);

        // 4. Deep Sapphire / Indigo wash behind the Liquid Glass dock
        drawOrb(
                TEX_W * (0.46f + 0.20f * (float) Math.sin(t * 0.16 + 3.6)),
                TEX_H * (0.82f + 0.08f * (float) Math.cos(t * 0.13 + 1.8)),
                TEX_W * 0.46f,
                0x542563EB, 0x1A1E3A8A);

        // 5. Luminous Teal-Ice caustic passing slowly behind the dock capsule
        drawOrb(
                TEX_W * (0.24f + 0.22f * (float) Math.cos(t * 0.13 + 4.5)),
                TEX_H * (0.78f + 0.07f * (float) Math.sin(t * 0.20 + 2.0)),
                TEX_W * 0.34f,
                0x3C2DD4BF, 0x100D9488);

        // Subtle top/bottom vignette so the clock, top pills and dock keep crisp contrast
        bufferCanvas.drawRect(0f, 0f, TEX_W, TEX_H, vignettePaint);
    }

    private void drawOrb(float cx, float cy, float radius, int centerColor, int midColor) {
        orbPaint.setShader(new RadialGradient(
                cx, cy, radius,
                new int[] {centerColor, midColor, 0x00000000},
                new float[] {0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        bufferCanvas.drawCircle(cx, cy, radius, orbPaint);
    }
}
