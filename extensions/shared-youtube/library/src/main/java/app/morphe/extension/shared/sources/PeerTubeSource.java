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
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Public PeerTube adapter.
 *
 * The initial instance is the stable public PeerTube test instance used by the
 * official API documentation. The base URL is injectable so additional
 * independently operated instances can be admitted after review.
 *
 * No cookies, account credentials, browser impersonation, or access-control
 * workarounds are used. Only public API metadata and public stream URLs are read.
 */
public final class PeerTubeSource implements ExternalVideoSource {
    public static final String SOURCE_ID = "peertube";
    public static final String DEFAULT_INSTANCE = "https://peertube.cpy.re";

    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 12_000;
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

    private final String instanceUrl;

    public PeerTubeSource() {
        this(DEFAULT_INSTANCE);
    }

    public PeerTubeSource(String instanceUrl) {
        this.instanceUrl = normalizeInstanceUrl(instanceUrl);
    }

    @Override
    public String getSourceId() {
        return SOURCE_ID;
    }

    @Override
    public String getDisplayName() {
        return "PeerTube";
    }

    @Override
    public ExternalVideoPage getHomePage(String pageToken, int pageSize) throws Exception {
        int start = parseOffset(pageToken);
        int count = clampPageSize(pageSize);
        String url = instanceUrl + "/api/v1/videos?sort=-trending"
                + "&nsfw=false&count=" + count + "&start=" + start;
        return parsePage(getJson(url), instanceUrl, start, count);
    }

    @Override
    public ExternalVideoPage search(String query, String pageToken, int pageSize) throws Exception {
        if (query == null || query.trim().isEmpty()) return ExternalVideoPage.empty();
        int start = parseOffset(pageToken);
        int count = clampPageSize(pageSize);
        String url = instanceUrl + "/api/v1/search/videos?search="
                + encode(query.trim()) + "&sort=-publishedAt&nsfw=false&count="
                + count + "&start=" + start;
        return parsePage(getJson(url), instanceUrl, start, count);
    }

    @Override
    public List<PlaybackCandidate> resolve(ExternalVideo video) throws Exception {
        if (video == null || !SOURCE_ID.equals(video.getSourceId())) {
            return Collections.emptyList();
        }

        URI pageUri = URI.create(video.getSourceUrl());
        if (!"https".equalsIgnoreCase(pageUri.getScheme()) || pageUri.getHost() == null) {
            return Collections.emptyList();
        }

        String origin = pageUri.getScheme() + "://" + pageUri.getAuthority();
        String endpoint = origin + "/api/v1/videos/" + encodePathSegment(video.getVideoId());
        JsonObject details = JsonParser.parseString(getJson(endpoint)).getAsJsonObject();

        List<PlaybackCandidate> candidates = new ArrayList<>();
        JsonArray files = array(details, "files");
        List<JsonObject> progressive = new ArrayList<>();
        for (JsonElement element : files) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject file = element.getAsJsonObject();
            String fileUrl = string(file, "fileUrl");
            String mimeType = string(file, "mimeType");
            boolean isMp4 = mimeType != null && mimeType.toLowerCase(java.util.Locale.ROOT).startsWith("video/mp4");
            if (!isMp4 && fileUrl != null) {
                try {
                    String mediaPath = URI.create(fileUrl).getPath();
                    isMp4 = mediaPath != null && mediaPath.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4");
                } catch (IllegalArgumentException ignored) {
                    isMp4 = false;
                }
            }
            if (isMp4 && isHttps(fileUrl)) progressive.add(file);
        }
        progressive.sort(Comparator.comparingInt(PeerTubeSource::resolutionId).reversed());

        for (JsonObject file : progressive) {
            String mime = string(file, "mimeType");
            long sizeBytes = longValue(file, "size");
            long bitrate = video.getDurationMs() > 0L
                    ? (sizeBytes > 0L ? (sizeBytes * 8_000L) / video.getDurationMs() : 0L)
                    : 0L;
            candidates.add(new PlaybackCandidate(
                    PlaybackCandidate.Kind.PROGRESSIVE,
                    string(file, "fileUrl"),
                    mime == null ? "video/mp4" : mime,
                    Collections.emptyMap(),
                    integer(file, "width"),
                    integer(file, "height"),
                    bitrate,
                    -1L
            ));
        }

