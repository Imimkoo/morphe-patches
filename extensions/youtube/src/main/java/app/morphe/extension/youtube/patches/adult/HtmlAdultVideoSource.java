package app.morphe.extension.youtube.patches.adult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.AdultVideoPage;
import app.morphe.extension.shared.adult.AdultVideoSource;

/** Public-page adapter. It never submits credentials or solves provider challenges. */
final class HtmlAdultVideoSource implements AdultVideoSource {
    static final class Profile {
        final String id;
        final String name;
        final String domain;
        final String homePath;
        final String searchPrefix;
        final String searchSuffix;
        final String mediaDomain;
        final Pattern videoPath;

        Profile(String id, String name, String domain, String home, String prefix,
                String suffix, String videoRegex, String cdn) {
            this.id = id;
            this.name = name;
            this.domain = domain;
            homePath = home;
            searchPrefix = prefix;
            searchSuffix = suffix;
            videoPath = Pattern.compile(videoRegex, Pattern.CASE_INSENSITIVE);
            mediaDomain = cdn;
        }
    }

    private final Profile profile;

    HtmlAdultVideoSource(Profile profile) {
        this.profile = profile;
    }

    @Override public String getSourceId() { return profile.id; }
    @Override public String getDisplayName() { return profile.name; }

    @Override
    public Capabilities getCapabilities() {
        return new Capabilities(true, true, false, false, false, true, true, false);
    }

    @Override
    public AdultVideoPage getHomePage(String token, int size) throws Exception {
        String currentPage = page(token);
        String address = "https://" + profile.domain + profile.homePath;
        if (!"1".equals(currentPage)) address += pageSuffix(address, currentPage);
        return listing(address, size, currentPage);
    }

    @Override
    public AdultVideoPage search(String query, String token, int size) throws Exception {
        if (query == null || query.trim().isEmpty()) return getHomePage(token, size);
        String encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name());
        String currentPage = page(token);
        String address = "https://" + profile.domain
                + profile.searchPrefix + encoded + profile.searchSuffix;
        if (!"1".equals(currentPage)) address += pageSuffix(address, currentPage);
        return listing(address, size, currentPage);
    }

    private AdultVideoPage listing(String address, int size, String currentPage) throws Exception {
        AdultSourceHttp.Response response =
                AdultSourceHttp.get(address, profile.domain, "https://" + profile.domain + "/");
        if (response.status < 200 || response.status >= 300) {
            throw new IllegalStateException(profile.name + " returned HTTP " + response.status);
        }

        List<AdultHtmlParser.Card> cards = AdultHtmlParser.parseCards(
                response.body, response.finalUrl, profile.id, profile.videoPath, profile.domain);
        List<AdultVideo> videos = new ArrayList<>();
        int limit = Math.max(1, Math.min(50, size));
        for (AdultHtmlParser.Card card : cards) {
            videos.add(card.video);
            if (videos.size() >= limit) break;
        }
        boolean more = videos.size() >= limit;
        String next = more ? Integer.toString(Integer.parseInt(currentPage) + 1) : "";
        return new AdultVideoPage(videos, next, more);
    }

    @Override
    public List<AdultStreamCandidate> resolve(AdultVideo video) throws Exception {
        if (video == null || !profile.id.equals(video.getSourceId())) return new ArrayList<>();

        AdultSourceHttp.Response page = AdultSourceHttp.get(
                video.getCanonicalUrl(), profile.domain, "https://" + profile.domain + "/");
        if (page.status < 200 || page.status >= 300) {
            throw new IllegalStateException(profile.name + " video page returned HTTP " + page.status);
        }

        List<AdultStreamCandidate> streams = AdultHtmlParser.parseStreams(
                page.body, page.finalUrl, profile.mediaDomain, page.finalUrl);

        /*
         * Eporner exposes its format list through a public JSON endpoint referenced by a page hash.
         * Use HTTPS only; if this endpoint changes or is unavailable, return no stream rather than
         * inventing a URL or falling back to an embed.
         */
        if (streams.isEmpty() && "spankbang".equals(profile.id)) {
            String streamKey = AdultHtmlParser.spankbangStreamKey(page.body);
            if (!streamKey.isEmpty()) {
                String form = "id=" + URLEncoder.encode(streamKey, StandardCharsets.UTF_8.name())
                        + "&data=0";
                String apiAddress = "https://" + profile.domain + "/api/videos/stream";
                AdultSourceHttp.Response api = AdultSourceHttp.postForm(
                        apiAddress, profile.domain, page.finalUrl, form);
                if (api.status >= 200 && api.status < 300) {
                    streams = AdultHtmlParser.parseStreams(
                            api.body, api.finalUrl, profile.mediaDomain, page.finalUrl);
                }
            }
        }

        if (streams.isEmpty() && "eporner".equals(profile.id)) {
            String hash = AdultHtmlParser.epornerHash(page.body);
            String token = AdultHtmlParser.epornerHashToken(hash);
            if (!token.isEmpty()) {
                String videoId = URLEncoder.encode(video.getSourceVideoId(), StandardCharsets.UTF_8.name());
                String host = profile.domain.startsWith("www.") ? profile.domain : "www." + profile.domain;
                String apiAddress = "https://" + host + "/xhr/video/" + videoId
                        + "?hash=" + token + "&device=generic&domain=" + host + "&fallback=false";
                AdultSourceHttp.Response api = AdultSourceHttp.get(
                        apiAddress, profile.domain, page.finalUrl);
                if (api.status >= 200 && api.status < 300) {
                    streams = AdultHtmlParser.parseStreams(
                            api.body, api.finalUrl, profile.mediaDomain, page.finalUrl);
                }
            }
        }
        return streams;
    }

    private static String page(String token) {
        return token != null && token.matches("[1-9][0-9]{0,4}") ? token : "1";
    }

    private static String pageSuffix(String address, String token) {
        return (address.contains("?") ? "&" : "?") + "page=" + page(token);
    }
}
