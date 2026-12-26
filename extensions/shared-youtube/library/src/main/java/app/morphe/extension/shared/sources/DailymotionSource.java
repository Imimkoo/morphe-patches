/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Dailymotion public catalog adapter.
 *
 * Uses the public video listing/search endpoint for discovery and the public player
 * metadata endpoint for stream resolution. It only returns direct public MP4 variants;
 * HLS, DRM-protected, private and authenticated-only streams are intentionally omitted.
 */
public final class DailymotionSource implements ExternalVideoSource {
    public static final String SOURCE_ID = "dailymotion";
    private static final String API = "https://api.dailymotion.com";
    private static final String PLAYER = "https://www.dailymotion.com/player/metadata/video/";
    private static final int PAGE_SIZE_MAX = 50;
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

    @Override
    public String getSourceId() {
        return SOURCE_ID;
    }

    @Override
    public String getDisplayName() {
        return "Dailymotion";
    }

    @Override
    public ExternalVideoPage getHomePage(String pageToken, int pageSize) throws Exception {
        return fetchCatalog(null, pageToken, pageSize);
    }

    @Override
    public ExternalVideoPage search(String query, String pageToken, int pageSize) throws Exception {
        if (query == null || query.trim().isEmpty()) return ExternalVideoPage.empty();
        return fetchCatalog(query.trim(), pageToken, pageSize);
    }

    private ExternalVideoPage fetchCatalog(String query, String pageToken, int requestedSize)
            throws Exception {
        int page = parsePage(pageToken);
        int count = Math.max(1, Math.min(requestedSize, PAGE_SIZE_MAX));
        StringBuilder url = new StringBuilder(API)
                .append("/videos?fields=id,title,thumbnail_360_url,duration,created_time,owner.screenname")
                .append("&limit=").append(count)
                .append("&page=").append(page)
                .append("&sort=recent");
        if (query != null) url.append("&search=").append(encode(query));

        JsonObject root = JsonParser.parseString(getJson(url.toString())).getAsJsonObject();
        JsonArray items = root.has("list") && root.get("list").isJsonArray()
                ? root.getAsJsonArray("list")
                : root.has("data") && root.get("data").isJsonArray()
                    ? root.getAsJsonArray("data") : new JsonArray();

        List<ExternalVideo> videos = new ArrayList<>();
        for (JsonElement element : items) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            String id = string(item, "id");
            String title = string(item, "title");
            if (id == null || title == null || !id.matches("[a-zA-Z0-9]+")) continue;

            String pageUrl = "https://www.dailymotion.com/video/" + id;
            String thumbnail = string(item, "thumbnail_360_url");
            String creator = nestedString(item, "owner", "screenname");
            long durationMs = Math.max(0L, number(item, "duration")) * 1000L;
            long publishedAtMs = timestampMs(number(item, "created_time"));
            try {
                videos.add(new ExternalVideo(
                        SOURCE_ID, id, title,
                        creator == null ? "Dailymotion" : creator,
                        pageUrl, thumbnail, durationMs, publishedAtMs,
                        Collections.emptyList()
                ));
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed public catalog rows without failing the whole page.
            }
        }

