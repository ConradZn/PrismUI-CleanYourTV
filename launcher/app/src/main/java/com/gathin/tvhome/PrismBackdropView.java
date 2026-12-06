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
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Static 1:1 native-resolution per-app cinema backdrop for PrismUI (config.xml / config.json:
 * {@code prism_backdrop}).
 *
 * Renders the active backdrop once at full screen resolution into {@link #screenBitmap} and exposes
 * that exact bitmap + monotonic {@link #version()} to {@link LiquidGlassLens}, guaranteeing:
 * - Zero pixelation (1:1 native screen pixels, ARGB_8888, no downscaled intermediate buffer)
 * - Zero idle CPU/GPU cost (no animation loop)
 * - Exact frame synchronization between the backdrop and the Liquid Glass dock / top buttons
 */
public class PrismBackdropView extends View {

    private static final int MAX_CACHE = 4;

    private final Paint drawPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix coverMatrix = new Matrix();
    private final Rect dst = new Rect();

    private final Map<String, Bitmap> artCache = new LinkedHashMap<String, Bitmap>(MAX_CACHE + 1, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private final ExecutorService loader = Executors.newSingleThreadExecutor();

    @Nullable
    private File wallpapersDir;
    private String focusedPkg = "";
    @Nullable
    private Bitmap currentArt;

    /** Screen-sized ARGB_8888 composite shared identically by onDraw() and LiquidGlassLens. */
    @Nullable
    private Bitmap screenBitmap;
    @Nullable
    private Canvas screenCanvas;
    private int screenW, screenH;
    private int version = 1;

    private boolean enabled;
    @Nullable
    private Runnable onBackdropUpdated;

    public PrismBackdropView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    public void setOnBackdropUpdated(@Nullable Runnable listener) {
        this.onBackdropUpdated = listener;
    }

    public void configure(boolean enabled, @Nullable File themeDir) {
        this.enabled = enabled;
        this.wallpapersDir = themeDir != null ? new File(themeDir, "wallpapers") : null;
        if (!enabled) {
            setVisibility(GONE);
            releaseBuffers();
            return;
        }
        setVisibility(VISIBLE);
        if (screenW > 0 && screenH > 0) {
            composeScreenBitmap();
        }
        invalidate();
    }

    /** Switches to {@code wallpapers/<pkg>.jpg} if present, or to the clean dark Prism gradient. */
    public void setFocusedPackage(@Nullable String pkg) {
        if (!enabled) return;
        String key = pkg == null ? "" : pkg;
        if (key.equals(focusedPkg)) return;
        focusedPkg = key;

        if (key.isEmpty() || wallpapersDir == null) {
            applyArt(null);
            return;
        }
        Bitmap cached = artCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            applyArt(cached);
            return;
        }
        final File match = findBackdropFile(wallpapersDir, key);
        if (match == null) {
            applyArt(null);
            return;
        }
        final String requested = key;
        final int targetW = screenW > 0 ? screenW : 1280;
        final int targetH = screenH > 0 ? screenH : 720;
        loader.execute(() -> {
            Bitmap decoded = decodeFullRes(match, targetW, targetH);
            if (decoded == null) return;
            post(() -> {
                if (!enabled) return;
                artCache.put(requested, decoded);
                if (requested.equals(focusedPkg)) {
                    applyArt(decoded);
                }
            });
        });
    }

    /** Exact 1:1 native screen bitmap for LiquidGlassLens optical refraction. */
    @Nullable
    public Bitmap refractionBitmap() {
        return enabled ? screenBitmap : null;
    }

    /** Monotonic version incremented only when {@link #refractionBitmap()} changes. */
    public int version() {
        return version;
    }

    public void start() {
        // Static backdrop: nothing to animate.
    }

    public void stop() {
        // Static backdrop: nothing to stop.
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        screenW = w;
        screenH = h;
        dst.set(0, 0, w, h);
        vignettePaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[] {0x78000000, 0x0A000000, 0x10000000, 0x9C000000},
                new float[] {0f, 0.22f, 0.72f, 1f},
                Shader.TileMode.CLAMP));
        if (enabled) composeScreenBitmap();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!enabled || screenBitmap == null || screenBitmap.isRecycled()) return;
        canvas.drawBitmap(screenBitmap, null, dst, drawPaint);
    }

    private void applyArt(@Nullable Bitmap next) {
        if (next == currentArt && screenBitmap != null) return;
        currentArt = next;
        if (screenW > 0 && screenH > 0) {
            composeScreenBitmap();
        }
    }

    private void composeScreenBitmap() {
        if (screenW <= 0 || screenH <= 0) return;
        if (screenBitmap == null || screenBitmap.getWidth() != screenW || screenBitmap.getHeight() != screenH) {
            if (screenBitmap != null) screenBitmap.recycle();
            screenBitmap = Bitmap.createBitmap(screenW, screenH, Bitmap.Config.ARGB_8888);
            screenCanvas = new Canvas(screenBitmap);
        }
        Canvas c = screenCanvas;
        if (c == null) return;

        if (currentArt != null && !currentArt.isRecycled()) {
            float bw = currentArt.getWidth();
            float bh = currentArt.getHeight();
            float scale = Math.max(screenW / bw, screenH / bh);
            float dx = (screenW - bw * scale) * 0.5f;
            float dy = (screenH - bh * scale) * 0.5f;
            coverMatrix.reset();
            coverMatrix.postScale(scale, scale);
            coverMatrix.postTranslate(dx, dy);
            c.drawBitmap(currentArt, coverMatrix, drawPaint);
            c.drawRect(0f, 0f, screenW, screenH, vignettePaint);
        } else {
            drawStaticPrism(c, screenW, screenH);
        }

        version++;
        invalidate();
        if (onBackdropUpdated != null) onBackdropUpdated.run();
    }

    private void drawStaticPrism(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[] {0xFF040711, 0xFF070C1C, 0xFF0A0D1E, 0xFF04060D},
                new float[] {0f, 0.35f, 0.72f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0f, 0f, w, h, p);

        Paint orb = new Paint(Paint.ANTI_ALIAS_FLAG);
        orb.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        drawOrb(c, orb, w * 0.26f, h * 0.36f, w * 0.44f, 0x4E00D4FF, 0x160088CC);
        drawOrb(c, orb, w * 0.72f, h * 0.42f, w * 0.48f, 0x527C3AED, 0x184C1D95);
        drawOrb(c, orb, w * 0.80f, h * 0.74f, w * 0.38f, 0x3EEC4899, 0x129D174D);
        drawOrb(c, orb, w * 0.46f, h * 0.82f, w * 0.46f, 0x4C2563EB, 0x161E3A8A);
        c.drawRect(0f, 0f, w, h, vignettePaint);
    }

    private static void drawOrb(Canvas c, Paint orb, float cx, float cy, float radius, int c0, int c1) {
        orb.setShader(new RadialGradient(
                cx, cy, radius,
                new int[] {c0, c1, 0x00000000},
                new float[] {0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, orb);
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
    private static Bitmap decodeFullRes(File file, int maxW, int maxH) {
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
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void releaseBuffers() {
        screenCanvas = null;
        if (screenBitmap != null) {
            screenBitmap.recycle();
            screenBitmap = null;
        }
        artCache.clear();
        currentArt = null;
    }
}
