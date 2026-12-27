package app.morphe.extension.youtube.patches.adult;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;

/** Conservative parser for public listings, OpenGraph metadata and exposed non-DRM streams. */
final class AdultHtmlParser {
    static final class Card {
        final AdultVideo video;
        Card(AdultVideo video) { this.video = video; }
    }

    private static final Pattern ANCHOR = Pattern.compile(
            "<a\\b([^>]*?)href\\s*=\\s*(['\"])(.*?)\\2([^>]*)>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ATTR = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(['\"])(.*?)\\2",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STREAM = Pattern.compile(
            "(?i)(?:setVideoUrlHigh|setVideoUrlLow|setVideoUrl|setVideoHLS|videoUrl|video_url|hlsManifestUrl|dashManifestUrl|manifestUrl|file|src)\\s*(?:\\(|:|=)\\s*['\"]((?:https?:)?\\/\\/[^'\"]+|/[^'\"]+)");
    private static final Pattern STREAM_URL = Pattern.compile(
            "(?i)stream_url_[^=\\s]+\\s*=\\s*['\"]([^'\"]+)");
    /* JSON source objects used by several providers keep direct URLs in url/src/videoUrl values. */
    private static final Pattern JSON_URL = Pattern.compile(
            "(?i)['\"]((?:https?:)?(?:\\\\/|/){2}[^'\"]+)['\"]");
    private static final Pattern DURATION = Pattern.compile(
            "(?:[0-9]{1,2}:)?[0-9]{1,2}:[0-9]{2}");
    private static final Pattern PORNHUB_KEY = Pattern.compile(
            "(?i)[?&]viewkey=([A-Za-z0-9]+)");
    private static final Pattern XV_ID = Pattern.compile(
            "(?i)/video\\.?([a-z0-9]+)(?:/|$)");
    private static final Pattern EPORNER_ID = Pattern.compile(
            "(?i)/(?:hd-porn/|video-)([A-Za-z0-9]+)(?:/|$)");
    private static final Pattern XNXX_ID = Pattern.compile(
            "(?i)/video-?([0-9a-z]+)(?:/|$)");
    private static final Pattern XHAMSTER_ID = Pattern.compile(
            "(?i)/(?:videos/[^/]+-|movies/)([A-Za-z0-9]+)(?:/|\\.html|$)");
    private static final Pattern SPANKBANG_ID = Pattern.compile(
            "(?i)/([0-9a-z]+)/(?:video|play|embed)(?:/|$)");

    private AdultHtmlParser() {}

    static List<Card> parseCards(String html, String pageUrl, String sourceId,
                                 Pattern videoPath, String sourceDomain) {
        List<Card> out = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        Matcher matcher = ANCHOR.matcher(html == null ? "" : html);
        while (matcher.find() && out.size() < 60) {
            String absolute = resolve(pageUrl, decode(matcher.group(3)));
            if (absolute.isEmpty() || !absolute.startsWith("https://")) continue;

            String pathQuery;
            try {
                URL url = new URL(absolute);
                if (!hostMatches(url.getHost(), sourceDomain)) continue;
                pathQuery = url.getPath() + (url.getQuery() == null ? "" : "?" + url.getQuery());
            } catch (Exception exception) {
                continue;
            }
            if (!videoPath.matcher(pathQuery).find() || seen.put(absolute, Boolean.TRUE) != null) {
                continue;
            }

            Map<String, String> anchorAttributes =
                    attributes(matcher.group(1) + " " + matcher.group(4));
            String inner = matcher.group(5);
            Map<String, String> innerAttributes = attributes(inner);
            String title = first(anchorAttributes.get("title"), anchorAttributes.get("aria-label"),
                    innerAttributes.get("alt"), clean(inner));
            if (title.length() < 3) continue;

            String thumbnail = first(anchorAttributes.get("data-thumb"),
                    anchorAttributes.get("data-src"), anchorAttributes.get("src"),
                    innerAttributes.get("data-thumb"), innerAttributes.get("data-src"),
                    innerAttributes.get("src"), imageSource(inner));
            long duration = parseDuration(firstMatch(DURATION, inner));
            try {
                out.add(new Card(new AdultVideo(sourceId, videoId(absolute, sourceId), title, "",
                        resolve(pageUrl, thumbnail), absolute, duration, 0, null)));
            } catch (Exception ignored) {
                // Malformed cards are skipped without failing the provider page.
            }
        }
        return out;
    }

    static AdultVideo parseMetadata(String html, String pageUrl, String sourceId, String id) {
        String title = first(meta(html, "og:title"), meta(html, "twitter:title"), htmlTitle(html));
        String creator = first(meta(html, "author"), meta(html, "og:site_name"));
        String thumbnail = first(meta(html, "og:image"), meta(html, "twitter:image"));
        long duration = parseDigits(first(meta(html, "video:duration"), meta(html, "duration"))) * 1000L;
        return new AdultVideo(sourceId, id, title, creator, resolve(pageUrl, thumbnail),
                pageUrl, duration, 0, null);
    }

    static List<AdultStreamCandidate> parseStreams(
            String html, String pageUrl, String mediaDomain, String referer) {
        List<AdultStreamCandidate> out = new ArrayList<>();
        if (hasDrmMarker(html)) return out;
        Map<String, Boolean> seen = new LinkedHashMap<>();
        collect(STREAM, html, pageUrl, mediaDomain, referer, out, seen);
        collect(STREAM_URL, html, pageUrl, mediaDomain, referer, out, seen);
        collect(JSON_URL, html, pageUrl, mediaDomain, referer, out, seen);
        return out;
    }

    static String spankbangStreamKey(String html) {
        Matcher matcher = Pattern.compile("(?i)\\bdata-streamkey\\s*=\\s*(['\"])(.*?)\\1")
                .matcher(html == null ? "" : html);
        return matcher.find() ? decode(matcher.group(2)).trim() : "";
    }

    static String epornerHash(String html) {
        Matcher matcher = Pattern.compile("(?i)\\bhash\\s*[:=]\\s*['\"]([0-9a-f]{32})['\"]")
                .matcher(html == null ? "" : html);
        return matcher.find() ? matcher.group(1) : "";
    }

    static String epornerHashToken(String hash) {
        if (hash == null || !hash.matches("(?i)[0-9a-f]{32}")) return "";
        StringBuilder token = new StringBuilder();
        for (int offset = 0; offset < 32; offset += 8) {
            long value = Long.parseLong(hash.substring(offset, offset + 8), 16);
            token.append(Long.toString(value, 36));
        }
        return token.toString();
    }

    private static void collect(Pattern pattern, String html, String pageUrl, String domain,
                                String referer, List<AdultStreamCandidate> out,
                                Map<String, Boolean> seen) {
        String source = html == null ? "" : html;
        Matcher matcher = pattern.matcher(source);
        while (matcher.find() && out.size() < 30) {
            String raw = decode(matcher.group(1)).replace("\\/", "/").replace("\\u0026", "&");
            if (raw.startsWith("//")) raw = "https:" + raw;
            String address = resolve(pageUrl, raw);
            if (address.isEmpty() || !address.startsWith("https://") || seen.containsKey(address)) {
                continue;
            }

            String path;
            String host;
            try {
                URL url = new URL(address);
                path = url.getPath().toLowerCase(Locale.ROOT);
                host = url.getHost();
            } catch (Exception exception) {
                continue;
            }
            if (!hostMatches(host, domain)) continue;

            AdultStreamCandidate.Protocol protocol;
            String mime;
            if (path.endsWith(".m3u8")) {
                protocol = AdultStreamCandidate.Protocol.HLS;
                mime = "application/x-mpegURL";
            } else if (path.endsWith(".mpd")) {
                protocol = AdultStreamCandidate.Protocol.DASH;
                mime = "application/dash+xml";
            } else if (isProgressiveContainer(path)) {
                protocol = AdultStreamCandidate.Protocol.PROGRESSIVE;
                mime = progressiveMime(path);
            } else {
                continue;
            }

            seen.put(address, Boolean.TRUE);
            int from = Math.max(0, matcher.start() - 120);
            int to = Math.min(source.length(), matcher.end() + 120);
            int height = qualityHeight(source.substring(from, to));
            try {
                out.add(new AdultStreamCandidate(protocol, address, mime, "", 0, 0, height,
                        0, 0, -1, 0, mime.startsWith("audio/"), false,
                        referer, null, false));
            } catch (Exception ignored) {
                // An unsupported or malformed candidate is not offered to the player.
            }
        }
    }

    private static boolean isProgressiveContainer(String path) {
        return path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".webm")
                || path.endsWith(".m4a") || path.endsWith(".mp3") || path.endsWith(".mkv")
                || path.endsWith(".mka") || path.endsWith(".flv") || path.endsWith(".ts")
                || path.endsWith(".m2ts") || path.endsWith(".mpg") || path.endsWith(".mpeg")
                || path.endsWith(".ogg") || path.endsWith(".ogv") || path.endsWith(".oga")
                || path.endsWith(".wav") || path.endsWith(".aac");
    }

