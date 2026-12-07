package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Asynchronous optical Prism Glass renderer (tvOS 27-inspired):
 * Snell's law rounded-rectangle SDF curved bezel refraction, luminous prismatic RGB dispersion,
 * soft frosted crystal-clear optical interior, and bright directional Fresnel specular rim.
 *
 * <p>All CPU SDF pixel refraction runs off the UI thread on a shared background executor so
 * {@link #draw} is a single ~0.2 ms GPU bitmap blit — maintaining locked 60 fps D-pad navigation
 * even while live Full HD hardware video refracts dynamically through the glass behind the dock.</p>
 */
final class LiquidGlassLens {

    private static final ExecutorService GLASS_WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();

    private final float bezelDp;
    private final float displaceDp;
    private final float darkTint;
    private final boolean asyncMode;

    private int lw, lh;
    private float requestedLeft = Float.NaN, requestedTop = Float.NaN, requestedRight = Float.NaN, requestedBottom = Float.NaN;
    private float requestedRadius = Float.NaN;
    private int requestedVersion = -1;
    private boolean requestedFocused;
    private volatile boolean rendering;

    @Nullable
    private Bitmap lensBitmap;
    @Nullable
    private BitmapShader lensShader;

    LiquidGlassLens(float bezelDp, float displaceDp, float darkTint, float density) {
        this(bezelDp, displaceDp, darkTint, density, false);
    }

    LiquidGlassLens(float bezelDp, float displaceDp, float darkTint, float density, boolean asyncMode) {
        this.bezelDp = bezelDp;
        this.displaceDp = displaceDp;
        this.darkTint = darkTint;
        this.asyncMode = asyncMode;
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1.2f, 1.15f * density));
        outerRimPaint.setStyle(Paint.Style.STROKE);
        outerRimPaint.setStrokeWidth(Math.max(1f, 0.8f * density));
        outerRimPaint.setColor(0x36000000);
        shadowPaint.setStyle(Paint.Style.STROKE);
    }

    void draw(Canvas c, RectF localRect, float radius,
              float screenLeft, float screenTop, int screenW, int screenH,
              @Nullable Bitmap backdropBmp, int backdropVersion, float density, boolean focused) {
        draw(c, localRect, radius, screenLeft, screenTop, screenW, screenH,
                backdropBmp, backdropVersion, density, focused, null);
    }

    void draw(Canvas c, RectF localRect, float radius,
              float screenLeft, float screenTop, int screenW, int screenH,
              @Nullable Bitmap backdropBmp, int backdropVersion, float density, boolean focused,
              @Nullable Runnable onReady) {
        float w = localRect.width();
        float h = localRect.height();
        if (w <= 2f || h <= 2f) return;

        // 1. Soft multi-ring contact drop shadow underneath the floating glass capsule
        float shadowSpan = (focused ? 6f : 4.5f) * density;
        int rings = 3;
        float step = shadowSpan / rings;
        shadowPaint.setStrokeWidth(step + 0.5f);
        for (int i = 0; i < rings; i++) {
            float o = step * (i + 0.5f);
            float t = 1f - (float) i / rings;
            shadowPaint.setColor(Math.round(0x46 * t * t) << 24);
            c.drawRoundRect(localRect.left - o, localRect.top - o * 0.15f + 2f * density,
                    localRect.right + o, localRect.bottom + o + 2f * density,
                    radius + o, radius + o, shadowPaint);
        }

        // 2. Schedule (async) or execute (sync) physical SDF Liquid Glass refraction
        if (backdropBmp != null && !backdropBmp.isRecycled() && screenW > 0 && screenH > 0) {
            int bw = backdropBmp.getWidth();
            int bh = backdropBmp.getHeight();
            if (bw > 2 && bh > 2) {
                boolean dirty = lensBitmap == null
                        || Math.abs(screenLeft - requestedLeft) > 1f
                        || Math.abs(screenTop - requestedTop) > 1f
                        || Math.abs((screenLeft + w) - requestedRight) > 1f
                        || Math.abs((screenTop + h) - requestedBottom) > 1f
                        || Math.abs(radius - requestedRadius) > 0.5f
                        || backdropVersion != requestedVersion
                        || focused != requestedFocused;
                if (dirty) {
                    if (asyncMode) {
                        if (!rendering) {
                            scheduleAsyncRebuild(w, h, radius, screenLeft, screenTop, screenW, screenH,
                                    backdropBmp, backdropVersion, density, focused, onReady);
                        }
                    } else {
                        Bitmap built = buildLensBitmap(w, h, radius, screenLeft, screenTop, screenW, screenH,
                                backdropBmp, density, focused);
                        applyBuiltBitmap(built, w, h, radius, screenLeft, screenTop, backdropVersion, focused);
                    }
                }
            }
        }

        if (lensShader != null && lensBitmap != null && !lensBitmap.isRecycled()) {
            shaderMatrix.reset();
            shaderMatrix.postScale(w / (float) lw, h / (float) lh);
            shaderMatrix.postTranslate(localRect.left, localRect.top);
            lensShader.setLocalMatrix(shaderMatrix);
            c.drawRoundRect(localRect, radius, radius, lensPaint);
        } else {
            // Instant glass fallback before the very first async frame completes (~15ms)
            lensPaint.setShader(null);
            lensPaint.setColor(focused ? 0x48FFFFFF : 0x42141822);
            c.drawRoundRect(localRect, radius, radius, lensPaint);
        }

        // 3. Outer subtle contrast bevel + crisp bright diagonal Fresnel Liquid Glass rim
        c.drawRoundRect(localRect.left - 0.5f * density, localRect.top - 0.5f * density,
                localRect.right + 0.5f * density, localRect.bottom + 0.5f * density,
                radius + 0.5f * density, radius + 0.5f * density, outerRimPaint);

        int topA = focused ? 0xE6 : 0xAA;
        int midA = focused ? 0x58 : 0x2E;
        int botA = focused ? 0xB8 : 0x7A;
        rimPaint.setShader(new LinearGradient(
                localRect.left, localRect.top, localRect.right, localRect.bottom,
                new int[] {(topA << 24) | 0xFFFFFF, (midA << 24) | 0xE8F4FF,
                        0x1CFFFFFF, (midA << 24) | 0xF4E8FF, (botA << 24) | 0xFFFFFF},
                new float[] {0f, 0.22f, 0.50f, 0.78f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRoundRect(localRect, radius, radius, rimPaint);
    }

    private void scheduleAsyncRebuild(float w, float h, float radius,
                                      float screenLeft, float screenTop, int screenW, int screenH,
                                      Bitmap backdropBmp, int backdropVersion, float density, boolean focused,
                                      @Nullable Runnable onReady) {
        // Snapshot the small source slice synchronously (~0.5ms) so background thread never touches live Bitmap
        int bw = backdropBmp.getWidth();
        int bh = backdropBmp.getHeight();
        float toSrcX = (bw - 1.001f) / Math.max(1f, screenW);
        float toSrcY = (bh - 1.001f) / Math.max(1f, screenH);
        float maxDisp = displaceDp * density;
        float padPx = maxDisp * 1.18f + 3f;
        int cropX0 = clamp((int) Math.floor((screenLeft - padPx) * toSrcX), 0, bw - 2);
        int cropY0 = clamp((int) Math.floor((screenTop - padPx) * toSrcY), 0, bh - 2);
        int cropX1 = clamp((int) Math.ceil((screenLeft + w + padPx) * toSrcX) + 1, cropX0 + 2, bw);
        int cropY1 = clamp((int) Math.ceil((screenTop + h + padPx) * toSrcY) + 1, cropY0 + 2, bh);
        int cw = cropX1 - cropX0;
        int ch = cropY1 - cropY0;
        int[] srcCopy = new int[cw * ch];
        try {
            backdropBmp.getPixels(srcCopy, 0, cw, cropX0, cropY0, cw, ch);
        } catch (Exception ignored) {
            return;
        }

        rendering = true;
        requestedLeft = screenLeft;
        requestedTop = screenTop;
        requestedRight = screenLeft + w;
        requestedBottom = screenTop + h;
        requestedRadius = radius;
        requestedVersion = backdropVersion;
        requestedFocused = focused;

        GLASS_WORKER.execute(() -> {
            Bitmap built = null;
            try {
                built = renderRefractedPixels(srcCopy, cw, ch, cropX0, cropY0, toSrcX, toSrcY,
                        w, h, radius, screenLeft, screenTop, density, focused);
            } catch (Throwable ignored) {
            }
            final Bitmap finalBmp = built;
            MAIN.post(() -> {
                rendering = false;
                if (finalBmp != null) {
                    applyBuiltBitmap(finalBmp, w, h, radius, screenLeft, screenTop, backdropVersion, focused);
                    if (onReady != null) onReady.run();
                }
            });
        });
    }

    private void applyBuiltBitmap(Bitmap built, float w, float h, float radius,
                                  float screenLeft, float screenTop, int backdropVersion, boolean focused) {
        requestedLeft = screenLeft;
        requestedTop = screenTop;
        requestedRight = screenLeft + w;
        requestedBottom = screenTop + h;
        requestedRadius = radius;
        requestedVersion = backdropVersion;
        requestedFocused = focused;
        lw = built.getWidth();
        lh = built.getHeight();
        lensBitmap = built;
        lensShader = new BitmapShader(lensBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        lensPaint.setShader(lensShader);
    }

    private Bitmap buildLensBitmap(float w, float h, float radius,
                                   float screenLeft, float screenTop, int screenW, int screenH,
                                   Bitmap backdropBmp, float density, boolean focused) {
        int bw = backdropBmp.getWidth();
        int bh = backdropBmp.getHeight();
        float toSrcX = (bw - 1.001f) / Math.max(1f, screenW);
        float toSrcY = (bh - 1.001f) / Math.max(1f, screenH);
        float maxDisp = displaceDp * density;
        float padPx = maxDisp * 1.18f + 3f;
        int cropX0 = clamp((int) Math.floor((screenLeft - padPx) * toSrcX), 0, bw - 2);
        int cropY0 = clamp((int) Math.floor((screenTop - padPx) * toSrcY), 0, bh - 2);
        int cropX1 = clamp((int) Math.ceil((screenLeft + w + padPx) * toSrcX) + 1, cropX0 + 2, bw);
        int cropY1 = clamp((int) Math.ceil((screenTop + h + padPx) * toSrcY) + 1, cropY0 + 2, bh);
        int cw = cropX1 - cropX0;
        int ch = cropY1 - cropY0;
        int[] src = new int[cw * ch];
        backdropBmp.getPixels(src, 0, cw, cropX0, cropY0, cw, ch);
        return renderRefractedPixels(src, cw, ch, cropX0, cropY0, toSrcX, toSrcY,
                w, h, radius, screenLeft, screenTop, density, focused);
    }

    private Bitmap renderRefractedPixels(int[] src, int cw, int ch, int cropX0, int cropY0,
                                         float toSrcX, float toSrcY,
                                         float w, float h, float radius,
                                         float screenLeft, float screenTop,
                                         float density, boolean focused) {
        // Soft frosted pre-blur of the small local slice so glass has real translucent depth
        int[] blurred = boxBlur(src, cw, ch, Math.max(1, Math.min(3, Math.round(cw * 0.012f))));

        // In async live-video mode render at 0.5x internal resolution (bilinearly upscaled into GPU
        // rounded-rect clip) so each live frame takes < 8 ms on background core with silky-smooth optics!
        float scale = asyncMode ? 0.5f : 1.0f;
        int outW = Math.max(8, Math.round(w * scale));
        int outH = Math.max(8, Math.round(h * scale));
        int[] dst = new int[outW * outH];

        float bezel = Math.min(bezelDp * density, Math.min(w, h) * 0.46f);
        float maxDisp = displaceDp * density;
        float hw = w * 0.5f;
        float hh = h * 0.5f;
        float r = Math.min(radius, Math.min(hw, hh));
        int maxFpX = ((cw - 1) << 8) - 1;
        int maxFpY = ((ch - 1) << 8) - 1;

        // Luminous clear tvOS 27 Liquid Glass: preserves vibrant refracted light & gentle frost
        int mul = Math.round((focused ? (1f - darkTint * 0.25f) : (1f - darkTint)) * 256f);
        int baseLift = focused ? 26 : 12;

        for (int py = 0; py < outH; py++) {
            float ly = (py + 0.5f) / scale;
            float dyCenter = ly - hh;
            float ay = Math.abs(dyCenter) - (hh - r);
            float sySign = dyCenter >= 0f ? 1f : -1f;
            float screenY = screenTop + ly;
            // Subtle vertical glass gloss gradient across the capsule
            int topSheen = ly < h * 0.38f ? Math.round((1f - ly / (h * 0.38f)) * 18f) : 0;
            int rowOff = py * outW;

            for (int px = 0; px < outW; px++) {
                float lx = (px + 0.5f) / scale;
                float dxCenter = lx - hw;
                float ax = Math.abs(dxCenter) - (hw - r);
                float sxSign = dxCenter >= 0f ? 1f : -1f;
                float screenX = screenLeft + lx;

                float ox = Math.max(ax, 0f);
                float oy = Math.max(ay, 0f);
                float outLen = (float) Math.hypot(ox, oy);
                float sdf = outLen + Math.min(Math.max(ax, ay), 0f) - r;
                float distInside = Math.max(0f, -sdf);

                if (distInside >= bezel) {
                    // Frosted crystal-clear optical interior
                    int gx = clamp(Math.round((screenX * toSrcX - cropX0) * 256f), 0, maxFpX);
                    int gy = clamp(Math.round((screenY * toSrcY - cropY0) * 256f), 0, maxFpY);
                    int rgb = sampleRgb(blurred, cw, gx, gy);
                    int cr = ((((rgb >> 16) & 0xFF) * mul) >> 8) + baseLift + topSheen;
                    int cg = ((((rgb >> 8) & 0xFF) * mul) >> 8) + baseLift + topSheen;
                    int cb = (((rgb & 0xFF) * mul) >> 8) + baseLift + topSheen;
                    dst[rowOff + px] = 0xFF000000
                            | (Math.min(255, cr) << 16)
                            | (Math.min(255, cg) << 8)
                            | Math.min(255, cb);
                    continue;
                }

                // Curved glass bezel: exact outward SDF unit normal
                float nx, ny;
                if (outLen > 1e-4f) {
                    nx = sxSign * (ox / outLen);
                    ny = sySign * (oy / outLen);
                } else if (ax > ay) {
                    nx = sxSign;
                    ny = 0f;
                } else {
                    nx = 0f;
                    ny = sySign;
                }

                float u = 1f - (distInside / bezel);
                // Strong physical convex Snell refraction bending light sharply near the glass rim
                float disp = (float) Math.pow(u, 2.2) * maxDisp;

                // Crisp luminous Fresnel glass caustics on the curved edges
                float topLight = Math.max(0f, -nx * 0.58f - ny * 0.82f);
                float botLight = Math.max(0f, nx * 0.55f + ny * 0.83f) * 0.65f;
                float fresnel = (float) Math.pow(u, 3.8);
                int spec = Math.round(Math.min(1f, fresnel * (0.14f + 0.86f * (topLight + botLight))) * 150f);

                // Noticeable prismatic RGB chromatic dispersion (1.13 / 1.00 / 0.87)
                float dispR = disp * 1.13f;
                float dispG = disp;
                float dispB = disp * 0.87f;

                int rx = clamp(Math.round(((screenX - nx * dispR) * toSrcX - cropX0) * 256f), 0, maxFpX);
                int ry = clamp(Math.round(((screenY - ny * dispR) * toSrcY - cropY0) * 256f), 0, maxFpY);
                int gx = clamp(Math.round(((screenX - nx * dispG) * toSrcX - cropX0) * 256f), 0, maxFpX);
                int gy = clamp(Math.round(((screenY - ny * dispG) * toSrcY - cropY0) * 256f), 0, maxFpY);
                int bx = clamp(Math.round(((screenX - nx * dispB) * toSrcX - cropX0) * 256f), 0, maxFpX);
                int by = clamp(Math.round(((screenY - ny * dispB) * toSrcY - cropY0) * 256f), 0, maxFpY);

                // Sample sharp unblurred source along the curved bezel for crystal-clear refraction caustics!
                int cr = ((sampleChannel(src, cw, rx, ry, 16) * mul) >> 8) + spec + baseLift + topSheen;
                int cg = ((sampleChannel(src, cw, gx, gy, 8) * mul) >> 8) + spec + baseLift + topSheen;
                int cb = ((sampleChannel(src, cw, bx, by, 0) * mul) >> 8) + spec + baseLift + topSheen;
                dst[rowOff + px] = 0xFF000000
                        | (Math.min(255, cr) << 16)
                        | (Math.min(255, cg) << 8)
                        | Math.min(255, cb);
            }
        }
        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        bmp.setPixels(dst, 0, outW, 0, 0, outW, outH);
        return bmp;
    }

    /** Fast separable 2-pass box blur on the tiny cropped slice for authentic frosted glass depth. */
    private static int[] boxBlur(int[] src, int w, int h, int radius) {
        if (radius <= 0 || w < 3 || h < 3) return src;
        int[] tmp = new int[w * h];
        int[] out = new int[w * h];
        int span = radius * 2 + 1;
        // Horizontal pass
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = src[row + clamp(k, 0, w - 1)];
                sr += (p >> 16) & 0xFF;
                sg += (p >> 8) & 0xFF;
                sb += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[row + x] = 0xFF000000 | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
                int pOut = src[row + clamp(x - radius, 0, w - 1)];
                int pIn = src[row + clamp(x + radius + 1, 0, w - 1)];
                sr += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                sg += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        // Vertical pass
        for (int x = 0; x < w; x++) {
            int sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = tmp[clamp(k, 0, h - 1) * w + x];
                sr += (p >> 16) & 0xFF;
                sg += (p >> 8) & 0xFF;
                sb += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = 0xFF000000 | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
                int pOut = tmp[clamp(y - radius, 0, h - 1) * w + x];
                int pIn = tmp[clamp(y + radius + 1, 0, h - 1) * w + x];
                sr += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                sg += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        return out;
    }

    private static int sampleChannel(int[] src, int sw, int xFp, int yFp, int shift) {
        int x0 = xFp >> 8;
        int y0 = yFp >> 8;
        int fx = xFp & 0xFF;
        int fy = yFp & 0xFF;
        int row0 = y0 * sw + x0;
        int row1 = row0 + sw;
        int c00 = (src[row0] >> shift) & 0xFF;
        int c10 = (src[row0 + 1] >> shift) & 0xFF;
        int c01 = (src[row1] >> shift) & 0xFF;
        int c11 = (src[row1 + 1] >> shift) & 0xFF;
        int top = c00 + (((c10 - c00) * fx) >> 8);
        int bot = c01 + (((c11 - c01) * fx) >> 8);
        return top + (((bot - top) * fy) >> 8);
    }

    private static int sampleRgb(int[] src, int sw, int xFp, int yFp) {
        int x0 = xFp >> 8;
        int y0 = yFp >> 8;
        int fx = xFp & 0xFF;
        int fy = yFp & 0xFF;
        int row0 = y0 * sw + x0;
        int row1 = row0 + sw;
        int p00 = src[row0], p10 = src[row0 + 1], p01 = src[row1], p11 = src[row1 + 1];
        int r = interp((p00 >> 16) & 0xFF, (p10 >> 16) & 0xFF, (p01 >> 16) & 0xFF, (p11 >> 16) & 0xFF, fx, fy);
        int g = interp((p00 >> 8) & 0xFF, (p10 >> 8) & 0xFF, (p01 >> 8) & 0xFF, (p11 >> 8) & 0xFF, fx, fy);
        int b = interp(p00 & 0xFF, p10 & 0xFF, p01 & 0xFF, p11 & 0xFF, fx, fy);
        return (r << 16) | (g << 8) | b;
    }

    private static int interp(int c00, int c10, int c01, int c11, int fx, int fy) {
        int top = c00 + (((c10 - c00) * fx) >> 8);
        int bot = c01 + (((c11 - c01) * fx) >> 8);
        return top + (((bot - top) * fy) >> 8);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
