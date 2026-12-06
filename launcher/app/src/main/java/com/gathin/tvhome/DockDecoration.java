package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/** Draws the tvOS style band (or tvOS 26 Liquid Glass capsule) behind the dock row and adds a gap below it. */
public class DockDecoration extends RecyclerView.ItemDecoration {

    private final int dockSize;
    private final float density;
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint refractPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint topLip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bottomLip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Matrix shaderMatrix = new Matrix();

    /** Extra band below the tiles for their names (always_show_names), in px. */
    private final float namesRoom;
    /** Light glass like the top bar's pills (config.xml dock_glass): a white tint that fades downwards. */
    private final boolean lightGlass;
    /** Clear dark tvOS 26 Liquid Glass capsule with optical backdrop refraction (dock_liquid_glass). */
    private final boolean liquidGlass;
    /** Padding all round the tiles equal to the gap between them (config.xml dock_even_padding). */
    private final boolean evenPadding;
    /** The band's bounds the glass shaders were made for; they are remade when bounds move. */
    private float shaderLeft = Float.NaN, shaderRight = Float.NaN, shaderTop = Float.NaN, shaderBottom = Float.NaN;
    /** Draw the band and its edge (config.xml dock_band); false leaves the tiles floating on the wallpaper. */
    private final boolean bandVisible;
    /** single_row: the tiles after the dock share its row, so they take the same offsets to stay level with it. */
    private final boolean singleRow;
    /** dock_band_all: in a single row, the band runs behind every app instead of the dock apps only. */
    private final boolean bandAll;
    /** Optional backdrop source for real-time Liquid Glass optical refraction inside the dock capsule. */
    @Nullable
    private final PrismBackdropView backdrop;
    @Nullable
    private Bitmap lastRefractBitmap;
    @Nullable
    private BitmapShader refractShader;

    DockDecoration(int dockSize, float density, boolean translucent, boolean names, int opacity, boolean lightGlass,
                   boolean evenPadding, boolean bandVisible, boolean singleRow, boolean bandAll) {
        this(dockSize, density, translucent, names, opacity, lightGlass, false, evenPadding, bandVisible, singleRow, bandAll, null);
    }

    DockDecoration(int dockSize, float density, boolean translucent, boolean names, int opacity, boolean lightGlass,
                   boolean liquidGlass, boolean evenPadding, boolean bandVisible, boolean singleRow, boolean bandAll,
                   @Nullable PrismBackdropView backdrop) {
        this.dockSize = dockSize;
        this.singleRow = singleRow;
        this.bandAll = singleRow && bandAll;
        this.density = density;
        this.namesRoom = names ? 22 * density : 0;
        this.lightGlass = lightGlass;
        this.liquidGlass = liquidGlass;
        this.evenPadding = evenPadding;
        this.bandVisible = bandVisible;
        this.backdrop = backdrop;
        band.setColor(translucent ? 0x8C121014 : (Math.round(opacity * 2.55f) << 24) | 0x141416);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(liquidGlass ? 1.15f * density : density);
        edge.setColor(lightGlass ? 0x38FFFFFF : translucent ? 0x26FFFFFF : 0x1FFFFFFF);
        shadow.setStyle(Paint.Style.STROKE);
    }

    /** Concentric corners: the band's radius is the tiles' radius plus the band's padding around them. */
    static float radiusPx(float tileRadiusPx, float paddingPx) {
        return tileRadiusPx + paddingPx;
    }

