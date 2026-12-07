package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-service hardware-accelerated trailer & TMDB hero engine for PrismUI V2 (tvOS 27 style).
 *
 * <p>Supports every installed streaming service on the TV (Netflix, Prime Video, Disney+, Apple TV+,
 * Max/HBO, SkyShowtime/Paramount+, and YouTube/Trending Movies). Pre-warms each installed service's
 * 1280px backdrop, transparent title logo, and muted 720p H.264 trailer into its own cache folder
 * ({@code cache/prism_tmdb/<service>/}) and switches smoothly with a 280 ms focus-settle debounce so
 * D-pad navigation stays locked at 60 fps.</p>
 *
 * <p>Also captures a lightweight 320x180 live video snapshot while idle so {@link LiquidGlassLens}
 * refracts the real playing video asynchronously through the curved dock and top-right glass pills.</p>
 */
public final class NetflixTrailerView extends FrameLayout implements TextureView.SurfaceTextureListener {

    private static final String TAG = "TvHome.Trailer";
    private static final long REFRESH_MS = 12L * 60L * 60L * 1000L;
    private static final long MAX_TRAILER_BYTES = 18L * 1024L * 1024L;
    private static final long SWITCH_DEBOUNCE_MS = 280L;
    private static final long GLASS_TICK_MS = 450L;
    private static final long NAV_QUIET_MS = 520L;
    /** Subtle overscan eliminates baked-in 1.66:1 / 4:3 side black bars and corner YouTube watermarks. */
    private static final float VIDEO_OVERSCAN = 1.11f;
    private static final String IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)";
    private static final String ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";

    static final class ServiceSpec {
        final String id;
        final String label;
        final String endpoint;
        final boolean isTv;
        final int monthsBack;

        ServiceSpec(String id, String label, String endpoint, boolean isTv, int monthsBack) {
            this.id = id;
            this.label = label;
            this.endpoint = endpoint;
            this.isTv = isTv;
            this.monthsBack = monthsBack;
        }
    }

    private static final ServiceSpec SVC_NETFLIX = new ServiceSpec(
            "netflix", "NETFLIX", "discover/tv?with_networks=213&sort_by=popularity.desc&vote_count.gte=15", true, 18);
    private static final ServiceSpec SVC_PRIME = new ServiceSpec(
            "prime", "PRIME VIDEO", "discover/tv?with_networks=1024&sort_by=popularity.desc&vote_count.gte=10", true, 24);
    private static final ServiceSpec SVC_DISNEY = new ServiceSpec(
            "disney", "DISNEY+", "discover/tv?with_networks=2739&sort_by=popularity.desc&vote_count.gte=10", true, 24);
    private static final ServiceSpec SVC_APPLETV = new ServiceSpec(
            "appletv", "APPLE TV+", "discover/tv?with_networks=2552&sort_by=popularity.desc&vote_count.gte=10", true, 24);
    private static final ServiceSpec SVC_MAX = new ServiceSpec(
            "max", "MAX", "discover/tv?with_networks=49|3186&sort_by=popularity.desc&vote_count.gte=10", true, 24);
    private static final ServiceSpec SVC_SKY = new ServiceSpec(
            "skyshowtime", "SKYSHOWTIME", "discover/tv?with_networks=4330&sort_by=popularity.desc&vote_count.gte=10", true, 24);
    private static final ServiceSpec SVC_YOUTUBE = new ServiceSpec(
            "youtube", "YOUTUBE \u00B7 TRAILERS", "trending/movie/week", false, 0);

    @Nullable
    static ServiceSpec serviceForPackage(@Nullable String pkg) {
        if (pkg == null) return null;
        switch (pkg) {
            case "com.netflix.ninja":
                return SVC_NETFLIX;
            case "com.amazon.amazonvideo.livingroom":
            case "com.amazon.avod.thirdpartyclient":
                return SVC_PRIME;
            case "com.disney.disneyplus":
                return SVC_DISNEY;
            case "com.apple.atve.androidtv.appletv":
            case "com.apple.atve.sony.appletv":
                return SVC_APPLETV;
            case "com.wbd.stream":
            case "com.hbo.hbonow":
            case "com.hbomax":
            case "com.hbo.android.app":
                return SVC_MAX;
            case "com.skyshowtime.skyshowtime.google":
            case "com.cbs.ott":
                return SVC_SKY;
            case "com.google.android.youtube.tv":
            case "com.teamsmart.videomanager.tv":
            case "com.liskovsoft.smarttubetv.beta":
                return SVC_YOUTUBE;
            default:
                return null;
        }
    }

    private final ImageView backdropView;
    private final TextureView videoView;
    private final ImageView logoView;
    private final TextView titleView;
    private final TextView metaView;
    private final LinearLayout titleBox;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> inFlight = Collections.synchronizedSet(new HashSet<>());
    private final Map<String, Integer> offsets = new HashMap<>();

    private boolean enabled;
    private boolean active;
    private boolean closed;
    private String apiKey = "";
    private File cacheRoot;
    private File themeDir;
    private ServiceSpec currentService = SVC_NETFLIX;

    private SurfaceTexture surfaceTexture;
    private Surface videoSurface;
    private MediaPlayer player;
    private int videoW, videoH;
    private String playingPath;
    private boolean videoRendering;

    /** Shared lightweight 320x180 snapshot of the active backdrop / playing video for live Liquid Glass. */
    private final Bitmap glassBuf = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
    private final Canvas glassCanvas = new Canvas(glassBuf);
    private volatile int glassVersion = 1;
    private volatile long lastNavMs = 0L;
    @Nullable
    private Runnable onGlassFrame;
    @Nullable
    private Runnable pendingServiceSwitch;

    private final Runnable glassSampler = new Runnable() {
        @Override
        public void run() {
            if (!active || closed || !enabled) return;
            long now = SystemClock.uptimeMillis();
            if (videoRendering && surfaceTexture != null && (now - lastNavMs) > NAV_QUIET_MS) {
                try {
                    videoView.getBitmap(glassBuf);
                    glassVersion++;
                    if (onGlassFrame != null) onGlassFrame.run();
                } catch (Exception ignored) {
                }
            }
            mainHandler.postDelayed(this, GLASS_TICK_MS);
        }
    };

    public NetflixTrailerView(Context context) {
        this(context, null);
    }

    public NetflixTrailerView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NetflixTrailerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setBackgroundColor(0xFF07090F);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float dp = context.getResources().getDisplayMetrics().density;

        backdropView = new ImageView(context);
        backdropView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(backdropView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        videoView = new TextureView(context);
        videoView.setAlpha(0f);
        videoView.setSurfaceTextureListener(this);
        addView(videoView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle cinematic vignette: protects top-left show title, top-right pill, and bottom dock
        View scrim = new View(context);
        GradientDrawable grad = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x42000000, 0x00000000, 0x0C000000, 0x96000000});
        scrim.setBackground(grad);
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top-left show logo / title (tvOS 27 style — no clock or date here)
        titleBox = new LinearLayout(context);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LayoutParams boxLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        boxLp.topMargin = Math.round(28 * dp);
        boxLp.setMarginStart(Math.round(44 * dp));
        addView(titleBox, boxLp);

        logoView = new ImageView(context);
        logoView.setScaleType(ImageView.ScaleType.FIT_START);
        logoView.setAdjustViewBounds(true);
        logoView.setMaxHeight(Math.round(58 * dp));
        logoView.setMaxWidth(Math.round(290 * dp));
        logoView.setVisibility(GONE);
        titleBox.addView(logoView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        titleView = new TextView(context);
        titleView.setTextColor(0xF5FFFFFF);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        titleView.setTypeface(Typeface.create("sans-serif", Typeface.BOLD_ITALIC));
        titleView.setShadowLayer(12 * dp, 0, 2 * dp, 0xCC000000);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setMaxWidth(Math.round(460 * dp));
        titleView.setIncludeFontPadding(false);
        titleView.setVisibility(GONE);
        titleBox.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        metaView = new TextView(context);
        metaView.setTextColor(0xB8FFFFFF);
        metaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        metaView.setLetterSpacing(0.14f);
        metaView.setAllCaps(true);
        metaView.setShadowLayer(6 * dp, 0, dp, 0xCC000000);
        metaView.setSingleLine(true);
        metaView.setVisibility(GONE);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Math.round(6 * dp);
        titleBox.addView(metaView, metaLp);
    }

    void setOnGlassFrameUpdated(@Nullable Runnable listener) {
        this.onGlassFrame = listener;
    }

    @Nullable
    Bitmap refractionBitmap() {
        return enabled ? glassBuf : null;
    }

    int refractionVersion() {
        return glassVersion;
    }

    /** Called on D-pad movement to pause live video glass snapshots briefly so navigation stays 60 fps. */
    void noteUserNavigation() {
        lastNavMs = SystemClock.uptimeMillis();
    }

    void configure(boolean enabled, String apiKey, String region, File themeDir) {
        this.enabled = enabled;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.themeDir = themeDir;
        this.cacheRoot = new File(getContext().getCacheDir(), "prism_tmdb");
        if (!cacheRoot.exists()) cacheRoot.mkdirs();
        setVisibility(enabled ? VISIBLE : GONE);
        if (!enabled) return;

        displayCachedService(currentService);
        if (!this.apiKey.isEmpty()) {
            ensureServiceCached(currentService, false);
        }
    }

    /** Pre-fetches trailers in the background for every streaming service actually installed on this TV. */
    void prewarmInstalledServices(List<String> packages) {
        if (!enabled || apiKey.isEmpty() || packages == null) return;
        Set<ServiceSpec> installed = new LinkedHashSet<>();
        for (String pkg : packages) {
            ServiceSpec spec = serviceForPackage(pkg);
            if (spec != null) installed.add(spec);
        }
        for (ServiceSpec spec : installed) {
            ensureServiceCached(spec, false);
        }
    }

    /** Switches the active hero trailer with a 280 ms settle debounce when focus rests on a streaming service. */
    void setFocusedPackage(@Nullable String pkg) {
        if (!enabled || closed) return;
        noteUserNavigation();
        ServiceSpec spec = serviceForPackage(pkg);
        if (spec == null || spec == currentService) return;
        if (pendingServiceSwitch != null) mainHandler.removeCallbacks(pendingServiceSwitch);
        pendingServiceSwitch = () -> switchToService(spec);
        mainHandler.postDelayed(pendingServiceSwitch, SWITCH_DEBOUNCE_MS);
    }

    private void switchToService(ServiceSpec spec) {
        if (closed || !enabled || spec == currentService) return;
        currentService = spec;
        Log.i(TAG, "Switching hero trailer to service: " + spec.id);
        videoRendering = false;
        videoView.animate().cancel();
        videoView.setAlpha(0f);
        releasePlayer();
        displayCachedService(spec);
        File mp4 = serviceTrailerFile(spec);
        if (active && mp4.isFile() && mp4.length() > 128 * 1024) {
            startPlayback(mp4.getAbsolutePath());
        }
        if (!apiKey.isEmpty()) {
            ensureServiceCached(spec, false);
        }
    }

    void start() {
        if (!enabled || closed) return;
        active = true;
        File localMp4 = activeTrailerFile(currentService);
        if (localMp4 != null && localMp4.isFile() && localMp4.length() > 128 * 1024) {
            startPlayback(localMp4.getAbsolutePath());
        } else if (!apiKey.isEmpty()) {
            ensureServiceCached(currentService, false);
        }
        mainHandler.removeCallbacks(glassSampler);
        mainHandler.postDelayed(glassSampler, GLASS_TICK_MS);
    }

    void stop() {
        active = false;
        videoRendering = false;
        mainHandler.removeCallbacks(glassSampler);
        if (pendingServiceSwitch != null) mainHandler.removeCallbacks(pendingServiceSwitch);
        releasePlayer();
    }

    void close() {
        stop();
        closed = true;
        worker.shutdownNow();
    }

    void releaseForMemoryPressure() {
        releasePlayer();
        videoRendering = false;
        videoView.setAlpha(0f);
    }

    /** Cycles to the next trending show of the currently active streaming service. */
    void nextShow() {
        if (!enabled || apiKey.isEmpty()) return;
        int cur = offsets.containsKey(currentService.id) ? offsets.get(currentService.id) : 0;
        offsets.put(currentService.id, (cur + 1) % 6);
        ensureServiceCached(currentService, true);
    }

    private File serviceDir(ServiceSpec spec) {
        File d = new File(cacheRoot, spec.id);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private File serviceTrailerFile(ServiceSpec spec) {
        return new File(serviceDir(spec), "trailer.mp4");
    }

    private File activeTrailerFile(ServiceSpec spec) {
        if (apiKey.isEmpty() && themeDir != null) {
            File local = new File(themeDir, "trailer.mp4");
            if (local.isFile() && local.length() > 64 * 1024) return local;
        }
        return serviceTrailerFile(spec);
    }

    private void updateGlassFromBackdrop(@Nullable Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        float scale = Math.max(320f / bw, 180f / bh);
        float dx = (320f - bw * scale) * 0.5f;
        float dy = (180f - bh * scale) * 0.5f;
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        glassCanvas.drawBitmap(bmp, m, null);
        glassVersion++;
        if (onGlassFrame != null) onGlassFrame.run();
    }

    private void displayCachedService(ServiceSpec spec) {
        File dir = serviceDir(spec);
        File metaFile = new File(dir, "meta.json");
        File backdropFile = new File(dir, "backdrop.jpg");
        File logoFile = new File(dir, "logo.png");

        String title = "";
        String year = "";
        if (metaFile.isFile()) {
            try {
                JSONObject o = new JSONObject(readFileText(metaFile));
                title = o.optString("title", "");
                year = o.optString("year", "");
            } catch (Exception ignored) {
            }
        }

        Bitmap backdrop = decodeFile(backdropFile);
        if (backdrop == null && themeDir != null) {
            backdrop = decodeFile(new File(themeDir, "wallpaper.jpg"));
        }
        if (backdrop != null) {
            backdropView.setImageBitmap(backdrop);
            updateGlassFromBackdrop(backdrop);
        }

        Bitmap logo = decodeFile(logoFile);
        applyHeroTitle(spec.label, title, year, logo);
    }

    private void applyHeroTitle(String serviceLabel, String title, String year, @Nullable Bitmap logo) {
        if (logo != null) {
            logoView.setImageBitmap(logo);
            logoView.setVisibility(VISIBLE);
            titleView.setVisibility(GONE);
        } else if (title != null && !title.isEmpty()) {
            logoView.setVisibility(GONE);
            titleView.setText(title);
            titleView.setVisibility(VISIBLE);
        } else {
            logoView.setVisibility(GONE);
            titleView.setVisibility(GONE);
        }
        if ((title != null && !title.isEmpty()) || logo != null) {
            metaView.setText(year != null && !year.isEmpty() ? serviceLabel + " \u00B7 " + year : serviceLabel);
            metaView.setVisibility(VISIBLE);
        } else {
            metaView.setVisibility(GONE);
        }
    }

    private void ensureServiceCached(ServiceSpec spec, boolean force) {
        if (closed || apiKey.isEmpty()) return;
        File dir = serviceDir(spec);
        File metaFile = new File(dir, "meta.json");
        File mp4File = new File(dir, "trailer.mp4");
        long age = System.currentTimeMillis() - metaFile.lastModified();
        if (!force && metaFile.isFile() && mp4File.isFile() && mp4File.length() > 128 * 1024 && age < REFRESH_MS) {
            return;
        }
        if (!inFlight.add(spec.id)) return;
        final int offset = offsets.containsKey(spec.id) ? offsets.get(spec.id) : 0;
        worker.execute(() -> {
            try {
                fetchServiceTrailer(spec, offset);
            } catch (Exception e) {
                Log.w(TAG, "Fetch skipped for " + spec.id + ": " + e.getMessage());
            } finally {
                inFlight.remove(spec.id);
            }
        });
    }

    private void fetchServiceTrailer(ServiceSpec spec, int offset) throws Exception {
        String sep = spec.endpoint.contains("?") ? "&" : "?";
        StringBuilder url = new StringBuilder("https://api.themoviedb.org/3/")
                .append(spec.endpoint).append(sep).append("api_key=").append(apiKey).append("&language=en-US");
        if (spec.isTv && spec.monthsBack > 0) {
            url.append("&first_air_date.gte=").append(LocalDate.now().minusMonths(spec.monthsBack));
        }
        JSONObject disc = httpGetJson(url.toString());
        JSONArray results = disc.optJSONArray("results");
        if (results == null || results.length() == 0) return;

        List<JSONObject> pool = new ArrayList<>();
        int scan = Math.min(results.length(), 10);
        for (int i = 0; i < scan; i++) {
            JSONObject s = results.optJSONObject(i);
            if (s != null && !s.optString("backdrop_path", "").isEmpty()) pool.add(s);
        }
        if (pool.isEmpty()) return;

        File dir = serviceDir(spec);
        int daySeed = LocalDate.now().getDayOfYear() + offset;
        for (int attempt = 0; attempt < pool.size(); attempt++) {
            if (closed) return;
            JSONObject item = pool.get((daySeed + attempt) % pool.size());
            int id = item.optInt("id", 0);
            String title = (spec.isTv ? item.optString("name", "") : item.optString("title", "")).trim();
            String date = spec.isTv ? item.optString("first_air_date", "") : item.optString("release_date", "");
            String year = date.length() >= 4 ? date.substring(0, 4) : "";
            String backdropPath = item.optString("backdrop_path", "");

            String ytKey = findYoutubeTrailerKey(id, spec.isTv);
            if (ytKey == null) continue;

            // 1. Download backdrop & transparent logo
            File backdropTmp = new File(dir, "backdrop.jpg.tmp");
            File backdropDest = new File(dir, "backdrop.jpg");
            downloadFile("https://image.tmdb.org/t/p/w1280" + backdropPath, backdropTmp, "PrismUI/2.1", 4L * 1024L * 1024L);
            if (backdropTmp.isFile() && backdropTmp.length() > 4096) backdropTmp.renameTo(backdropDest);

            String logoPath = findLogoPath(id, spec.isTv);
            File logoDest = new File(dir, "logo.png");
            if (logoPath != null) {
                File logoTmp = new File(dir, "logo.png.tmp");
                downloadFile("https://image.tmdb.org/t/p/w500" + logoPath, logoTmp, "PrismUI/2.1", 2L * 1024L * 1024L);
                if (logoTmp.isFile() && logoTmp.length() > 1024) logoTmp.renameTo(logoDest);
            } else {
                logoDest.delete();
            }

            JSONObject meta = new JSONObject();
            meta.put("id", id);
            meta.put("title", title);
            meta.put("year", year);
            meta.put("ytKey", ytKey);
            writeFileText(new File(dir, "meta.json"), meta.toString());

            final Bitmap loadedBackdrop = decodeFile(backdropDest);
            final Bitmap loadedLogo = decodeFile(logoDest);
            post(() -> {
                if (closed || currentService != spec) return;
                if (loadedBackdrop != null) {
                    backdropView.setImageBitmap(loadedBackdrop);
                    if (!videoRendering) updateGlassFromBackdrop(loadedBackdrop);
                }
                applyHeroTitle(spec.label, title, year, loadedLogo);
            });

            // 2. Resolve direct muted 720p H.264 MP4 stream via YouTube InnerTube & cache via clean MP4 boxes
            StreamPick stream = resolveYoutubeH264(ytKey);
            if (stream != null) {
                Log.i(TAG, "[" + spec.id + "] Downloading trailer for " + title + " (" + ytKey + ", " + stream.contentLength + " B)");
                File mp4Tmp = new File(dir, "trailer.mp4.tmp");
                File mp4Dest = new File(dir, "trailer.mp4");
                boolean ok = downloadChunkedMp4(stream.url, mp4Tmp, stream.userAgent, stream.contentLength);
                if (ok && mp4Tmp.isFile() && mp4Tmp.length() > 128 * 1024) {
                    if (mp4Dest.exists()) mp4Dest.delete();
                    mp4Tmp.renameTo(mp4Dest);
                    Log.i(TAG, "[" + spec.id + "] Cached trailer ready: " + mp4Dest.length() + " B");
                    final String path = mp4Dest.getAbsolutePath();
                    post(() -> {
                        if (!closed && active && currentService == spec) {
                            playingPath = null;
                            startPlayback(path);
                        }
                    });
                } else {
                    Log.w(TAG, "[" + spec.id + "] Chunked trailer download failed for " + ytKey);
                    mp4Tmp.delete();
                }
            }
            return;
        }
    }

    private String findYoutubeTrailerKey(int mediaId, boolean isTv) {
        try {
            String kind = isTv ? "tv" : "movie";
            JSONObject vids = httpGetJson("https://api.themoviedb.org/3/" + kind + "/" + mediaId + "/videos?api_key=" + apiKey + "&language=en-US");
            JSONArray arr = vids.optJSONArray("results");
            if (arr == null) return null;
            String fallbackTeaser = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject v = arr.optJSONObject(i);
                if (v == null || !"YouTube".equalsIgnoreCase(v.optString("site"))) continue;
                String type = v.optString("type", "");
                String key = v.optString("key", "").trim();
                if (key.isEmpty()) continue;
                if ("Trailer".equalsIgnoreCase(type)) return key;
                if ("Teaser".equalsIgnoreCase(type) && fallbackTeaser == null) fallbackTeaser = key;
            }
            return fallbackTeaser;
        } catch (Exception e) {
            return null;
        }
    }

    private String findLogoPath(int mediaId, boolean isTv) {
        try {
            String kind = isTv ? "tv" : "movie";
            JSONObject imgs = httpGetJson("https://api.themoviedb.org/3/" + kind + "/" + mediaId + "/images?api_key=" + apiKey + "&include_image_language=en,null");
            JSONArray logos = imgs.optJSONArray("logos");
            if (logos == null || logos.length() == 0) return null;
            for (int i = 0; i < logos.length(); i++) {
                JSONObject l = logos.optJSONObject(i);
                if (l == null) continue;
                String fp = l.optString("file_path", "");
                if (fp.endsWith(".png")) return fp;
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static final class StreamPick {
        final String url;
        final String userAgent;
        final long contentLength;
        StreamPick(String url, String userAgent, long contentLength) {
            this.url = url;
            this.userAgent = userAgent;
            this.contentLength = contentLength;
        }
    }

    private StreamPick resolveYoutubeH264(String videoId) {
        StreamPick ios = queryInnerTube(videoId,
                "{\"context\":{\"client\":{\"clientName\":\"IOS\",\"clientVersion\":\"20.10.4\",\"deviceMake\":\"Apple\",\"deviceModel\":\"iPhone16,2\",\"osName\":\"iPhone\",\"osVersion\":\"18.3.2.22D82\"}},\"videoId\":\"" + videoId + "\",\"contentCheckOk\":true,\"racyCheckOk\":true}",
                IOS_UA);
        if (ios != null) return ios;
        return queryInnerTube(videoId,
                "{\"context\":{\"client\":{\"clientName\":\"ANDROID\",\"clientVersion\":\"20.10.38\",\"androidSdkVersion\":34}},\"videoId\":\"" + videoId + "\",\"contentCheckOk\":true,\"racyCheckOk\":true}",
                ANDROID_UA);
    }

    private StreamPick queryInnerTube(String videoId, String payload, String ua) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", ua);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload.getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() != 200) return null;
            JSONObject res = new JSONObject(readStreamText(conn.getInputStream()));
            JSONObject sd = res.optJSONObject("streamingData");
            if (sd == null) return null;
            JSONArray afmts = sd.optJSONArray("adaptiveFormats");
            if (afmts == null) return null;

            String bestUrl = null;
            int bestHeight = 0;
            long bestBytes = 0;
            for (int i = 0; i < afmts.length(); i++) {
                JSONObject f = afmts.optJSONObject(i);
                if (f == null) continue;
                String mime = f.optString("mimeType", "");
                String url = f.optString("url", "");
                if (url.isEmpty() || !mime.contains("video/mp4") || !mime.contains("avc1")) continue;
                int h = f.optInt("height", 0);
                long bytes = Long.parseLong(f.optString("contentLength", "0"));
                if (h <= 0 || h > 720) continue;
                if (bytes > 0 && bytes > MAX_TRAILER_BYTES) continue;
                if (h > bestHeight) {
                    bestHeight = h;
                    bestUrl = url;
                    bestBytes = bytes;
                }
            }
            return bestUrl != null ? new StreamPick(bestUrl, ua, bestBytes) : null;
        } catch (Exception e) {
            Log.w(TAG, "InnerTube query failed for " + videoId + ": " + e.getMessage());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void startPlayback(String path) {
        if (!active || closed || surfaceTexture == null) return;
        if (player != null && path.equals(playingPath)) {
            try {
                if (!player.isPlaying()) player.start();
            } catch (Exception ignored) {
            }
            return;
        }
        releasePlayer();
        try {
            MediaPlayer mp = new MediaPlayer();
            videoSurface = new Surface(surfaceTexture);
            mp.setSurface(videoSurface);
            mp.setDataSource(path);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                videoW = w;
                videoH = h;
                updateCenterCropTransform();
            });
            mp.setOnInfoListener((p, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    videoRendering = true;
                    Log.i(TAG, "[" + currentService.id + "] Trailer video rendering started (" + videoW + "x" + videoH + ")");
                    updateCenterCropTransform();
                    videoView.animate().cancel();
                    videoView.animate().alpha(1f).setDuration(380)
                            .setInterpolator(new DecelerateInterpolator()).start();
                    // Refresh Liquid Glass immediately from the first rendered video frame
                    mainHandler.postDelayed(() -> {
                        if (active && videoRendering && surfaceTexture != null) {
                            try {
                                videoView.getBitmap(glassBuf);
                                glassVersion++;
                                if (onGlassFrame != null) onGlassFrame.run();
                            } catch (Exception ignored) {
                            }
                        }
                    }, 120);
                }
                return false;
            });
            mp.setOnPreparedListener(p -> {
                if (!active || closed) {
                    releasePlayer();
                    return;
                }
                videoW = p.getVideoWidth();
                videoH = p.getVideoHeight();
                updateCenterCropTransform();
                p.start();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                Log.w(TAG, "Trailer MediaPlayer error " + what + "/" + extra);
                releasePlayer();
                videoRendering = false;
                videoView.setAlpha(0f);
                return true;
            });
            player = mp;
            playingPath = path;
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "Could not start trailer playback: " + e.getMessage());
            releasePlayer();
        }
    }

    private void releasePlayer() {
        playingPath = null;
        videoRendering = false;
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
        if (videoSurface != null) {
            try {
                videoSurface.release();
            } catch (Exception ignored) {
            }
            videoSurface = null;
        }
    }

    private void updateCenterCropTransform() {
        int vw = videoView.getWidth();
        int vh = videoView.getHeight();
        if (vw <= 0 || vh <= 0 || videoW <= 0 || videoH <= 0) return;
        float viewRatio = vw / (float) vh;
        float videoRatio = videoW / (float) videoH;
        float scaleX = 1f, scaleY = 1f;
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio;
        } else {
            scaleY = viewRatio / videoRatio;
        }
        // Subtle 11% overscan removes baked-in YouTube pillarbox bars (left/right black edges) & corner watermarks
        scaleX *= VIDEO_OVERSCAN;
        scaleY *= VIDEO_OVERSCAN;
        Matrix m = new Matrix();
        m.setScale(scaleX, scaleY, vw / 2f, vh / 2f);
        videoView.setTransform(m);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        surfaceTexture = surface;
        if (active && enabled) {
            File localMp4 = activeTrailerFile(currentService);
            if (localMp4 != null && localMp4.isFile() && localMp4.length() > 128 * 1024) {
                startPlayback(localMp4.getAbsolutePath());
            }
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        updateCenterCropTransform();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        surfaceTexture = null;
        releasePlayer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
    }

    private static JSONObject httpGetJson(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(12000);
        conn.setRequestProperty("User-Agent", "PrismUI/2.1");
        try {
            if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
            return new JSONObject(readStreamText(conn.getInputStream()));
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadChunkedMp4(String baseUrl, File dest, String ua, long totalBytes) {
        long limit = totalBytes > 0 ? Math.min(totalBytes, MAX_TRAILER_BYTES) : MAX_TRAILER_BYTES;
        long chunkSize = 2L * 1024L * 1024L;
        long offset = 0;
        byte[] buf = new byte[32768];
        try (FileOutputStream out = new FileOutputStream(dest)) {
            while (offset < limit) {
                long end = Math.min(offset + chunkSize - 1, limit - 1);
                String sep = baseUrl.contains("?") ? "&" : "?";
                HttpURLConnection conn = (HttpURLConnection) new URL(baseUrl + sep + "range=" + offset + "-" + end).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", ua);
                try {
                    int code = conn.getResponseCode();
                    if (code != 200 && code != 206) {
                        if (offset >= 512 * 1024) {
                            Log.i(TAG, "Stopping at " + offset + " B (HTTP " + code + "), trimming to clean MP4 boxes");
                            break;
                        }
                        return false;
                    }
                    long got = 0;
                    try (InputStream in = conn.getInputStream()) {
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            got += n;
                        }
                    }
                    if (got <= 0) break;
                    offset += got;
                    if (totalBytes <= 0 && got < (end - (offset - got) + 1)) break;
                } finally {
                    conn.disconnect();
                }
            }
        } catch (Exception e) {
            if (offset < 512 * 1024) return false;
        }
        return trimToCompleteMp4Boxes(dest) > 256 * 1024;
    }

    private static long trimToCompleteMp4Boxes(File file) {
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            long len = raf.length();
            long pos = 0;
            long lastGood = 0;
            byte[] hdr = new byte[8];
            while (pos + 8 <= len) {
                raf.seek(pos);
                if (raf.read(hdr) != 8) break;
                long size = ((hdr[0] & 0xFFL) << 24) | ((hdr[1] & 0xFFL) << 16)
                        | ((hdr[2] & 0xFFL) << 8) | (hdr[3] & 0xFFL);
                String type = new String(hdr, 4, 4, StandardCharsets.US_ASCII);
                if (size < 8 || pos + size > len) break;
                pos += size;
                if (!"moof".equals(type)) lastGood = pos;
            }
            if (lastGood > 0 && lastGood < len) raf.setLength(lastGood);
            return lastGood;
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean downloadFile(String urlStr, File dest, String ua, long maxBytes) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", ua);
            if (conn.getResponseCode() != 200 && conn.getResponseCode() != 206) return false;
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) return false;
                    out.write(buf, 0, n);
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readStreamText(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private static String readFileText(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            return readStreamText(in);
        }
    }

    private static void writeFileText(File f, String text) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static Bitmap decodeFile(File f) {
        if (f == null || !f.isFile() || f.length() == 0) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Exception e) {
            return null;
        }
    }
}