        // HLS is exposed as a candidate, but the native YouTube bridge must explicitly
        // support the manifest and its request semantics before this candidate is selected.
        JsonArray playlists = array(details, "streamingPlaylists");
        for (JsonElement element : playlists) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject playlist = element.getAsJsonObject();
            String playlistUrl = string(playlist, "playlistUrl");
            if (isHttps(playlistUrl)) {
                candidates.add(new PlaybackCandidate(
                        PlaybackCandidate.Kind.HLS,
                        playlistUrl,
                        "application/vnd.apple.mpegurl",
                        Collections.emptyMap(),
                        0,
                        0,
                        0L,
                        -1L
                ));
            }
        }

        return Collections.unmodifiableList(candidates);
    }

    static ExternalVideoPage parsePage(String responseBody, String baseUrl, int start, int count) {
        JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
        JsonArray data = array(root, "data");
        List<ExternalVideo> videos = new ArrayList<>();

        for (JsonElement element : data) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            String uuid = firstNonBlank(string(item, "uuid"), string(item, "shortUUID"));
            String title = string(item, "name");
            String pageUrl = string(item, "url");
            if (uuid == null || title == null) continue;

            if (!isHttps(pageUrl)) {
                pageUrl = baseUrl + "/videos/watch/" + encodePathSegment(uuid);
            }

            String thumbnail = absoluteUrl(baseUrl, firstNonBlank(
                    string(item, "thumbnailUrl"), string(item, "thumbnailPath")));
            JsonObject channel = object(item, "channel");
            JsonObject account = object(item, "account");
            String creator = firstNonBlank(
                    string(channel, "displayName"),
                    string(channel, "name"),
                    string(account, "displayName"),
                    string(account, "name"),
                    "PeerTube");

            List<String> tags = new ArrayList<>();
            JsonArray tagArray = array(item, "tags");
            for (JsonElement tag : tagArray) {
                if (tag == null || tag.isJsonNull()) continue;
                if (tag.isJsonPrimitive()) {
                    tags.add(tag.getAsString());
                } else if (tag.isJsonObject()) {
                    String name = string(tag.getAsJsonObject(), "name");
                    if (name != null) tags.add(name);
                }
            }

            long durationMs = Math.max(0L, longValue(item, "duration")) * 1000L;
            long publishedAt = parseTime(firstNonBlank(
                    string(item, "publishedAt"), string(item, "createdAt")));

            try {
                videos.add(new ExternalVideo(
                        SOURCE_ID, uuid, title, creator, pageUrl, thumbnail,
                        durationMs, publishedAt, tags
                ));
            } catch (IllegalArgumentException ignored) {
                // Bad or incomplete public metadata must not blank the whole source page.
            }
        }

        String next = data.size() >= count ? Integer.toString(start + count) : null;
        return new ExternalVideoPage(videos, next);
    }

    private static String getJson(String url) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "IbrahimUnifiedVideo/0.1");
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = readLimited(stream);
            if (status < 200 || status >= 300) {
                throw new IOException("PeerTube API returned HTTP " + status);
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
                if (total > MAX_RESPONSE_BYTES) {
                    throw new IOException("PeerTube API response exceeded the size limit");
                }
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String normalizeInstanceUrl(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("PeerTube instance URL is required");
        }
        URI uri = URI.create(value.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("PeerTube instance must be an HTTPS origin");
        }
        String path = uri.getPath();
        if (path != null && !path.isEmpty() && !"/".equals(path)) {
            throw new IllegalArgumentException("PeerTube instance URL must not contain a path");
        }
        return uri.getScheme() + "://" + uri.getAuthority();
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

    private static String absoluteUrl(String baseUrl, String path) {
        if (path == null || path.trim().isEmpty()) return null;
        try {
            URI uri = URI.create(path.trim());
            if (uri.isAbsolute()) return isHttps(path) ? uri.toString() : null;
            return URI.create(baseUrl + "/").resolve(uri).toString();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int parseOffset(String token) {
        if (token == null || token.trim().isEmpty()) return 0;
        try {
            int value = Integer.parseInt(token);
            return Math.max(0, Math.min(value, 1_000_000));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static int clampPageSize(int value) {
        return Math.max(1, Math.min(value, 50));
    }

    private static int resolutionId(JsonObject file) {
        JsonObject resolution = object(file, "resolution");
        return integer(resolution, "id");
    }

    private static long parseTime(String value) {
        if (value == null || value.trim().isEmpty()) return -1L;
        try {
            return Instant.parse(value).toEpochMilli();
        } catch (DateTimeParseException ignored) {
            return -1L;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String encodePathSegment(String value) {
        return encode(value).replace("+", "%20");
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return null;
    }

    private static String string(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return null;
        try {
            return object.get(name).getAsString();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static JsonObject object(JsonObject object, String name) {
        if (object == null || !object.has(name) || !object.get(name).isJsonObject()) {
            return new JsonObject();
        }
        return object.getAsJsonObject(name);
    }

    private static JsonArray array(JsonObject object, String name) {
        if (object == null || !object.has(name) || !object.get(name).isJsonArray()) {
            return new JsonArray();
        }
        return object.getAsJsonArray(name);
    }

    private static int integer(JsonObject object, String name) {
        return (int) longValue(object, name);
    }

    private static long longValue(JsonObject object, String name) {
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return 0L;
        try {
            return object.get(name).getAsLong();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }
}
