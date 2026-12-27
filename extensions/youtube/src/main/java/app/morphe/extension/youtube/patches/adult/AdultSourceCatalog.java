package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.adult.AdultSourceRegistry;
import app.morphe.extension.shared.adult.AdultVideoSource;

/** Initial public-page providers. They are active as experimental sources, not certified feeds. */
public final class AdultSourceCatalog {
    private AdultSourceCatalog() {}

    public static List<AdultVideoSource> createInitialAdapters() {
        List<AdultVideoSource> providers = new ArrayList<>();
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "pornhub", "Pornhub", "pornhub.com", "/video",
                "/video/search?search=", "", "/view_video\\.php\\?viewkey=[A-Za-z0-9]+",
                "phncdn.com")));
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "xvideos", "XVideos", "xvideos.com", "/", "/?k=", "",
                "/video(?:[0-9]+|\\.[A-Za-z0-9]+)/[^/?#]+", "xvideos-cdn.com")));
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "xnxx", "XNXX", "xnxx.com", "/", "/search/", "",
                "/video-[^/]+/[^/?#]+", "xnxx-cdn.com")));
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "xhamster", "xHamster", "xhamster.com", "/videos", "/search/", "",
                "/videos/[^/?#]+", "xhcdn.com")));
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "spankbang", "SpankBang", "spankbang.com", "/", "/s/", "/",
                "/[a-z0-9]+/(?:video|play)/[^?#]*", "sb-cd.com")));
        providers.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile(
                "eporner", "Eporner", "eporner.com", "/", "/search/", "/",
                "/(?:hd-porn/[^/]+/[^/?#]+|video-[^/]+/[^/?#]+|embed/[^/?#]+)",
                "epornercdn.com")));
        return Collections.unmodifiableList(providers);
    }

    public static void registerCandidates(AdultSourceRegistry registry) {
        if (registry == null) throw new IllegalArgumentException("Registry required");
        for (AdultVideoSource source : createInitialAdapters()) {
            registry.register(source, AdultSourceRegistry.Status.EXPERIMENTAL,
                    "Public HTML/JSON adapter. No login, cookies, challenge solving or DRM bypass. "
                            + "Live provider behavior has not been certified.");
        }
    }

    public static List<String> referenceOnlyProviders() {
        List<String> names = new ArrayList<>();
        Collections.addAll(names, "YouPorn", "RedTube", "Tube8", "Thumbzilla", "91porn",
                "91porna", "HQPorner", "Porntrex", "YouJizz", "Beeg", "Jable", "MissAV",
                "Bellesa", "RedGifs", "ThisVid", "Motherless", "TNAFlix", "EMPFlix");
        return Collections.unmodifiableList(names);
    }
}
