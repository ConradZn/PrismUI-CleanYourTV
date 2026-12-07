package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-screen hardware-accelerated Netflix Top 10 trailer & TMDB hero backdrop for PrismUI V2.
 *
 * <p>Fetches currently popular recent Netflix originals via TMDB API (network 213), caches the show's
 * 1280px backdrop, transparent title logo, and muted 720p H.264 trailer locally for 12 hours, and loops
 * the video in hardware via {@link MediaPlayer} + {@link TextureView}. Releasing the decoder in
 * {@link #stop()} guarantees streaming apps get full hardware video decoder access on low-RAM TVs.</p>
 */
public final class NetflixTrailerView extends FrameLayout implements TextureView.SurfaceTextureListener {

    private static final String TAG = "TvHome.Trailer";
    private static final long REFRESH_MS = 12L * 60L * 60L * 1000L;
    private static final long MAX_TRAILER_BYTES = 18L * 1024L * 1024L;
    private static final String IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)";
    private static final String ANDROID_UA = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";

    private final ImageView backdropView;
    private final TextureView videoView;
    private final ImageView logoView;
    private final TextView titleView;
    private final TextView metaView;
    private final LinearLayout titleBox;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private boolean enabled;
    private boolean active;
    private boolean closed;
    private boolean fetching;
    private String apiKey = "";
    private String region = "CZ";
    private File cacheDir;
    private File themeDir;
    private int showOffset = 0;

    private SurfaceTexture surfaceTexture;
    private Surface videoSurface;
    private MediaPlayer player;
    private int videoW, videoH;
    private String playingPath;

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

        // Subtle cinematic vignette: protects top-left show title, top-right pill, and bottom 6-app dock
        View scrim = new View(context);
        GradientDrawable grad = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x48000000, 0x05000000, 0x10000000, 0x9E000000});
        scrim.setBackground(grad);
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top-left show title / TMDB logo (tvOS 26 style — no clock or date here)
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

    void configure(boolean enabled, String apiKey, String region, File themeDir) {
        this.enabled = enabled;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.region = (region == null || region.trim().isEmpty()) ? "CZ" : region.trim().toUpperCase();
        this.themeDir = themeDir;
        this.cacheDir = new File(getContext().getCacheDir(), "prism_tmdb");
        if (!cacheDir.exists()) cacheDir.mkdirs();
        setVisibility(enabled ? VISIBLE : GONE);
        if (!enabled) return;

        // Instant fallback visual before network finishes: cached backdrop or theme wallpaper
        loadCachedVisuals();
        if (!this.apiKey.isEmpty()) {
            refreshIfNeeded(false);
        }
    }

    void start() {
        if (!enabled || closed) return;
        active = true;
        File localMp4 = activeTrailerFile();
        if (localMp4 != null && localMp4.isFile() && localMp4.length() > 64 * 1024) {
            startPlayback(localMp4.getAbsolutePath());
        } else if (!apiKey.isEmpty()) {
            refreshIfNeeded(false);
        }
    }

    void stop() {
        active = false;
        releasePlayer();
    }

    void close() {
        active = false;
        closed = true;
        releasePlayer();
        worker.shutdownNow();
    }

    void releaseForMemoryPressure() {
        releasePlayer();
        videoView.setAlpha(0f);
    }

    /** Cycles to the next trending Netflix show (e.g. clicking the top-right clock pill). */
    void nextShow() {
        if (!enabled || apiKey.isEmpty() || fetching) return;
        showOffset = (showOffset + 1) % 6;
        refreshIfNeeded(true);
    }

    private File activeTrailerFile() {
        // Optional user-dropped offline local trailer takes priority if API key is empty
        if (apiKey.isEmpty() && themeDir != null) {
            File local = new File(themeDir, "trailer.mp4");
            if (local.isFile() && local.length() > 64 * 1024) return local;
        }
        return new File(cacheDir, "trailer.mp4");
    }

    private void loadCachedVisuals() {
        File metaFile = new File(cacheDir, "meta.json");
        File backdropFile = new File(cacheDir, "backdrop.jpg");
        File logoFile = new File(cacheDir, "logo.png");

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
        }

        Bitmap logo = decodeFile(logoFile);
        applyHeroTitle(title, year, logo);
    }

    private void applyHeroTitle(String title, String year, Bitmap logo) {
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
            metaView.setText(year != null && !year.isEmpty() ? "NETFLIX \u00B7 " + year : "NETFLIX");
            metaView.setVisibility(VISIBLE);
        } else {
            metaView.setVisibility(GONE);
        }
    }

    private void refreshIfNeeded(boolean force) {
        if (fetching || closed || apiKey.isEmpty()) return;
        File metaFile = new File(cacheDir, "meta.json");
        File mp4File = new File(cacheDir, "trailer.mp4");
        long age = System.currentTimeMillis() - metaFile.lastModified();
        if (!force && metaFile.isFile() && mp4File.isFile() && mp4File.length() > 64 * 1024 && age < REFRESH_MS) {
            return;
        }
        fetching = true;
        final int offset = showOffset;
        worker.execute(() -> {
            try {
                fetchLatestNetflixTrailer(offset);
            } catch (Exception e) {
                Log.w(TAG, "TMDB/trailer fetch skipped: " + e.getMessage());
            } finally {
                fetching = false;
            }
        });
    }

    private void fetchLatestNetflixTrailer(int offset) throws Exception {
        String minDate = LocalDate.now().minusMonths(18).toString();
        String discoverUrl = "https://api.themoviedb.org/3/discover/tv?api_key=" + apiKey
                + "&with_networks=213&sort_by=popularity.desc&first_air_date.gte=" + minDate
                + "&vote_count.gte=15&language=en-US&page=1";
        JSONObject disc = httpGetJson(discoverUrl);
        JSONArray results = disc.optJSONArray("results");
        if (results == null || results.length() == 0) return;

        // Collect candidates that have a backdrop and an official YouTube trailer/teaser
        List<JSONObject> pool = new ArrayList<>();
        int scan = Math.min(results.length(), 10);
        for (int i = 0; i < scan; i++) {
            JSONObject s = results.optJSONObject(i);
            if (s != null && !s.optString("backdrop_path", "").isEmpty()) {
                pool.add(s);
            }
        }
        if (pool.isEmpty()) return;

        int daySeed = LocalDate.now().getDayOfYear() + offset;
        for (int attempt = 0; attempt < pool.size(); attempt++) {
            if (closed) return;
            JSONObject show = pool.get((daySeed + attempt) % pool.size());
            int id = show.optInt("id", 0);
            String title = show.optString("name", "").trim();
            String airDate = show.optString("first_air_date", "");
            String year = airDate.length() >= 4 ? airDate.substring(0, 4) : "";
            String backdropPath = show.optString("backdrop_path", "");

            String ytKey = findYoutubeTrailerKey(id);
            if (ytKey == null) continue;

            // 1. Download backdrop & transparent logo first so visuals appear immediately
            File backdropTmp = new File(cacheDir, "backdrop.jpg.tmp");
            File backdropDest = new File(cacheDir, "backdrop.jpg");
            downloadFile("https://image.tmdb.org/t/p/w1280" + backdropPath, backdropTmp, "PrismUI/2.0", 4L * 1024L * 1024L);
            if (backdropTmp.isFile() && backdropTmp.length() > 4096) backdropTmp.renameTo(backdropDest);

            String logoPath = findLogoPath(id);
            File logoDest = new File(cacheDir, "logo.png");
            if (logoPath != null) {
                File logoTmp = new File(cacheDir, "logo.png.tmp");
                downloadFile("https://image.tmdb.org/t/p/w500" + logoPath, logoTmp, "PrismUI/2.0", 2L * 1024L * 1024L);
                if (logoTmp.isFile() && logoTmp.length() > 1024) logoTmp.renameTo(logoDest);
            } else {
                logoDest.delete();
            }

            JSONObject meta = new JSONObject();
            meta.put("id", id);
            meta.put("title", title);
            meta.put("year", year);
            meta.put("ytKey", ytKey);
            writeFileText(new File(cacheDir, "meta.json"), meta.toString());

            final Bitmap loadedBackdrop = decodeFile(backdropDest);
            final Bitmap loadedLogo = decodeFile(logoDest);
            post(() -> {
                if (closed) return;
                if (loadedBackdrop != null) backdropView.setImageBitmap(loadedBackdrop);
                applyHeroTitle(title, year, loadedLogo);
            });

            // 2. Resolve direct muted 720p H.264 MP4 stream via YouTube InnerTube and cache via range chunks
            StreamPick stream = resolveYoutubeH264(ytKey);
            if (stream != null) {
                Log.i(TAG, "Downloading trailer for " + title + " (" + ytKey + ", " + stream.contentLength + " B)");
                File mp4Tmp = new File(cacheDir, "trailer.mp4.tmp");
                File mp4Dest = new File(cacheDir, "trailer.mp4");
                boolean ok = downloadChunkedMp4(stream.url, mp4Tmp, stream.userAgent, stream.contentLength);
                if (ok && mp4Tmp.isFile() && mp4Tmp.length() > 128 * 1024) {
                    if (mp4Dest.exists()) mp4Dest.delete();
                    mp4Tmp.renameTo(mp4Dest);
                    Log.i(TAG, "Cached trailer ready: " + mp4Dest.length() + " B");
                    final String path = mp4Dest.getAbsolutePath();
                    post(() -> {
                        if (!closed && active) {
                            playingPath = null;
                            startPlayback(path);
                        }
                    });
                } else {
                    Log.w(TAG, "Chunked trailer download failed for " + ytKey);
                    mp4Tmp.delete();
                }
            }
            return;
        }
    }

    private String findYoutubeTrailerKey(int tvId) {
        try {
            JSONObject vids = httpGetJson("https://api.themoviedb.org/3/tv/" + tvId + "/videos?api_key=" + apiKey + "&language=en-US");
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

    private String findLogoPath(int tvId) {
        try {
            JSONObject imgs = httpGetJson("https://api.themoviedb.org/3/tv/" + tvId + "/images?api_key=" + apiKey + "&include_image_language=en,null");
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

            // Pick best <=720p H.264 (avc1) video-only MP4 that fits under MAX_TRAILER_BYTES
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
                    Log.i(TAG, "Trailer video rendering started (" + videoW + "x" + videoH + ")");
                    updateCenterCropTransform();
                    videoView.animate().cancel();
                    videoView.animate().alpha(1f).setDuration(420)
                            .setInterpolator(new DecelerateInterpolator()).start();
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
        Matrix m = new Matrix();
        m.setScale(scaleX, scaleY, vw / 2f, vh / 2f);
        videoView.setTransform(m);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        surfaceTexture = surface;
        if (active && enabled) {
            File localMp4 = activeTrailerFile();
            if (localMp4 != null && localMp4.isFile() && localMp4.length() > 64 * 1024) {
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
        conn.setRequestProperty("User-Agent", "PrismUI/2.0");
        try {
            if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
            return new JSONObject(readStreamText(conn.getInputStream()));
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Downloads adaptive YouTube MP4 streams using {@code &range=start-end} chunks (2 MB each).
     * Plain non-ranged GETs return HTTP 403 on InnerTube adaptive URLs. If the CDN stops serving
     * past its ~4 MB unauthenticated window (HTTP 403 after >= 512 KB downloaded), we trim cleanly
     * to the last complete ISO BMFF box boundary so the first ~40s of 720p H.264 plays seamlessly.
     */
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
                        Log.w(TAG, "Chunk HTTP " + code + " at offset " + offset);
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
            Log.w(TAG, "Chunked download error: " + e.getMessage());
            if (offset < 512 * 1024) return false;
        }
        return trimToCompleteMp4Boxes(dest) > 256 * 1024;
    }

    /** Truncates a fragmented MP4 cleanly at the last complete top-level box boundary so MediaPlayer never sees a partial atom. */
    private static long trimToCompleteMp4Boxes(File file) {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "rw")) {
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
                if (size < 8) break;
                if (pos + size > len) break;
                pos += size;
                // Only advance safe boundary after non-moof boxes (so a dangling moof without its mdat is never kept)
                if (!"moof".equals(type)) lastGood = pos;
            }
            if (lastGood > 0 && lastGood < len) {
                raf.setLength(lastGood);
            }
            return lastGood;
        } catch (Exception e) {
            Log.w(TAG, "MP4 box trim error: " + e.getMessage());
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
