package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.Nullable;

/**
 * Physical Liquid Glass optical lens renderer (Snell's law rounded-rectangle SDF bezel refraction,
 * bilinear sub-pixel sampling, subtle RGB chromatic dispersion, crystal-clear interior, and
 * directional Fresnel specular highlights).
 */
final class LiquidGlassLens {

    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();

    private final int maxGridW;
    private final int maxGridH;
    private final float bezelRatio;
    private final float displaceRatio;
    private final float darkTint;

    private int lw, lh;
    private int srcW, srcH;
    private float cachedLeft = Float.NaN, cachedTop = Float.NaN, cachedRight = Float.NaN, cachedBottom = Float.NaN;
    private float cachedRadius = Float.NaN;
    private int cachedScreenW, cachedScreenH;

    // Precomputed fixed-point (8-bit fraction) coordinates for buttery smooth bilinear sampling
    private int[] rxFp, ryFp;
    private int[] gxFp, gyFp;
    private int[] bxFp, byFp;
    private int[] specAdd;
    private int[] srcPixels;
    private int[] dstPixels;

    private Bitmap lensBitmap;
    private BitmapShader lensShader;

    LiquidGlassLens(int maxGridW, int maxGridH, float bezelRatio, float displaceRatio, float darkTint, float density) {
        this.maxGridW = maxGridW;
        this.maxGridH = maxGridH;
        this.bezelRatio = bezelRatio;
        this.displaceRatio = displaceRatio;
        this.darkTint = darkTint;
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(1.1f * density);
        shadowPaint.setStyle(Paint.Style.STROKE);
    }

