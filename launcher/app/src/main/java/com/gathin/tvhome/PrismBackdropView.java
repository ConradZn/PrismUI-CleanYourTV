package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Animated PrismUI backdrop with per-app cinema showcase art and live refraction snapshot for the
 * Liquid Glass dock (config.xml / config.json: {@code prism_backdrop}).
 *
 * When a theme ships {@code wallpapers/<package>.jpg} (e.g. for Prime Video, Netflix, YouTube),
 * focusing that app crossfades smoothly into its artwork with subtle Ken Burns drift. Other apps
 * fall back to a low-RAM animated prismatic aurora (160x90 offscreen texture, ~58 KB).
 *
 * Exposes a tiny pre-blurred refraction bitmap ({@link #refractionBitmap()}) so {@link DockDecoration}
 * can render real optical magnification and glass refraction directly from the current backdrop.
 */
public class PrismBackdropView extends View {

    private static final int TEX_W = 160;
    private static final int TEX_H = 90;
    private static final int REF_W = 128;
    private static final int REF_H = 72;
    private static final long FRAME_MS = 48L;        // ~20 fps: calm, fluid motion on 1 GB TVs
    private static final long FADE_MS = 380L;
    private static final int MAX_CACHE = 4;

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blitPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint artPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint fadePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cinemaVignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private final RectF srcRect = new RectF();
    private final RectF dstRect = new RectF();
    private final Matrix drawMatrix = new Matrix();

    private final Map<String, Bitmap> artCache = new LinkedHashMap<String, Bitmap>(MAX_CACHE + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private final Map<String, Bitmap> blurCache = new LinkedHashMap<String, Bitmap>(MAX_CACHE + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private final ExecutorService loader = Executors.newSingleThreadExecutor();

    private Bitmap buffer;
    private Canvas bufferCanvas;
    private Bitmap refraction;
    private Canvas refractionCanvas;

    private File wallpapersDir;
    private String focusedPkg = "";
    private Bitmap currentArt;
    private Bitmap currentBlur;
    private Bitmap previousArt;
    private long fadeStartMs;

    private boolean enabled;
    private boolean reducedMotion;
    private boolean running;
    private long startMs;
    @Nullable
    private Runnable onBackdropUpdated;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running || !enabled || reducedMotion) return;
            long now = SystemClock.uptimeMillis();
            if (currentArt == null) {
                renderPrismFrame(now - startMs);
            } else {
                updateRefractionFromArt(now);
            }
            invalidate();
            if (onBackdropUpdated != null) onBackdropUpdated.run();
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

    public void setOnBackdropUpdated(@Nullable Runnable listener) {
        this.onBackdropUpdated = listener;
    }

    public void configure(boolean enabled, boolean reducedMotion, @Nullable File themeDir) {
        this.enabled = enabled;
        this.reducedMotion = reducedMotion;
        this.wallpapersDir = themeDir != null ? new File(themeDir, "wallpapers") : null;
        if (!enabled) {
            stop();
            setVisibility(GONE);
            releaseBuffers();
            return;
        }
        setVisibility(VISIBLE);
        ensureBuffers();
        if (startMs == 0L) startMs = SystemClock.uptimeMillis();
        renderPrismFrame(0L);
        invalidate();
    }

    /** Updates the cinema backdrop to match the focused app package if a matching file exists. */
    public void setFocusedPackage(@Nullable String pkg) {
        if (!enabled) return;
        String key = pkg == null ? "" : pkg;
        if (key.equals(focusedPkg)) return;
        focusedPkg = key;

        if (key.isEmpty() || wallpapersDir == null) {
            switchArt(null, null);
            return;
        }
        Bitmap cached = artCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            switchArt(cached, blurCache.get(key));
            return;
        }
        final File match = findBackdropFile(wallpapersDir, key);
        if (match == null) {
            switchArt(null, null);
            return;
        }
        final String requested = key;
        loader.execute(() -> {
            Bitmap decoded = decodeScaled(match, 1280, 720);
            if (decoded == null) return;
            Bitmap blurred = makeBlurredRefraction(decoded);
            post(() -> {
                if (!enabled) return;
                artCache.put(requested, decoded);
                if (blurred != null) blurCache.put(requested, blurred);
                if (requested.equals(focusedPkg)) {
                    switchArt(decoded, blurred);
                }
            });
        });
    }

    /** Small soft bitmap of the active backdrop for DockDecoration's Liquid Glass refraction shader. */
    @Nullable
    public Bitmap refractionBitmap() {
        if (!enabled) return null;
        return refraction != null ? refraction : buffer;
    }

    public void start() {
        if (!enabled || running) return;
        ensureBuffers();
        long now = SystemClock.uptimeMillis();
        if (startMs == 0L) startMs = now;
        if (currentArt == null) renderPrismFrame(now - startMs);
        else updateRefractionFromArt(now);
        invalidate();
        if (onBackdropUpdated != null) onBackdropUpdated.run();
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
        cinemaVignettePaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[] {0x70000000, 0x10000000, 0x18000000, 0xB8000000},
                new float[] {0f, 0.22f, 0.66f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!enabled) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (dst.isEmpty()) dst.set(0, 0, w, h);

        long now = SystemClock.uptimeMillis();
        float fade = (fadeStartMs > 0L && !reducedMotion)
                ? Math.min(1f, (now - fadeStartMs) / (float) FADE_MS)
                : 1f;
        if (fade >= 1f) previousArt = null;

        if (currentArt == null) {
            if (buffer != null) canvas.drawBitmap(buffer, null, dst, blitPaint);
            if (previousArt != null && !previousArt.isRecycled() && fade < 1f) {
                fadePaint.setAlpha(Math.round((1f - fade) * 255f));
                drawKenBurns(canvas, previousArt, w, h, now - startMs, fadePaint);
                canvas.drawRect(0f, 0f, w, h, cinemaVignettePaint);
            }
            return;
        }

        // Previous layer underneath while crossfading
        if (fade < 1f) {
            if (previousArt != null && !previousArt.isRecycled()) {
                artPaint.setAlpha(255);
                drawKenBurns(canvas, previousArt, w, h, now - startMs, artPaint);
            } else if (buffer != null) {
                canvas.drawBitmap(buffer, null, dst, blitPaint);
            }
        }
        artPaint.setAlpha(Math.round(fade * 255f));
        drawKenBurns(canvas, currentArt, w, h, now - startMs, artPaint);
        canvas.drawRect(0f, 0f, w, h, cinemaVignettePaint);
    }

    private void switchArt(@Nullable Bitmap next, @Nullable Bitmap nextBlur) {
        if (next == currentArt) return;
        previousArt = currentArt;
        currentArt = next;
        currentBlur = nextBlur;
        fadeStartMs = SystemClock.uptimeMillis();
        ensureBuffers();
        if (currentArt == null) {
            renderPrismFrame(fadeStartMs - startMs);
        } else {
            updateRefractionFromArt(fadeStartMs);
        }
        invalidate();
        if (onBackdropUpdated != null) onBackdropUpdated.run();
    }

    private void drawKenBurns(Canvas canvas, Bitmap bmp, int w, int h, long elapsedMs, Paint paint) {
        float bw = bmp.getWidth();
        float bh = bmp.getHeight();
        if (bw <= 0 || bh <= 0) return;
        float baseScale = Math.max(w / bw, h / bh);
        float zoom = reducedMotion ? 1.0f : (1.025f + 0.022f * (float) Math.sin(elapsedMs / 1000.0 * 0.24));
        float scale = baseScale * zoom;
        float panX = reducedMotion ? 0f : (w * 0.012f * (float) Math.sin(elapsedMs / 1000.0 * 0.17));
        float panY = reducedMotion ? 0f : (h * 0.008f * (float) Math.cos(elapsedMs / 1000.0 * 0.14));
        float dx = (w - bw * scale) * 0.5f + panX;
        float dy = (h - bh * scale) * 0.5f + panY;
        drawMatrix.reset();
        drawMatrix.postScale(scale, scale);
        drawMatrix.postTranslate(dx, dy);
        canvas.drawBitmap(bmp, drawMatrix, paint);
    }

    private void updateRefractionFromArt(long now) {
        if (refractionCanvas == null) return;
        Bitmap src = (currentBlur != null && !currentBlur.isRecycled()) ? currentBlur : currentArt;
        if (src == null || src.isRecycled()) return;
        artPaint.setAlpha(255);
        drawKenBurns(refractionCanvas, src, REF_W, REF_H, now - startMs, artPaint);
    }

    @Nullable
    private static File findBackdropFile(File dir, String pkg) {
        if (!dir.isDirectory()) return null;
        String[] exts = {".jpg", ".jpeg", ".webp", ".png"};
        for (String ext : exts) {
            File f = new File(dir, pkg + ext);
            if (f.isFile() && f.length() > 0) return f;
        }
        return null;
    }

    @Nullable
    private static Bitmap decodeScaled(File file, int maxW, int maxH) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while ((bounds.outWidth / (sample * 2)) >= maxW && (bounds.outHeight / (sample * 2)) >= maxH) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Multi-pass downsample/upsample creates a buttery optical glass blur in <1 ms on any TV CPU. */
    @Nullable
    private static Bitmap makeBlurredRefraction(Bitmap src) {
        try {
            Bitmap tiny = Bitmap.createScaledBitmap(src, 40, 22, true);
            Bitmap mid = Bitmap.createScaledBitmap(tiny, REF_W, REF_H, true);
            if (tiny != src && tiny != mid) tiny.recycle();
            return mid;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void ensureBuffers() {
        if (buffer == null) {
            buffer = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
            bufferCanvas = new Canvas(buffer);
        }
        if (refraction == null) {
            refraction = Bitmap.createBitmap(REF_W, REF_H, Bitmap.Config.ARGB_8888);
            refractionCanvas = new Canvas(refraction);
        }
    }

    private void releaseBuffers() {
        bufferCanvas = null;
        refractionCanvas = null;
        if (buffer != null) {
            buffer.recycle();
            buffer = null;
        }
        if (refraction != null) {
            refraction.recycle();
            refraction = null;
        }
        artCache.clear();
        blurCache.clear();
        currentArt = null;
        currentBlur = null;
        previousArt = null;
    }

    private void renderPrismFrame(long elapsedMs) {
        if (bufferCanvas == null) return;
        double t = elapsedMs / 1000.0;

        bufferCanvas.drawRect(0f, 0f, TEX_W, TEX_H, basePaint);

        drawOrb(
                TEX_W * (0.28f + 0.16f * (float) Math.sin(t * 0.21)),
                TEX_H * (0.34f + 0.14f * (float) Math.cos(t * 0.17)),
                TEX_W * 0.44f,
                0x5200D4FF, 0x1A0088CC);
        drawOrb(
                TEX_W * (0.70f + 0.15f * (float) Math.cos(t * 0.18 + 1.1)),
                TEX_H * (0.40f + 0.16f * (float) Math.sin(t * 0.15 + 0.7)),
                TEX_W * 0.48f,
                0x587C3AED, 0x1C4C1D95);
        drawOrb(
                TEX_W * (0.80f + 0.12f * (float) Math.sin(t * 0.14 + 2.4)),
                TEX_H * (0.72f + 0.10f * (float) Math.cos(t * 0.19 + 0.3)),
                TEX_W * 0.38f,
                0x44EC4899, 0x149D174D);
        drawOrb(
                TEX_W * (0.46f + 0.20f * (float) Math.sin(t * 0.16 + 3.6)),
                TEX_H * (0.82f + 0.08f * (float) Math.cos(t * 0.13 + 1.8)),
                TEX_W * 0.46f,
                0x542563EB, 0x1A1E3A8A);
        drawOrb(
                TEX_W * (0.24f + 0.22f * (float) Math.cos(t * 0.13 + 4.5)),
                TEX_H * (0.78f + 0.07f * (float) Math.sin(t * 0.20 + 2.0)),
                TEX_W * 0.34f,
                0x3C2DD4BF, 0x100D9488);

        bufferCanvas.drawRect(0f, 0f, TEX_W, TEX_H, vignettePaint);

        if (refractionCanvas != null) {
            srcRect.set(0f, 0f, TEX_W, TEX_H);
            dstRect.set(0f, 0f, REF_W, REF_H);
            refractionCanvas.drawBitmap(buffer, null, dstRect, blitPaint);
        }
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