    private static String progressiveMime(String path) {
        if (path.endsWith(".webm")) return "video/webm";
        if (path.endsWith(".m4a")) return "audio/mp4";
        if (path.endsWith(".mp3")) return "audio/mpeg";
        if (path.endsWith(".mkv")) return "video/x-matroska";
        if (path.endsWith(".mka")) return "audio/x-matroska";
        if (path.endsWith(".flv")) return "video/x-flv";
        if (path.endsWith(".ts") || path.endsWith(".m2ts")) return "video/mp2t";
        if (path.endsWith(".mpg") || path.endsWith(".mpeg")) return "video/mp2p";
        if (path.endsWith(".ogg") || path.endsWith(".ogv")) return "video/ogg";
        if (path.endsWith(".oga")) return "audio/ogg";
        if (path.endsWith(".wav")) return "audio/wav";
        if (path.endsWith(".aac")) return "audio/aac";
        return "video/mp4";
    }

    private static boolean hasDrmMarker(String html) {
        String value = html == null ? "" : html.toLowerCase(Locale.ROOT);
        return value.contains("\"hasdrm\":true") || value.contains("\"has_drm\":true")
                || value.contains("\"drmprotected\":true")
                || value.contains("widevinelicenseserver")
                || value.contains("\"drm\":true");
    }

