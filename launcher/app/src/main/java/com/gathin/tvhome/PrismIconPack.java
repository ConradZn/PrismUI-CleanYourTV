package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.io.File;

/**
 * Icon pipeline for PrismUI V2 (tvOS 27 style):
 *
 * <p>Streaming services (Netflix, Prime Video, YouTube, Disney+, Apple TV+, Max, Play Store, etc.)
 * keep their original native Android TV banners. Custom 5:3 cards are used ONLY for system/utility
 * apps (Live TV, Media Center, Settings) or as a clean fallback when an app ships no banner.</p>
 */
final class PrismIconPack {

    private static final int CARD_W = 300;
    private static final int CARD_H = 180;

    private PrismIconPack() { }

    /** True for TV system utilities (Live TV, Media Center, Settings) that receive clean custom 5:3 cards. */
    static boolean isUtilityApp(Context ctx, String pkg) {
        if (pkg == null) return false;
        return pkg.equals(ctx.getPackageName())
                || pkg.contains("tcl.tv")
                || pkg.contains("livetv")
                || pkg.contains("tvcenter")
                || pkg.contains("mediaCenter")
                || pkg.contains("mediacenter")
                || pkg.contains("settings");
    }

    /** Loads a user-supplied custom 5:3 card from {@code <themeDir>/icons/<pkg>.(webp|png|jpg)}, or null. */
    static Drawable loadCustomIcon(Context ctx, File themeDir, String pkg) {
        if (themeDir == null || pkg == null || pkg.isEmpty()) return null;
        File dir = new File(themeDir, "icons");
        if (!dir.isDirectory()) return null;
        for (String ext : new String[]{".webp", ".png", ".jpg"}) {
            File f = new File(dir, pkg + ext);
            if (!f.isFile() || f.length() == 0) continue;
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                if (bmp != null) return new BitmapDrawable(ctx.getResources(), bmp);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /** Clean built-in vector card for generic TV system utilities (zero third-party trademarks). */
    static Drawable builtInSystemCard(Context ctx, String pkg) {
        if (pkg == null) return null;
        if (pkg.contains("tcl.tv") || pkg.contains("livetv") || pkg.contains("tvcenter")) {
            return drawVectorCard(ctx, 0xFF1D4ED8, 0xFF0F2557, "tv");
        }
        if (pkg.contains("mediaCenter") || pkg.contains("mediacenter")) {
            return drawVectorCard(ctx, 0xFFFF5E5B, 0xFFD92B4B, "media");
        }
        if (pkg.equals(ctx.getPackageName()) || pkg.contains("settings")) {
            return drawVectorCard(ctx, 0xFFA1A7B3, 0xFF6B7280, "settings");
        }
        return null;
    }

    /** Auto-stylizes an icon-only app into a crisp 5:3 satin gradient card when it ships no banner. */
    static Drawable stylizeIcon(Context ctx, Drawable rawIcon, int[] plateColors) {
        Bitmap bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        int top = plateColors != null && plateColors.length >= 2 ? plateColors[0] : 0xFF282D38;
        int bot = plateColors != null && plateColors.length >= 2 ? plateColors[1] : 0xFF151820;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, CARD_H, top, bot, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, CARD_W, CARD_H, p);

        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new LinearGradient(0, 0, 0, CARD_H * 0.45f, 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, CARD_W, CARD_H * 0.45f, sheen);

        if (rawIcon != null) {
            Drawable d = rawIcon.getConstantState() != null ? rawIcon.getConstantState().newDrawable().mutate() : rawIcon;
            int side = Math.round(CARD_H * 0.62f);
            int l = (CARD_W - side) / 2;
            int t = (CARD_H - side) / 2;
            d.setBounds(l, t, l + side, t + side);
            d.draw(c);
        }
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    private static Drawable drawVectorCard(Context ctx, int topColor, int bottomColor, String glyph) {
        Bitmap bmp = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, CARD_W * 0.3f, CARD_H, topColor, bottomColor, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, CARD_W, CARD_H, bg);

        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new LinearGradient(0, 0, 0, CARD_H * 0.48f, 0x28FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, CARD_W, CARD_H * 0.48f, sheen);

        Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        icon.setColor(Color.WHITE);
        float cx = CARD_W / 2f, cy = CARD_H / 2f;

        if ("tv".equals(glyph)) {
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeWidth(8f);
            icon.setStrokeCap(Paint.Cap.ROUND);
            icon.setStrokeJoin(Paint.Join.ROUND);
            c.drawRoundRect(new RectF(cx - 48, cy - 34, cx + 48, cy + 26), 12f, 12f, icon);
            c.drawLine(cx - 22, cy + 40, cx + 22, cy + 40, icon);
            icon.setStyle(Paint.Style.FILL);
            Path tri = new Path();
            tri.moveTo(cx - 10, cy - 18);
            tri.lineTo(cx - 10, cy + 10);
            tri.lineTo(cx + 16, cy - 4);
            tri.close();
            c.drawPath(tri, icon);
        } else if ("media".equals(glyph)) {
            icon.setStyle(Paint.Style.FILL);
            Path play = new Path();
            play.moveTo(cx - 22, cy - 34);
            play.lineTo(cx - 22, cy + 34);
            play.lineTo(cx + 34, cy);
            play.close();
            c.drawPath(play, icon);
        } else if ("settings".equals(glyph)) {
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeWidth(11f);
            c.drawCircle(cx, cy, 24f, icon);
            icon.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                c.drawLine(
                        (float) (cx + Math.cos(a) * 32), (float) (cy + Math.sin(a) * 32),
                        (float) (cx + Math.cos(a) * 44), (float) (cy + Math.sin(a) * 44), icon);
            }
        }
        return new BitmapDrawable(ctx.getResources(), bmp);
    }
}