    /**
     * The band's padding on every side for dock_even_padding: the gap between two dock tiles (a cell minus its tile, as
     * AppAdapter.tileWidthPx lays them out), capped by the room the grid leaves at its edges.
     */
    static float evenPaddingPx(int innerWidthPx, int columns, int tileWidthPx, float roomPx) {
        float gap = columns > 0 ? innerWidthPx / (float) columns - tileWidthPx : 0f;
        return Math.max(0f, Math.min(gap, roomPx));
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
        int pos = parent.getChildAdapterPosition(view);
        if (pos >= 0 && (singleRow || pos < dockSize)) {
            outRect.top = (int) (6 * density);
            outRect.bottom = (int) (liquidGlass ? 22 * density : 12 * density);
        }
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (!bandVisible) return;
        boolean any = false;
        int cardWidth = 0;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int pos = parent.getChildAdapterPosition(child);
            if (pos < 0 || (!bandAll && pos >= dockSize)) continue;
            RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            View card = vh instanceof AppAdapter.Holder ? ((AppAdapter.Holder) vh).card : child.findViewById(R.id.card);
            if (card == null) continue;
            float l = child.getLeft() + card.getLeft();
            float t = child.getTop() + card.getTop() + child.getTranslationY();
            float r = l + card.getWidth();
            float b = t + card.getHeight();
            cardWidth = card.getWidth();
            if (!any) {
                rect.set(l, t, r, b);
                any = true;
            } else {
                rect.union(l, t, r, b);
            }
        }
        if (!any) return;
        float pad = 14 * density;
        float sidePad = 22 * density;
        float side = Math.max(0f, Math.min(sidePad, Math.min(rect.left, parent.getWidth() - rect.right) - density));
        float radius = AppAdapter.cornerRadius(cardWidth, density);
        if (evenPadding) {
            int inner = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            float room = (singleRow ? rect.top : Math.min(rect.top, Math.min(rect.left, parent.getWidth() - rect.right))) - density;
            float even = evenPaddingPx(inner, dockSize, cardWidth, room);
            rect.inset(-even, -even);
            radius = radiusPx(radius, even);
        } else {
            rect.inset(singleRow ? -sidePad : -side, -pad);
            radius = 26 * density;
        }
        if (singleRow) {
            rect.left = Math.max(rect.left, density);
            rect.right = Math.min(rect.right, parent.getWidth() - density);
        }
        rect.bottom += namesRoom;
        if (liquidGlass) {
            drawLiquidGlass(c, parent, radius);
            return;
        }
        if (lightGlass && (rect.top != shaderTop || rect.bottom != shaderBottom)) {
            band.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, 0x24FFFFFF, 0x0DFFFFFF,
                    Shader.TileMode.CLAMP));
            shaderTop = rect.top;
            shaderBottom = rect.bottom;
        }
        c.drawRoundRect(rect, radius, radius, band);
        c.drawRoundRect(rect, radius, radius, edge);
    }

    /**
     * Authentic tvOS 26 Liquid Glass dock: clear dark optical crystal with magnified background refraction,
     * subtle top/bottom edge specular kiss, and a razor-sharp 1.15dp specular glass rim (no milky cloudiness).
     */
    private void drawLiquidGlass(Canvas c, RecyclerView parent, float radius) {
        if (rect.left != shaderLeft || rect.right != shaderRight || rect.top != shaderTop || rect.bottom != shaderBottom) {
            // Clear dark optical crystal tint (never milky white)
            band.setShader(new LinearGradient(
                    0, rect.top, 0, rect.bottom,
                    new int[] {0x48080A10, 0x2C0D111A, 0x36090C12, 0x5206080E},
                    new float[] {0f, 0.35f, 0.72f, 1f},
                    Shader.TileMode.CLAMP));
            // Whisper-thin top specular lip (just the curved upper edge catching overhead light)
            topLip.setShader(new LinearGradient(
                    0, rect.top, 0, rect.top + 8f * density,
                    new int[] {0x2EFFFFFF, 0x08FFFFFF, 0x00FFFFFF},
                    new float[] {0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            // Subtle bottom internal reflection kiss
            bottomLip.setShader(new LinearGradient(
                    0, rect.bottom - 6f * density, 0, rect.bottom,
                    new int[] {0x00FFFFFF, 0x18FFFFFF},
                    new float[] {0f, 1f},
                    Shader.TileMode.CLAMP));
            // Crisp razor-thin Liquid Glass rim: bright top specular edge, clear sides, soft bottom gleam
            edge.setShader(new LinearGradient(
                    0, rect.top, 0, rect.bottom,
                    new int[] {0x88FFFFFF, 0x30FFFFFF, 0x22FFFFFF, 0x42FFFFFF},
                    new float[] {0f, 0.28f, 0.72f, 1f},
                    Shader.TileMode.CLAMP));
            shaderLeft = rect.left;
            shaderRight = rect.right;
            shaderTop = rect.top;
            shaderBottom = rect.bottom;
        }

        // 1. Soft dark contact shadow lifting the glass capsule above the peeking row below
        float shadowSpan = 7f * density;
        int rings = 5;
        float step = shadowSpan / rings;
        shadow.setStrokeWidth(step + 0.5f);
        for (int i = 0; i < rings; i++) {
            float o = step * (i + 0.5f);
            float t = 1f - (float) i / rings;
            shadow.setColor(Math.round(0x4E * t * t) << 24);
            c.drawRoundRect(rect.left - o, rect.top - o * 0.3f + 3f * density,
                    rect.right + o, rect.bottom + o + 3f * density, radius + o, radius + o, shadow);
        }

        // 2. Real optical refraction: map the pre-blurred backdrop into the dock with subtle lens magnification
        Bitmap ref = backdrop != null ? backdrop.refractionBitmap() : null;
        if (ref != null && !ref.isRecycled() && backdrop.getWidth() > 0 && backdrop.getHeight() > 0) {
            if (ref != lastRefractBitmap || refractShader == null) {
                refractShader = new BitmapShader(ref, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                refractPaint.setShader(refractShader);
                lastRefractBitmap = ref;
            }
            float sx = backdrop.getWidth() / (float) ref.getWidth();
            float sy = backdrop.getHeight() / (float) ref.getHeight();
            float cx = rect.centerX();
            float cy = rect.centerY();
            // Position relative to the full screen backdrop, then apply subtle Liquid Glass lens magnification
            shaderMatrix.reset();
            shaderMatrix.postScale(sx, sy);
            shaderMatrix.postTranslate(-parent.getLeft(), -parent.getTop());
            shaderMatrix.postScale(1.045f, 1.14f, cx, cy);
            refractShader.setLocalMatrix(shaderMatrix);
            c.drawRoundRect(rect, radius, radius, refractPaint);
        }

        // 3. Clear dark crystal glass tint over the refracted layer
        c.drawRoundRect(rect, radius, radius, band);

        // 4. Crisp top & bottom curved glass edge highlights (GPU-accelerated clipRect)
        c.save();
        c.clipRect(rect.left, rect.top, rect.right, rect.top + 8f * density);
        c.drawRoundRect(rect, radius, radius, topLip);
        c.restore();

        c.save();
        c.clipRect(rect.left, rect.bottom - 6f * density, rect.right, rect.bottom);
        c.drawRoundRect(rect, radius, radius, bottomLip);
        c.restore();

        // 5. Razor-sharp Liquid Glass rim
        c.drawRoundRect(rect, radius, radius, edge);
    }
}