    private static int qualityHeight(String value) {
        Matcher matcher = Pattern.compile("(?i)(2160|1440|1080|720|540|480|360|240)p")
                .matcher(value == null ? "" : value);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static String meta(String html, String name) {
        String value = html == null ? "" : html;
        Pattern pattern = Pattern.compile("<meta[^>]+(?:property|name)=['\"]"
                + Pattern.quote(name) + "['\"][^>]+content=['\"]([^'\"]+)",
                Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(value);
        if (matcher.find()) return clean(matcher.group(1));
        pattern = Pattern.compile("<meta[^>]+content=['\"]([^'\"]+)['\"][^>]+(?:property|name)=['\"]"
                + Pattern.quote(name) + "['\"]", Pattern.CASE_INSENSITIVE);
        matcher = pattern.matcher(value);
        return matcher.find() ? clean(matcher.group(1)) : "";
    }

    private static String htmlTitle(String html) {
        Matcher matcher = Pattern.compile("<title[^>]*>(.*?)</title>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html == null ? "" : html);
        return matcher.find() ? clean(matcher.group(1)) : "";
    }

    private static Map<String, String> attributes(String text) {
        Map<String, String> result = new LinkedHashMap<>();
        Matcher matcher = ATTR.matcher(text == null ? "" : text);
        while (matcher.find()) {
            result.put(matcher.group(1).toLowerCase(Locale.ROOT), decode(matcher.group(3)));
        }
        return result;
    }

    private static String imageSource(String html) {
        Matcher matcher = Pattern.compile("<img[^>]+(?:src|data-src|data-thumb)=['\"]([^'\"]+)",
                Pattern.CASE_INSENSITIVE).matcher(html == null ? "" : html);
        return matcher.find() ? decode(matcher.group(1)) : "";
    }

    private static String videoId(String address, String sourceId) {
        try {
            URL url = new URL(address);
            Matcher matcher;
            if ("pornhub".equals(sourceId)) {
                matcher = PORNHUB_KEY.matcher(address);
                if (matcher.find()) return matcher.group(1);
            } else if ("xvideos".equals(sourceId)) {
                matcher = XV_ID.matcher(url.getPath());
                if (matcher.find()) return matcher.group(1);
            } else if ("eporner".equals(sourceId)) {
                matcher = EPORNER_ID.matcher(url.getPath());
                if (matcher.find()) return matcher.group(1);
            } else if ("xnxx".equals(sourceId)) {
                matcher = XNXX_ID.matcher(url.getPath());
                if (matcher.find()) return matcher.group(1);
            } else if ("xhamster".equals(sourceId)) {
                matcher = XHAMSTER_ID.matcher(url.getPath());
                if (matcher.find()) return matcher.group(1);
            } else if ("spankbang".equals(sourceId)) {
                matcher = SPANKBANG_ID.matcher(url.getPath());
                if (matcher.find()) return matcher.group(1);
            }
            String[] parts = url.getPath().split("/");
            for (int index = parts.length - 1; index >= 0; index--) {
                if (!parts[index].isEmpty()) return parts[index].replaceAll("[^A-Za-z0-9_-]", "");
            }
        } catch (Exception ignored) {
            // Use a deterministic fallback for malformed but otherwise link-like values.
        }
        return Integer.toHexString(address.hashCode());
    }

    private static long parseDuration(String value) {
        try {
            if (value == null || value.isEmpty()) return 0;
            long result = 0;
            for (String part : value.split(":")) result = result * 60 + Long.parseLong(part);
            return result * 1000L;
        } catch (Exception exception) {
            return 0;
        }
    }

    private static long parseDigits(String value) {
        try {
            return Long.parseLong(value == null ? "" : value.replaceAll("[^0-9]", ""));
        } catch (Exception exception) {
            return 0;
        }
    }

    private static String resolve(String base, String value) {
        if (value == null || value.isEmpty()) return "";
        try {
            return new URL(new URL(base), value).toString();
        } catch (Exception exception) {
            return "";
        }
    }

    private static boolean hostMatches(String host, String domain) {
        String normalizedHost = host == null ? "" : host.toLowerCase(Locale.ROOT);
        String normalizedDomain = domain == null ? "" : domain.toLowerCase(Locale.ROOT);
        return normalizedHost.equals(normalizedDomain)
                || normalizedHost.endsWith("." + normalizedDomain);
    }

    private static String clean(String value) {
        return decode(value == null ? "" : value.replaceAll("<[^>]*>", " "))
                .replaceAll("\\s+", " ").trim();
    }

    private static String decode(String value) {
        if (value == null) return "";
        return value.replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("\\u0026", "&").replace("\\/", "/");
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return "";
    }

    private static String firstMatch(Pattern pattern, String value) {
        Matcher matcher = pattern.matcher(value == null ? "" : value);
        return matcher.find() ? matcher.group() : "";
    }
}
