package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/** Draws the tvOS style band (or physical SDF Liquid Glass capsule) behind the dock row and adds a gap below it. */
public class DockDecoration extends RecyclerView.ItemDecoration {

    private final int dockSize;
    private final float density;
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int[] parentLoc = new int[2];
    private final int[] backdropLoc = new int[2];

    /** Extra band below the tiles for their names (always_show_names), in px. */
    private final float namesRoom;
    /** Light glass like the top bar's pills (config.xml dock_glass): a white tint that fades downwards. */
    private final boolean lightGlass;
    /** Physical SDF Liquid Glass capsule with bezel refraction and RGB dispersion (dock_liquid_glass). */
    private final boolean liquidGlass;
    /** PrismUI V2: pure GPU concentric Liquid Glass dock (zero CPU pixel loop, 60 fps over live video). */
    private final boolean prismV2;
    private final Paint v2Shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint v2Sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shadowRect = new RectF();
    /** Padding all round the tiles equal to the gap between them (config.xml dock_even_padding). */
    private final boolean evenPadding;
    /** The band's top and bottom the glass gradient was made for; it is remade when they move. */
    private float shaderTop = Float.NaN, shaderBottom = Float.NaN;
    /** Draw the band and its edge (config.xml dock_band); false leaves the tiles floating on the wallpaper. */
    private final boolean bandVisible;
    /** single_row: the tiles after the dock share its row, so they take the same offsets to stay level with it. */
    private final boolean singleRow;
    /** dock_band_all: in a single row, the band runs behind every app instead of the dock apps only. */
    private final boolean bandAll;
    @Nullable
    private final PrismBackdropView backdrop;
    @Nullable
    private final LiquidGlassLens liquidLens;

    DockDecoration(int dockSize, float density, boolean translucent, boolean names, int opacity, boolean lightGlass,
                   boolean evenPadding, boolean bandVisible, boolean singleRow, boolean bandAll) {
        this(dockSize, density, translucent, names, opacity, lightGlass, false, false, evenPadding, bandVisible, singleRow, bandAll, null);
    }

    DockDecoration(int dockSize, float density, boolean translucent, boolean names, int opacity, boolean lightGlass,
                   boolean liquidGlass, boolean prismV2, boolean evenPadding, boolean bandVisible, boolean singleRow, boolean bandAll,
                   @Nullable PrismBackdropView backdrop) {
        this.dockSize = dockSize;
        this.singleRow = singleRow;
        this.bandAll = singleRow && bandAll;
        this.density = density;
        this.namesRoom = names ? 22 * density : 0;
        this.lightGlass = lightGlass;
        this.liquidGlass = liquidGlass;
        this.prismV2 = prismV2;
        this.evenPadding = evenPadding;
        this.bandVisible = bandVisible;
        this.backdrop = backdrop;
        // V2 uses pure GPU Liquid Glass for 60 fps over live video; V1 uses CPU SDF lens when prismV2 is off.
        this.liquidLens = (liquidGlass && !prismV2) ? new LiquidGlassLens(12f, 14f, 0.28f, density) : null;
        band.setColor(translucent ? 0x8C121014 : (Math.round(opacity * 2.55f) << 24) | 0x141416);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, density * 0.95f));
        edge.setColor(lightGlass ? 0x38FFFFFF : translucent ? 0x26FFFFFF : 0x1FFFFFFF);
        v2Shadow.setColor(0x52000000);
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
            outRect.top = (int) ((prismV2 ? 8 : 6) * density);
            outRect.bottom = (int) ((prismV2 ? 14 : liquidGlass ? 16 : 12) * density);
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
        float pad = (prismV2 ? 10f : liquidGlass ? 7.5f : 14f) * density;
        float sidePad = (prismV2 ? 10f : liquidGlass ? 9.5f : 22f) * density;
        float side = Math.max(0f, Math.min(sidePad, Math.min(rect.left, parent.getWidth() - rect.right) - density));
        float radius = AppAdapter.cornerRadius(cardWidth, density, prismV2);
        if (prismV2) {
            // Exact concentric tvOS 26 dock geometry: uniform padding on all 4 sides, R_dock = R_tile + pad
            float uniformPad = Math.min(pad, side);
            rect.inset(-uniformPad, -uniformPad);
            radius = radiusPx(radius, uniformPad);
        } else if (evenPadding) {
            int inner = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            float room = (singleRow ? rect.top : Math.min(rect.top, Math.min(rect.left, parent.getWidth() - rect.right))) - density;
            float even = evenPaddingPx(inner, dockSize, cardWidth, room);
            rect.inset(-even, -even);
            radius = radiusPx(radius, even);
        } else if (liquidGlass) {
            // Slim, tight concentric Apple TV Liquid Glass capsule
            rect.inset(singleRow ? -sidePad : -side, -pad);
            radius = radiusPx(radius, pad + density);
        } else {
            rect.inset(singleRow ? -sidePad : -side, -pad);
            radius = 26 * density;
        }
        if (singleRow) {
            rect.left = Math.max(rect.left, density);
            rect.right = Math.min(rect.right, parent.getWidth() - density);
        }
        rect.bottom += namesRoom;
        if (prismV2) {
            if (rect.top != shaderTop || rect.bottom != shaderBottom) {
                band.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x701B1F2A, 0x850E1118, Shader.TileMode.CLAMP));
                v2Sheen.setShader(new LinearGradient(0, rect.top, 0, rect.top + rect.height() * 0.36f,
                        0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                edge.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                        0x56FFFFFF, 0x1BFFFFFF, Shader.TileMode.CLAMP));
                shaderTop = rect.top;
                shaderBottom = rect.bottom;
            }
            shadowRect.set(rect.left, rect.top + 3f * density, rect.right, rect.bottom + 5f * density);
            c.drawRoundRect(shadowRect, radius, radius, v2Shadow);
            c.drawRoundRect(rect, radius, radius, band);
            c.drawRoundRect(rect, radius, radius, v2Sheen);
            c.drawRoundRect(rect, radius, radius, edge);
            return;
        }
        if (liquidGlass && liquidLens != null) {
            float screenLeft = rect.left;
            float screenTop = rect.top;
            int screenW = parent.getWidth();
            int screenH = parent.getHeight();
            if (backdrop != null && backdrop.getWidth() > 0 && backdrop.getHeight() > 0) {
                parent.getLocationInWindow(parentLoc);
                backdrop.getLocationInWindow(backdropLoc);
                screenLeft = (parentLoc[0] - backdropLoc[0]) + rect.left;
                screenTop = (parentLoc[1] - backdropLoc[1]) + rect.top;
                screenW = backdrop.getWidth();
                screenH = backdrop.getHeight();
            }
            liquidLens.draw(c, rect, radius, screenLeft, screenTop, screenW, screenH,
                    backdrop != null ? backdrop.refractionBitmap() : null,
                    backdrop != null ? backdrop.version() : 0, density, false);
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
}