        String next = items.size() >= count ? Integer.toString(page + 1) : null;
        return new ExternalVideoPage(videos, next);
    }

    @Override
    public List<PlaybackCandidate> resolve(ExternalVideo video) throws Exception {
        if (video == null || !SOURCE_ID.equals(video.getSourceId())
                || !video.getVideoId().matches("[a-zA-Z0-9]+")) {
            return Collections.emptyList();
        }

        JsonObject root = JsonParser.parseString(getJson(PLAYER + video.getVideoId())).getAsJsonObject();
        JsonObject qualities = object(root, "qualities");
        if (qualities == null) return Collections.emptyList();

        List<PlaybackCandidate> candidates = new ArrayList<>();
        for (java.util.Map.Entry<String, JsonElement> quality : qualities.entrySet()) {
            if (!quality.getValue().isJsonArray()) continue;
            int height = parseHeight(quality.getKey());
            for (JsonElement element : quality.getValue().getAsJsonArray()) {
                if (element == null || !element.isJsonObject()) continue;
                JsonObject stream = element.getAsJsonObject();
                String type = string(stream, "type");
                String url = string(stream, "url");
                if (!"video/mp4".equalsIgnoreCase(type) || !isHttps(url)) continue;

                int width = height > 0 ? (height * 16) / 9 : 0;
                candidates.add(new PlaybackCandidate(
                        PlaybackCandidate.Kind.PROGRESSIVE,
                        url,
                        "video/mp4",
                        Collections.emptyMap(),
                        width,
                        height,
                        0L,
                        -1L
                ));
            }
        }

        candidates.sort(Comparator.comparingInt(PlaybackCandidate::getHeight).reversed());
        return Collections.unmodifiableList(candidates);
    }

    static ExternalVideoPage parseCatalog(String body, int page, int count) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        JsonArray items = root.has("list") && root.get("list").isJsonArray()
                ? root.getAsJsonArray("list")
                : root.has("data") && root.get("data").isJsonArray()
                    ? root.getAsJsonArray("data") : new JsonArray();
        List<ExternalVideo> videos = new ArrayList<>();
        for (JsonElement element : items) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            String id = string(item, "id");
            String title = string(item, "title");
            if (id == null || title == null || !id.matches("[a-zA-Z0-9]+")) continue;
            String creator = nestedString(item, "owner", "screenname");
            videos.add(new ExternalVideo(
                    SOURCE_ID, id, title, creator == null ? "Dailymotion" : creator,
                    "https://www.dailymotion.com/video/" + id,
                    string(item, "thumbnail_360_url"),
                    Math.max(0L, number(item, "duration")) * 1000L,
                    Math.max(-1L, number(item, "created_time")) * 1000L,
                    Collections.emptyList()
            ));
        }
        return new ExternalVideoPage(videos, items.size() >= count ? Integer.toString(page + 1) : null);
    }

    private static String getJson(String url) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(12_000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Referer", "https://www.dailymotion.com/");
            connection.setRequestProperty("User-Agent", "IbrahimUnifiedVideo/0.1");
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = readLimited(stream);
            if (status < 200 || status >= 300) {
                throw new IOException("Dailymotion returned HTTP " + status);
            }
            return body;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readLimited(InputStream input) throws IOException {
        if (input == null) return "";
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int read; (read = stream.read(buffer)) != -1; ) {
                total += read;
                if (total > MAX_RESPONSE_BYTES) throw new IOException("Dailymotion response too large");
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static long timestampMs(long seconds) {
        return seconds < 0L ? -1L : seconds * 1000L;
    }

    private static int parsePage(String token) {
        if (token == null || token.trim().isEmpty()) return 1;
        try {
            return Math.max(1, Math.min(Integer.parseInt(token), 1000));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private static int parseHeight(String quality) {
        if (quality == null) return 0;
        String digits = quality.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0;
        try {
            return Math.max(0, Math.min(Integer.parseInt(digits), 4320));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static boolean isHttps(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        try {
            URI uri = URI.create(url.trim());
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static JsonObject object(JsonObject object, String name) {
        return object != null && object.has(name) && object.get(name).isJsonObject()
                ? object.getAsJsonObject(name) : null;
    }

    private static String nestedString(JsonObject object, String parent, String child) {
        return string(object(object, parent), child);
    }

    private static String string(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return null;
        try {
            String value = object.get(name).getAsString();
            return value == null || value.trim().isEmpty() ? null : value.trim();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static long number(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return -1L;
        try {
            return object.get(name).getAsLong();
        } catch (RuntimeException ignored) {
            return -1L;
        }
    }
}