    void draw(Canvas c, RectF localRect, float radius,
              float screenLeft, float screenTop, int screenW, int screenH,
              @Nullable Bitmap backdropBmp, float density, boolean focused) {
        float w = localRect.width();
        float h = localRect.height();
        if (w <= 2f || h <= 2f) return;

        // 1. Soft ambient contact shadow
        float shadowSpan = (focused ? 6f : 4.5f) * density;
        int rings = 4;
        float step = shadowSpan / rings;
        shadowPaint.setStrokeWidth(step + 0.5f);
        for (int i = 0; i < rings; i++) {
            float o = step * (i + 0.5f);
            float t = 1f - (float) i / rings;
            shadowPaint.setColor(Math.round(0x42 * t * t) << 24);
            c.drawRoundRect(localRect.left - o, localRect.top - o * 0.25f + 2f * density,
                    localRect.right + o, localRect.bottom + o + 2f * density,
                    radius + o, radius + o, shadowPaint);
        }

        // 2. Bilinear sub-pixel SDF refraction + subtle RGB dispersion
        if (backdropBmp != null && !backdropBmp.isRecycled() && screenW > 0 && screenH > 0) {
            int bw = backdropBmp.getWidth();
            int bh = backdropBmp.getHeight();
            if (bw > 1 && bh > 1) {
                if (screenLeft != cachedLeft || screenTop != cachedTop
                        || (screenLeft + w) != cachedRight || (screenTop + h) != cachedBottom
                        || radius != cachedRadius || bw != srcW || bh != srcH
                        || screenW != cachedScreenW || screenH != cachedScreenH) {
                    rebuildLut(w, h, radius, screenLeft, screenTop, screenW, screenH, bw, bh);
                }
                renderRefraction(backdropBmp, focused);
                shaderMatrix.reset();
                shaderMatrix.postScale(w / (float) lw, h / (float) lh);
                shaderMatrix.postTranslate(localRect.left, localRect.top);
                lensShader.setLocalMatrix(shaderMatrix);
                c.drawRoundRect(localRect, radius, radius, lensPaint);
            }
        } else {
            lensPaint.setShader(null);
            lensPaint.setColor(focused ? 0x44FFFFFF : 0x340A0E18);
            c.drawRoundRect(localRect, radius, radius, lensPaint);
        }

        // 3. Razor-sharp diagonal Fresnel specular rim
        int topA = focused ? 0xEE : 0xB4;
        int midA = focused ? 0x55 : 0x24;
        int botA = focused ? 0xCC : 0x76;
        rimPaint.setShader(new LinearGradient(
                localRect.left, localRect.top, localRect.right, localRect.bottom,
                new int[] {(topA << 24) | 0xFFFFFF, (midA << 24) | 0xDCEEFF,
                        0x16FFFFFF, (midA << 24) | 0xEADCF8, (botA << 24) | 0xFFFFFF},
                new float[] {0f, 0.24f, 0.50f, 0.78f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRoundRect(localRect, radius, radius, rimPaint);
    }

    private void rebuildLut(float w, float h, float radius,
                            float screenLeft, float screenTop, int screenW, int screenH,
                            int bw, int bh) {
        cachedLeft = screenLeft;
        cachedTop = screenTop;
        cachedRight = screenLeft + w;
        cachedBottom = screenTop + h;
        cachedRadius = radius;
        cachedScreenW = screenW;
        cachedScreenH = screenH;
        srcW = bw;
        srcH = bh;

        float aspect = w / Math.max(1f, h);
        if (aspect >= maxGridW / (float) maxGridH) {
            lw = maxGridW;
            lh = Math.max(20, Math.round(maxGridW / aspect));
        } else {
            lh = maxGridH;
            lw = Math.max(32, Math.round(maxGridH * aspect));
        }
        int total = lw * lh;
        if (rxFp == null || rxFp.length != total) {
            rxFp = new int[total];
            ryFp = new int[total];
            gxFp = new int[total];
            gyFp = new int[total];
            bxFp = new int[total];
            byFp = new int[total];
            specAdd = new int[total];
            dstPixels = new int[total];
        }
        if (lensBitmap == null || lensBitmap.getWidth() != lw || lensBitmap.getHeight() != lh) {
            if (lensBitmap != null) lensBitmap.recycle();
            lensBitmap = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
            lensShader = new BitmapShader(lensBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            lensPaint.setShader(lensShader);
        }

        float hw = w * 0.5f;
        float hh = h * 0.5f;
        float r = Math.min(radius, Math.min(hw, hh));
        float bezel = Math.max(8f, Math.min(hw, hh) * bezelRatio);
        float maxDispPx = bezel * displaceRatio;

        float toSrcX = (bw - 1.001f) / Math.max(1f, screenW);
        float toSrcY = (bh - 1.001f) / Math.max(1f, screenH);
        int maxFpX = ((bw - 1) << 8) - 1;
        int maxFpY = ((bh - 1) << 8) - 1;

        for (int py = 0; py < lh; py++) {
            float ly = (py + 0.5f) * (h / lh);
            float dyCenter = ly - hh;
            float ay = Math.abs(dyCenter) - (hh - r);
            float sySign = dyCenter >= 0f ? 1f : -1f;
            float screenY = screenTop + ly;

            int rowOff = py * lw;
            for (int px = 0; px < lw; px++) {
                float lx = (px + 0.5f) * (w / lw);
                float dxCenter = lx - hw;
                float ax = Math.abs(dxCenter) - (hw - r);
                float sxSign = dxCenter >= 0f ? 1f : -1f;
                float screenX = screenLeft + lx;

                float ox = Math.max(ax, 0f);
                float oy = Math.max(ay, 0f);
                float outLen = (float) Math.hypot(ox, oy);
                float sdf = outLen + Math.min(Math.max(ax, ay), 0f) - r;
                float distInside = Math.max(0f, -sdf);

                float disp = 0f;
                float nx = 0f, ny = 0f;
                int spec = 0;

                if (distInside < bezel) {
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
                    // Smooth convex glass dome edge (Snell's law bend)
                    float u = 1f - (distInside / bezel);
                    disp = (float) Math.pow(u, 2.35) * maxDispPx;

                    // Crisp directional Fresnel specular highlight along opposing rounded curves
                    float topLight = Math.max(0f, -nx * 0.62f - ny * 0.78f);
                    float botLight = Math.max(0f, nx * 0.58f + ny * 0.81f) * 0.58f;
                    float fresnel = (float) Math.pow(u, 3.6);
                    float sVal = Math.min(1f, fresnel * (0.10f + 0.68f * (topLight + botLight)));
                    spec = Math.round(sVal * 195f);
                }

                // Refined optical RGB chromatic dispersion (silky glass prism without harsh colour fringes)
                float dispR = disp * 1.12f;
                float dispG = disp;
                float dispB = disp * 0.88f;

                int idx = rowOff + px;
                rxFp[idx] = clamp(Math.round((screenX - nx * dispR) * toSrcX * 256f), 0, maxFpX);
                ryFp[idx] = clamp(Math.round((screenY - ny * dispR) * toSrcY * 256f), 0, maxFpY);
                gxFp[idx] = clamp(Math.round((screenX - nx * dispG) * toSrcX * 256f), 0, maxFpX);
                gyFp[idx] = clamp(Math.round((screenY - ny * dispG) * toSrcY * 256f), 0, maxFpY);
                bxFp[idx] = clamp(Math.round((screenX - nx * dispB) * toSrcX * 256f), 0, maxFpX);
                byFp[idx] = clamp(Math.round((screenY - ny * dispB) * toSrcY * 256f), 0, maxFpY);
                specAdd[idx] = spec;
            }
        }
    }

    private void renderRefraction(Bitmap backdropBmp, boolean focused) {
        int needed = srcW * srcH;
        if (srcPixels == null || srcPixels.length != needed) {
            srcPixels = new int[needed];
        }
        backdropBmp.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH);

        int mul = Math.round((focused ? (1f - darkTint * 0.25f) : (1f - darkTint)) * 256f);
        int baseLift = focused ? 26 : 3;
        int total = lw * lh;
        int sw = srcW;
        int[] src = srcPixels;
        int[] dst = dstPixels;
        int[] rx = rxFp, ry = ryFp, gx = gxFp, gy = gyFp, bx = bxFp, by = byFp, sp = specAdd;

        for (int i = 0; i < total; i++) {
            int r = sampleChannel(src, sw, rx[i], ry[i], 16);
            int g = sampleChannel(src, sw, gx[i], gy[i], 8);
            int b = sampleChannel(src, sw, bx[i], by[i], 0);
            int add = sp[i] + baseLift;

            r = ((r * mul) >> 8) + add;
            g = ((g * mul) >> 8) + add;
            b = ((b * mul) >> 8) + add;
            if (r > 255) r = 255;
            if (g > 255) g = 255;
            if (b > 255) b = 255;
            dst[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        lensBitmap.setPixels(dst, 0, lw, 0, 0, lw, lh);
    }

    /** Fast fixed-point bilinear sample of a single 8-bit channel (shift = 16 for R, 8 for G, 0 for B). */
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

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
