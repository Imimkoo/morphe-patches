/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.youtube.patches;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.morphe.extension.shared.sources.ExternalVideo;
import app.morphe.extension.shared.sources.PlaybackCandidate;
import app.morphe.extension.shared.sources.UnifiedVideoPage;
import app.morphe.extension.shared.sources.UnifiedVideoPlatform;
import app.morphe.extension.shared.spoof.IbrahimExternalSourceBridge;
import app.morphe.extension.youtube.shared.NavigationBar;

/**
 * First in-place Home catalog replacement.
 *
 * It installs a native Android feed view over YouTube's regular Home browse fragment,
 * not a WebView, browser tab, or external launcher. Feed discovery and image decoding
 * run off the main thread. Video playback is handed to the existing YouTube player via
 * the already validated carrier-response bridge.
 *
 * The server-rendered Home response is not mutated yet; the native overlay hides it while
 * this feature is active. A later milestone will replace these views with native YouTube
 * protobuf renderers once the current target app's renderer schema is mapped.
 */
@SuppressWarnings("unused")
public final class IbrahimUnifiedHomeFeed {
    private static final String HOME_BROWSE_ID = "FEwhat_to_watch";
    private static final String ROOT_TAG = "ibrahim_unified_home_feed";
    private static final String CARRIER_URL = "https://www.youtube.com/watch?v="
            + IbrahimExternalSourceBridge.CARRIER_VIDEO_ID;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IMAGES = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "Ibrahim-feed-image");
        thread.setDaemon(true);
        return thread;
    });

    private static final int PAGE_SIZE = 18;
    private static final int BLACK = Color.rgb(15, 15, 15);
    private static final int TEXT = Color.WHITE;
    private static final int MUTED = Color.rgb(170, 170, 170);

    private IbrahimUnifiedHomeFeed() {}

    /** Hook called after the regular YouTube browse fragment creates its root view. */
    public static void onBrowseView(NavigationBar.BrowsePage page, View pageView) {
        if (page == null || pageView == null) return;
        try {
            if (!HOME_BROWSE_ID.equals(page.patch_getBrowseId())) return;
            if (!(pageView instanceof ViewGroup)) {
                Toast.makeText(pageView.getContext(),
                        "Ibrahim: Home view type is not supported on this YouTube build",
                        Toast.LENGTH_LONG).show();
                return;
            }

            ViewGroup root = (ViewGroup) pageView;
            if (root.findViewWithTag(ROOT_TAG) != null) return;

            IbrahimHomeView feed = new IbrahimHomeView(root);
            feed.setTag(ROOT_TAG);
            root.addView(feed, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            feed.loadNextPage(true);
        } catch (Exception ex) {
            Toast.makeText(pageView.getContext(),
                    "Ibrahim Home: " + safeMessage(ex), Toast.LENGTH_LONG).show();
        }
    }

    private static final class IbrahimHomeView extends FrameLayout {
        private final LinearLayout rows;
        private final TextView status;
        private final ScrollView scroll;
        private final Map<String, String> nextTokens = new HashMap<>();
        private boolean hasNextPage = true;
        private boolean loading;

        IbrahimHomeView(ViewGroup parent) {
            super(parent.getContext());
            setBackgroundColor(BLACK);
            setClickable(true);
            setFocusable(true);

            scroll = new ScrollView(getContext());
            scroll.setFillViewport(true);
            scroll.setClipToPadding(false);

            rows = new LinearLayout(getContext());
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(dp(12), dp(8), dp(12), dp(20));
            scroll.addView(rows, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            addView(scroll, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));

            TextView header = text("فيديوهات من الإنترنت", 18, TEXT, true);
            header.setPadding(dp(4), dp(12), dp(4), dp(12));
            rows.addView(header);

            status = text("جارٍ تحميل الفيديوهات...", 14, MUTED, false);
            status.setGravity(Gravity.CENTER);
            status.setPadding(dp(8), dp(18), dp(8), dp(18));
            rows.addView(status);

            scroll.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) -> {
                View child = scroll.getChildAt(0);
                if (child == null || loading || !hasNextPage) return;
                int remaining = child.getHeight() - (scroll.getHeight() + y);
                if (remaining < dp(500)) loadNextPage(false);
            });
        }

        void loadNextPage(boolean firstPage) {
            if (loading || !hasNextPage) return;
            loading = true;
            status.setText(firstPage ? "جارٍ تحميل فيديوهات PeerTube..." : "جارٍ تحميل المزيد...");
            new Thread(() -> {
                try {
                    UnifiedVideoPage page = UnifiedVideoPlatform.getInstance()
                            .loadHomePage(new HashMap<>(nextTokens), PAGE_SIZE);
                    MAIN.post(() -> {
                        try {
                            nextTokens.clear();
                            nextTokens.putAll(page.getNextPageTokens());
                            hasNextPage = page.hasNextPage();
                            if (page.getVideos().isEmpty() && rows.getChildCount() <= 2) {
                                status.setText("لا توجد فيديوهات عامة متاحة حاليًا من المصدر.");
                            } else {
                                status.setText(hasNextPage ? "اسحب لأسفل لتحميل المزيد" : "نهاية الفيديوهات المتاحة");
                                for (ExternalVideo video : page.getVideos()) addVideoCard(video);
                            }
                        } finally {
                            loading = false;
                        }
                    });
                } catch (Exception ex) {
                    MAIN.post(() -> {
                        loading = false;
                        status.setText("تعذر تحميل المصدر: " + safeMessage(ex));
                    });
                }
            }, "Ibrahim-home-feed").start();
        }

        private void addVideoCard(ExternalVideo video) {
            LinearLayout card = new LinearLayout(getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(0, dp(5), 0, dp(18));

            FrameLayout thumbnailFrame = new FrameLayout(getContext());
            GradientDrawable thumbnailShape = new GradientDrawable();
            thumbnailShape.setColor(Color.rgb(40, 40, 40));
            thumbnailShape.setCornerRadius(dp(10));
            thumbnailFrame.setBackground(thumbnailShape);
            thumbnailFrame.setClipToOutline(true);

            ImageView thumbnail = new ImageView(getContext());
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackgroundColor(Color.rgb(35, 35, 35));
            thumbnailFrame.addView(thumbnail, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(205)
            ));

            TextView duration = text(formatDuration(video.getDurationMs()), 12, TEXT, true);
            duration.setBackground(roundBackground(Color.argb(210, 0, 0, 0), 5));
            duration.setPadding(dp(6), dp(3), dp(6), dp(3));
            FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END
            );
            durationParams.setMargins(0, 0, dp(8), dp(8));
            thumbnailFrame.addView(duration, durationParams);

            card.addView(thumbnailFrame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(205)
            ));

            TextView title = text(video.getTitle(), 16, TEXT, true);
            title.setMaxLines(2);
            title.setPadding(dp(2), dp(9), dp(2), dp(2));
            card.addView(title);

            String creator = video.getCreator().isEmpty() ? video.getSourceId() : video.getCreator();
            TextView byline = text(creator + "  •  " + video.getSourceId(), 13, MUTED, false);
            byline.setMaxLines(1);
            byline.setPadding(dp(2), dp(4), dp(2), 0);
            card.addView(byline);

            card.setOnClickListener(view -> openVideo(video));
            rows.addView(card, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            loadThumbnail(video.getThumbnailUrl(), thumbnail);
        }

        private void loadThumbnail(String url, ImageView target) {
            if (url == null || url.trim().isEmpty()) return;
            IMAGES.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    URI uri = URI.create(url);
                    if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) return;
                    connection = (HttpURLConnection) uri.toURL().openConnection();
                    connection.setConnectTimeout(7000);
                    connection.setReadTimeout(9000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("User-Agent", "IbrahimUnifiedVideo/0.1");
                    try (InputStream stream = connection.getInputStream()) {
                        Bitmap bitmap = BitmapFactory.decodeStream(stream);
                        if (bitmap != null) MAIN.post(() -> target.setImageBitmap(bitmap));
                    }
                } catch (Exception ignored) {
                    // Keep the neutral thumbnail placeholder if an image is unavailable.
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        private void openVideo(ExternalVideo video) {
            Toast.makeText(getContext(), "جارٍ تجهيز الفيديو...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    List<PlaybackCandidate> candidates =
                            UnifiedVideoPlatform.getInstance().resolve(video);
                    PlaybackCandidate selected = candidates.stream()
                            .filter(candidate -> candidate.getKind() == PlaybackCandidate.Kind.PROGRESSIVE)
                            .filter(candidate -> candidate.getUrl() != null)
                            .max((a, b) -> Long.compare(
                                    (long) a.getWidth() * a.getHeight(),
                                    (long) b.getWidth() * b.getHeight()
                            ))
                            .orElse(null);

                    if (selected == null) {
                        MAIN.post(() -> Toast.makeText(getContext(),
                                "هذا الفيديو لا يوفر رابط MP4 عامًا متوافقًا مع المشغل حاليًا.",
                                Toast.LENGTH_LONG).show());
                        return;
                    }

                    IbrahimExternalSourceBridge.registerExternalStream(
                            video.getTitle(), selected.getUrl(),
                            selected.getWidth(), selected.getHeight(),
                            video.getDurationMs(), 0L
                    );
                    MAIN.post(() -> {
                        if (!LoadVideoPatch.openUrl(CARRIER_URL, true)) {
                            IbrahimExternalSourceBridge.clear();
                            Toast.makeText(getContext(),
                                    "تعذر فتح مشغل YouTube لهذا الفيديو.",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (Exception ex) {
                    MAIN.post(() -> Toast.makeText(getContext(),
                            "تعذر تشغيل الفيديو: " + safeMessage(ex),
                            Toast.LENGTH_LONG).show());
                }
            }, "Ibrahim-video-resolver").start();
        }

        private int dp(int value) {
            return Math.round(value * getResources().getDisplayMetrics().density);
        }
    }

    private static TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextViewHolder(value, size, color, bold).create();
        return view;
    }

    private static final class TextViewHolder {
        final String value;
        final int size;
        final int color;
        final boolean bold;

        TextViewHolder(String value, int size, int color, boolean bold) {
            this.value = value;
            this.size = size;
            this.color = color;
            this.bold = bold;
        }

        TextView create() {
            TextView view = new TextViewHolderView().view;
            view.setText(value);
            view.setTextSize(size);
            view.setTextColor(color);
            if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            view.setGravity(Gravity.CENTER_VERTICAL);
            return view;
        }
    }

    private static final class TextViewHolderView {
        final TextView view = new TextView(HolderContext.get());
    }

    /**
     * Created only from a TextView factory invoked on the UI thread.
     * The context is set for the duration of that factory call.
     */
    private static final class HolderContext {
        private static final ThreadLocal<android.content.Context> context = new ThreadLocal<>();
        static android.content.Context get() {
            android.content.Context value = context.get();
            if (value == null) throw new IllegalStateException("Text view context is not set");
            return value;
        }
    }

    private static GradientDrawable roundBackground(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusDp * 2f);
        return drawable;
    }

    private static String formatDuration(long durationMs) {
        if (durationMs <= 0L) return "";
        long seconds = durationMs / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long remaining = seconds % 60L;
        return hours > 0
                ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, remaining)
                : String.format(java.util.Locale.ROOT, "%d:%02d", minutes, remaining);
    }

    private static String safeMessage(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.trim().isEmpty() ? ex.getClass().getSimpleName() : message;
    }
}
