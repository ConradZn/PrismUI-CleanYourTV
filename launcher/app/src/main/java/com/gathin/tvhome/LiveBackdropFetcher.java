package com.gathin.tvhome;

import android.content.Context;
import android.graphics.BitmapFactory;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional live cinema backdrop updater (opt-in via {@code live_backdrops: true}).
 *
 * Fetches the newest 16:9 HD trailer / release still from each streaming service's public YouTube
 * Atom RSS feed (zero API keys, zero accounts, zero tracking) at most once every 12 hours, and
 * caches the JPEGs under {@code cacheDir/live_backdrops/<package>.jpg}.
 */
final class LiveBackdropFetcher {

    private static final long REFRESH_INTERVAL_MS = 12L * 60L * 60L * 1000L;
    private static final int TIMEOUT_MS = 8000;
    private static final Pattern ENTRY_RE = Pattern.compile(
            "<entry>.*?<yt:videoId>([^<]+)</yt:videoId>.*?<title>([^<]+)</title>.*?<link[^>]*href=\"([^\"]+)\".*?</entry>",
            Pattern.DOTALL);

    private static final Map<String, String> CHANNELS = new LinkedHashMap<>();
    static {
        CHANNELS.put("com.netflix.ninja", "UCWOA1ZGywLbqmigxE4Qlvuw");                  // Netflix
        CHANNELS.put("com.amazon.amazonvideo.livingroom", "UCQJWtTnAHhEG5w4uN0udnUQ"); // Prime Video
        CHANNELS.put("com.google.android.youtube.tv", "UCpVm7bg6pXKo1Pr6k5kxG9A");     // National Geographic (4K cinema for YouTube)
        CHANNELS.put("com.apple.atve.androidtv.appletv", "UC1Myj674wRVXB9I4c6Hm5zA");  // Apple TV
        CHANNELS.put("com.disney.disneyplus", "UC_5niPa-d35gg88HaS7RrIw");             // Disney+
        CHANNELS.put("com.wbd.stream", "UCx-KWLTKlB83hDI6UKECtJQ");                    // Max / HBO
    }

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final File cacheDir;
    private volatile boolean started;

    LiveBackdropFetcher(Context ctx) {
        this.cacheDir = new File(ctx.getCacheDir(), "live_backdrops_v2");
    }

    File cacheDir() {
        return cacheDir;
    }

    /** Refreshes stale (>12h) backdrops in the background and calls {@code onUpdated} when any arrive. */
    void refreshIfNeeded(@Nullable Runnable onUpdated) {
        if (started) return;
        started = true;
        pool.execute(() -> {
            if (!cacheDir.exists() && !cacheDir.mkdirs()) return;
            long now = System.currentTimeMillis();
            boolean anyUpdated = false;
            for (Map.Entry<String, String> entry : CHANNELS.entrySet()) {
                File target = new File(cacheDir, entry.getKey() + ".jpg");
                if (target.isFile() && target.length() > 4096
                        && (now - target.lastModified()) < REFRESH_INTERVAL_MS) {
                    continue;
                }
                if (fetchChannelBackdrop(entry.getValue(), target)) {
                    anyUpdated = true;
                }
            }
            if (anyUpdated && onUpdated != null) {
                onUpdated.run();
            }
        });
    }

    private static boolean fetchChannelBackdrop(String channelId, File target) {
        try {
            byte[] xmlBytes = httpGet("https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId, 256 * 1024);
            if (xmlBytes == null) return false;
            String xml = new String(xmlBytes, "UTF-8");
            Matcher m = ENTRY_RE.matcher(xml);
            String bestId = null;
            String fallbackId = null;
            while (m.find()) {
                String vid = m.group(1);
                String title = m.group(2);
                String link = m.group(3);
                if (vid == null || title == null || link == null) continue;
                String tl = title.toLowerCase();
                // Skip vertical YouTube Shorts
                if (link.contains("/shorts/") || tl.contains("#short") || tl.contains(" edit")) continue;
                if (fallbackId == null) fallbackId = vid;
                if (tl.contains("trailer") || tl.contains("official") || tl.contains("teaser")
                        || tl.contains("sneak peek") || tl.contains("now streaming") || tl.contains("now playing")) {
                    bestId = vid;
                    break;
                }
            }
            String chosen = bestId != null ? bestId : fallbackId;
            if (chosen == null) return false;

            byte[] jpg = httpGet("https://i.ytimg.com/vi/" + chosen + "/maxresdefault.jpg", 1024 * 1024);
            if (jpg == null || !isLandscapeHd(jpg)) {
                jpg = httpGet("https://i.ytimg.com/vi/" + chosen + "/sddefault.jpg", 512 * 1024);
            }
            if (jpg == null || !isLandscapeHd(jpg)) return false;

            File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(jpg);
            }
            return tmp.renameTo(target);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isLandscapeHd(byte[] bytes) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        return o.outWidth >= 640 && o.outWidth > o.outHeight;
    }

    @Nullable
    private static byte[] httpGet(String urlStr, int maxBytes) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "PrismUI-CleanYourTV/1.0");
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) return null;
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
