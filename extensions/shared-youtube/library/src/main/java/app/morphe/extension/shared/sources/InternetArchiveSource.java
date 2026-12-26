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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Internet Archive public movie catalog adapter.
 *
 * Discovers public movie items through the Archive advanced-search API and resolves
 * only openly downloadable MPEG-4 files listed in the item's public metadata.
 * It does not access restricted, borrow-only, private or DRM-protected material.
 */
public final class InternetArchiveSource implements ExternalVideoSource {
    public static final String SOURCE_ID = "internet-archive";
    private static final String SEARCH_API = "https://archive.org/advancedsearch.php";
    private static final String METADATA_API = "https://archive.org/metadata/";
    private static final String DOWNLOAD_BASE = "https://archive.org/download/";
    private static final int MAX_RESPONSE_BYTES = 6 * 1024 * 1024;

    @Override
    public String getSourceId() {
        return SOURCE_ID;
    }

    @Override
    public String getDisplayName() {
        return "Internet Archive";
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
        int count = Math.max(1, Math.min(requestedSize, 50));
        String expression = "mediatype:movies";
        if (query != null) {
            String safe = query.replace("\\", " ").replace("\"", " ").trim();
            expression += " AND (title:(\"" + safe + "\") OR description:(\"" + safe + "\"))";
        }

        String url = SEARCH_API + "?q=" + encode(expression)
                + "&fl[]=" + encode("identifier")
                + "&fl[]=" + encode("title")
                + "&fl[]=" + encode("creator")
                + "&fl[]=" + encode("date")
                + "&rows=" + count
                + "&page=" + page
                + "&output=json"
                + "&sort[]=" + encode("downloads desc");

        return parseCatalog(getJson(url), page, count);
    }

    @Override
    public List<PlaybackCandidate> resolve(ExternalVideo video) throws Exception {
        if (video == null || !SOURCE_ID.equals(video.getSourceId())
                || !video.getVideoId().matches("[a-zA-Z0-9._-]+")) {
            return Collections.emptyList();
        }

        JsonObject root = JsonParser.parseString(
                getJson(METADATA_API + encodePathSegment(video.getVideoId()))
        ).getAsJsonObject();
        JsonArray files = array(object(root, "files"), "unused");
        if (root.has("files") && root.get("files").isJsonArray()) {
            files = root.getAsJsonArray("files");
        } else {
            files = new JsonArray();
        }

        List<PlaybackCandidate> candidates = new ArrayList<>();
        for (JsonElement element : files) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject file = element.getAsJsonObject();
            String name = string(file, "name");
            String format = string(file, "format");
            if (name == null || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4")) continue;
            if (format != null && !format.toLowerCase(java.util.Locale.ROOT).contains("mpeg4")
                    && !format.toLowerCase(java.util.Locale.ROOT).contains("mpeg-4")) continue;
            if (isRestricted(file)) continue;

            String mediaUrl = DOWNLOAD_BASE + encodePathSegment(video.getVideoId())
                    + "/" + encodePath(name);
            candidates.add(new PlaybackCandidate(
                    PlaybackCandidate.Kind.PROGRESSIVE,
                    mediaUrl,
                    "video/mp4",
                    Collections.emptyMap(),
                    0,
                    0,
                    0L,
                    -1L
            ));
        }
        return Collections.unmodifiableList(candidates);
    }

    static ExternalVideoPage parseCatalog(String body, int page, int count) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        JsonObject response = object(root, "response");
        JsonArray docs = array(response, "docs");
        List<ExternalVideo> videos = new ArrayList<>();
        for (JsonElement element : docs) {
            if (element == null || !element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            String id = string(item, "identifier");
            String title = string(item, "title");
            if (id == null || title == null || !id.matches("[a-zA-Z0-9._-]+")) continue;
            String creator = string(item, "creator");
            String date = string(item, "date");
            try {
                videos.add(new ExternalVideo(
                        SOURCE_ID, id, title,
                        creator == null ? "Internet Archive" : creator,
                        "https://archive.org/details/" + encodePathSegment(id),
                        "https://archive.org/services/img/" + encodePathSegment(id),
                        -1L, parseDate(date), Collections.emptyList()
                ));
            } catch (IllegalArgumentException ignored) {
                // Skip malformed public metadata rows.
            }
        }
        long total = response == null ? 0L : number(response, "numFound");
        String next = (long) page * count < total ? Integer.toString(page + 1) : null;
        return new ExternalVideoPage(videos, next);
    }

    private static boolean isRestricted(JsonObject file) {
        String privateFlag = string(file, "private");
        String source = string(file, "source");
        return "true".equalsIgnoreCase(privateFlag)
                || "original".equalsIgnoreCase(source) && "true".equalsIgnoreCase(privateFlag);
    }

    private static String getJson(String url) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(14_000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "IbrahimUnifiedVideo/0.1");
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = readLimited(stream);
            if (status < 200 || status >= 300) {
                throw new IOException("Internet Archive returned HTTP " + status);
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
                if (total > MAX_RESPONSE_BYTES) throw new IOException("Internet Archive response too large");
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static int parsePage(String token) {
        if (token == null || token.trim().isEmpty()) return 1;
        try {
            return Math.max(1, Math.min(Integer.parseInt(token), 100_000));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private static long parseDate(String value) {
        if (value == null || value.length() < 10) return -1L;
        try {
            return LocalDate.parse(value.substring(0, 10)).toEpochDay() * 86_400_000L;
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

    private static String encodePath(String value) {
        String[] segments = value.split("/");
        StringBuilder result = new StringBuilder();
        for (String segment : segments) {
            if (result.length() > 0) result.append('/');
            result.append(encodePathSegment(segment));
        }
        return result.toString();
    }

    private static boolean isHttps(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static JsonObject object(JsonObject object, String name) {
        return object != null && object.has(name) && object.get(name).isJsonObject()
                ? object.getAsJsonObject(name) : null;
    }

    private static JsonArray array(JsonObject object, String name) {
        return object != null && object.has(name) && object.get(name).isJsonArray()
                ? object.getAsJsonArray(name) : new JsonArray();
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
        if (object == null || !object.has(name) || object.get(name).isJsonNull()) return 0L;
        try {
            return object.get(name).getAsLong();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }
}
