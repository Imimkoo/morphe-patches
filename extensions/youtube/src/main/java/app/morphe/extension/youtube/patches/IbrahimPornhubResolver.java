/*
 * Ibrahim Pornhub source resolver - direct progressive MP4 only.
 * It does not sign in, set age-verification cookies, solve challenges, or bypass DRM.
 */
package app.morphe.extension.youtube.patches;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class IbrahimPornhubResolver {
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 18000;

    static final class Media {
        final String title;
        final String url;
        final int height;
        final int width;
        final long durationMs;
        final long contentLength;

        Media(String title, String url, int height, long durationMs, long contentLength) {
            this.title = title;
            this.url = url;
            this.height = height > 0 ? height : 720;
            this.width = (this.height * 16) / 9;
            this.durationMs = durationMs;
            this.contentLength = contentLength;
        }
    }

    private static final class Candidate {
        final String url;
        final int height;
        Candidate(String url, int height) { this.url = url; this.height = height; }
    }

    private IbrahimPornhubResolver() {}

    static Media resolve(String inputUrl) throws Exception {
        Uri input = Uri.parse(inputUrl);
        String host = input.getHost() == null ? "" : input.getHost().toLowerCase(Locale.ROOT);
        if (!("pornhub.com".equals(host) || "www.pornhub.com".equals(host))) {
            throw new IllegalArgumentException("Only www.pornhub.com links are supported");
        }
        String path = input.getPath() == null ? "" : input.getPath();
        if (!"/view_video.php".equals(path) && !"/video/show".equals(path)) {
            throw new IllegalArgumentException("Open a Pornhub video page, not a search or profile page");
        }
        String viewKey = input.getQueryParameter("viewkey");
        if (viewKey == null || !viewKey.matches("[A-Za-z0-9]+")) {
            throw new IllegalArgumentException("The Pornhub link does not contain a valid video ID");
        }

        String pageUrl = "https://www.pornhub.com/view_video.php?viewkey=" + viewKey;
        HttpResult page = request(pageUrl, "text/html,application/xhtml+xml");
        if (page.status < 200 || page.status >= 300) {
            throw new IllegalStateException("Pornhub returned HTTP " + page.status);
        }
        if (!isPornhubHost(page.finalUrl.getHost())) {
            throw new IllegalStateException("Pornhub redirected outside its video site");
        }

        String html = page.body;
        if (html.contains("geoBlocked") || html.contains("This content is unavailable in your country")) {
            throw new IllegalStateException("This video is not available from the current region");
        }

        JSONObject flashvars = findFlashvars(html);
        if (flashvars == null) {
            throw new IllegalStateException("No public direct stream was exposed by this video page");
        }

        String title = firstNonEmpty(
                htmlMeta(html, "twitter:title"),
                htmlTitle(html),
                "Pornhub video"
        );
        long durationMs = parseLong(flashvars.optString("video_duration", "0")) * 1000L;
        List<Candidate> candidates = new ArrayList<>();
        JSONArray definitions = flashvars.optJSONArray("mediaDefinitions");
        if (definitions != null) {
            for (int i = 0; i < definitions.length(); i++) {
                JSONObject definition = definitions.optJSONObject(i);
                if (definition == null) continue;
                String mediaUrl = definition.optString("videoUrl", "");
                int quality = parseInt(definition.optString("quality", "0"));
                if (mediaUrl.contains("/video/get_media")) {
                    collectMediaEndpoint(mediaUrl, candidates);
                } else {
                    addCandidate(candidates, mediaUrl, quality);
                }
            }
        }

        if (candidates.isEmpty()) {
            throw new IllegalStateException("No public progressive MP4 stream was found; HLS/DASH-only pages are not part of this first test");
        }

        candidates.sort(Comparator.comparingInt((Candidate c) -> c.height).reversed());
        Candidate selected = candidates.get(0);
        long contentLength = probeLength(selected.url, pageUrl);
        return new Media(title, selected.url, selected.height, durationMs, contentLength);
    }

    private static void collectMediaEndpoint(String endpoint, List<Candidate> out) {
        try {
            endpoint = absoluteMediaUrl(endpoint);
            Uri uri = Uri.parse(endpoint);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !isPornhubHost(uri.getHost())) return;
            HttpResult response = request(endpoint, "application/json");
            if (response.status < 200 || response.status >= 300) return;
            if (!isPornhubHost(response.finalUrl.getHost())) return;
            JSONArray items = new JSONArray(response.body);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                addCandidate(out, item.optString("videoUrl", ""), parseInt(item.optString("quality", "0")));
            }
        } catch (Exception ignored) {
            // A blocked endpoint is not retried with credentials or challenge bypasses.
        }
    }

    private static void addCandidate(List<Candidate> out, String rawUrl, int height) {
        try {
            if (rawUrl == null || rawUrl.isEmpty()) return;
            String mediaUrl = absoluteMediaUrl(rawUrl);
            Uri uri = Uri.parse(mediaUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return;
            if (!isMediaHost(uri.getHost())) return;
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            if (!path.endsWith(".mp4")) return;
            for (Candidate candidate : out) if (candidate.url.equals(mediaUrl)) return;
            out.add(new Candidate(mediaUrl, height));
        } catch (Exception ignored) {
        }
    }

    private static JSONObject findFlashvars(String html) {
        Matcher matcher = Pattern.compile("var\\s+flashvars_\\d+\\s*=\\s*").matcher(html);
        while (matcher.find()) {
            int start = html.indexOf('{', matcher.end());
            if (start < 0) continue;
            int end = matchingJsonObjectEnd(html, start);
            if (end <= start) continue;
            try {
                return new JSONObject(html.substring(start, end + 1));
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static int matchingJsonObjectEnd(String source, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < source.length(); i++) {
            char c = source.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static HttpResult request(String address, String accept) throws Exception {
        URL url = new URL(address);
        if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IllegalArgumentException("HTTPS is required");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", accept);
        connection.setRequestProperty("Referer", "https://www.pornhub.com/");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String body = stream == null ? "" : readUtf8(stream);
            return new HttpResult(status, body, connection.getURL());
        } finally {
            connection.disconnect();
        }
    }

    private static String readUtf8(InputStream stream) throws Exception {
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            int total = 0;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > 5 * 1024 * 1024) throw new IllegalStateException("Pornhub page exceeded the 5 MB limit");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static long probeLength(String mediaUrl, String referer) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(mediaUrl).openConnection();
            connection.setRequestMethod("HEAD");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Referer", referer);
            connection.connect();
            return connection.getContentLengthLong();
        } catch (Exception ignored) {
            return -1L;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String htmlMeta(String html, String name) {
        Matcher m = Pattern.compile("<meta[^>]+name=[\\\"']" + Pattern.quote(name) + "[\\\"'][^>]+content=[\\\"']([^\\\"']+)", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? cleanText(m.group(1)) : "";
    }

    private static String htmlTitle(String html) {
        Matcher m = Pattern.compile("<h1[^>]*class=[\\\"'][^\\\"']*title[^\\\"']*[\\\"'][^>]*>(.*?)</h1>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        return m.find() ? cleanText(m.group(1)) : "";
    }

    private static String cleanText(String value) {
        return value.replaceAll("<[^>]+>", " ")
                .replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replaceAll("\\s+", " ").trim();
    }

    private static String firstNonEmpty(String a, String b, String fallback) {
        return a != null && !a.isEmpty() ? a : b != null && !b.isEmpty() ? b : fallback;
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value.replaceAll("[^0-9]", "")); }
        catch (Exception ignored) { return 0; }
    }

    private static long parseLong(String value) {
        try { return Long.parseLong(value.replaceAll("[^0-9]", "")); }
        catch (Exception ignored) { return 0L; }
    }

    private static String absoluteMediaUrl(String value) throws Exception {
        return new URL(new URL("https://www.pornhub.com/"), value).toString();
    }

    private static boolean isPornhubHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return "pornhub.com".equals(lower) || "www.pornhub.com".equals(lower);
    }

    private static boolean isMediaHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals("phncdn.com") || lower.endsWith(".phncdn.com")
                || isPornhubHost(lower);
    }

    private static final class HttpResult {
        final int status;
        final String body;
        final URL finalUrl;
        HttpResult(int status, String body, URL finalUrl) {
            this.status = status;
            this.body = body;
            this.finalUrl = finalUrl;
        }
    }
}
