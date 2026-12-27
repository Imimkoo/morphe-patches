package app.morphe.extension.youtube.patches.adult;

import com.google.protobuf.ByteString;
import com.google.protobuf.MessageLite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.UnifiedAdultVideoPage;
import app.morphe.extension.shared.innertube.BrowseResponseOuterClass;
import app.morphe.extension.shared.innertube.queue.PlaylistQueueRenderer;
import app.morphe.extension.youtube.innertube.AdultFeedOuterClass;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass;
import app.morphe.extension.youtube.innertube.NextResponseOuterClass;
import app.morphe.extension.youtube.patches.utils.ElementTemplate;
import app.morphe.extension.youtube.shared.NavigationBar;

/**
 * Replaces the selected Home/Search section list with normalized provider cards.
 * Cards are cloned from a genuine response template so Litho receives a native renderer shape.
 */
@SuppressWarnings("unused")
public final class AdultBrowseResponseBridge {
    private static final ElementTemplate CARD_TEMPLATE =
            new ElementTemplate("lockup.e", null, 413471385, 4, 6);
    private static final int MAX_FEED_ITEMS = 36;

    private AdultBrowseResponseBridge() {}

    public static void rewriteBrowse(AdultResponsePayloadInterface wrapper) {
        if (wrapper == null) return;

        /*
         * Search may use a distinct top-level protobuf while sharing the native response
         * parcel adapter on some targets. Only attempt that shape while the search UI is active.
         * If it does not match, keep the original response; never substitute Home results into Search.
         */
        if (NavigationBar.isSearchBarActive()) {
            rewriteSearchIfAvailable(wrapper);
            return;
        }

        // Never replace channel pages, playlists, history, subscriptions, or other Browse pages.
        if (NavigationBar.NavigationButton.getSelectedNavigationButton()
                != NavigationBar.NavigationButton.HOME
                || NavigationBar.isBackButtonVisible()) {
            return;
        }

        try {
            MessageLite payload = wrapper.patch_getAdultResponsePayload();
            if (payload == null) return;
            BrowseResponseOuterClass.BrowseResponse response =
                    BrowseResponseOuterClass.BrowseResponse.parseFrom(payload.toByteArray());
            BrowseResponseOuterClass.BrowseResponse.Builder updated = response.toBuilder();
            boolean changed = false;

            if (response.hasContents()) {
                BrowseResponseOuterClass.PageContents page =
                        rewriteSelectedTab(response.getContents(), false);
                if (page != response.getContents()) {
                    updated.setContents(page);
                    changed = true;
                }
            }
            if (response.hasContinuationContents()) {
                BrowseResponseOuterClass.PageContents page =
                        rewritePage(response.getContinuationContents(), false);
                if (page != response.getContinuationContents()) {
                    updated.setContinuationContents(page);
                    changed = true;
                }
            }
            if (changed) wrapper.patch_setAdultResponsePayload(updated.build());
        } catch (Exception ignored) {
            // Leave the original YouTube response intact if a server AB test changes its shape.
        }
    }

    public static void rewriteSearch(AdultResponsePayloadInterface wrapper) {
        rewriteSearchIfAvailable(wrapper);
    }

    private static boolean rewriteSearchIfAvailable(AdultResponsePayloadInterface wrapper) {
        try {
            MessageLite payload = wrapper.patch_getAdultResponsePayload();
            if (payload == null) return false;

            String query = NavigationBar.getCurrentSearchQuery();
            if (query == null || query.trim().isEmpty()) return false;
            String normalizedQuery = query.trim();

            // A continuation response uses BrowseResponse.continuationContents. Do not restart
            // SearchResponse from page one when YouTube requests the next page.
            BrowseResponseOuterClass.BrowseResponse continuation =
                    BrowseResponseOuterClass.BrowseResponse.parseFrom(payload.toByteArray());
            if (continuation.hasContinuationContents()) {
                UnifiedAdultVideoPage results = AdultUnifiedPlatform.getInstance()
                        .searchContinuation(normalizedQuery, MAX_FEED_ITEMS);
                BrowseResponseOuterClass.PageContents page =
                        buildPage(continuation.getContinuationContents(), results.getVideos());
                if (page == null) page = BrowseResponseOuterClass.PageContents.newBuilder().build();
                wrapper.patch_setAdultResponsePayload(continuation.toBuilder()
                        .setContinuationContents(page).build());
                return true;
            }

            BrowseResponseOuterClass.SearchResponse response =
                    BrowseResponseOuterClass.SearchResponse.parseFrom(payload.toByteArray());
            if (!response.hasContents()) return false;

            UnifiedAdultVideoPage results = AdultUnifiedPlatform.getInstance()
                    .searchInitial(normalizedQuery, MAX_FEED_ITEMS);
            BrowseResponseOuterClass.PageContents page =
                    buildPage(response.getContents(), results.getVideos());
            if (page == null) page = BrowseResponseOuterClass.PageContents.newBuilder().build();

            wrapper.patch_setAdultResponsePayload(response.toBuilder().setContents(page).build());
            return true;
        } catch (Exception ignored) {
            // A failed provider or protobuf shape must not crash Search or replace native results.
            return false;
        }
    }

    private static BrowseResponseOuterClass.PageContents rewriteSelectedTab(
            BrowseResponseOuterClass.PageContents page, boolean search) throws Exception {
        UnifiedAdultVideoPage results = AdultUnifiedPlatform.getInstance()
                .loadHomeInitial(MAX_FEED_ITEMS);

        if (page.hasSingleColumnBrowseResultsRenderer()) {
            BrowseResponseOuterClass.TabbedResults tabs = page.getSingleColumnBrowseResultsRenderer();
            BrowseResponseOuterClass.TabbedResults.Builder updated = tabs.toBuilder();
            int selected = -1;
            for (int i = 0; i < tabs.getTabsCount(); i++) {
                if (tabs.getTabs(i).getTabRenderer().getSelected()) {
                    selected = i;
                    break;
                }
            }
            if (selected < 0 && tabs.getTabsCount() > 0) selected = 0;
            if (selected >= 0 && tabs.getTabs(selected).getTabRenderer().hasContent()) {
                BrowseResponseOuterClass.BrowseTab tab = tabs.getTabs(selected);
                BrowseResponseOuterClass.PageContents content =
                        buildPage(tab.getTabRenderer().getContent(), results.getVideos());
                if (content != null) {
                    updated.setTabs(selected, tab.toBuilder().setTabRenderer(
                            tab.getTabRenderer().toBuilder().setContent(content)).build());
                    return page.toBuilder().setSingleColumnBrowseResultsRenderer(updated).build();
                }
            }
        }
        BrowseResponseOuterClass.PageContents direct = buildPage(page, results.getVideos());
        return direct == null ? BrowseResponseOuterClass.PageContents.newBuilder().build() : direct;
    }

    private static BrowseResponseOuterClass.PageContents rewritePage(
            BrowseResponseOuterClass.PageContents page, boolean search) throws Exception {
        UnifiedAdultVideoPage results = AdultUnifiedPlatform.getInstance()
                .loadHomeContinuation(MAX_FEED_ITEMS);
        BrowseResponseOuterClass.PageContents rewritten = buildPage(page, results.getVideos());
        return rewritten == null ? BrowseResponseOuterClass.PageContents.newBuilder().build() : rewritten;
    }

    private static BrowseResponseOuterClass.PageContents buildPage(
            BrowseResponseOuterClass.PageContents page, List<AdultVideo> videos) throws Exception {
        if (page == null) return null;
        if (!page.hasSectionListRenderer()) return null;

        AdultFeedOuterClass.AdultSectionListRenderer current =
                AdultFeedOuterClass.AdultSectionListRenderer.parseFrom(
                        page.getSectionListRenderer());
        if (videos == null || videos.isEmpty()) {
            return clearVideoSectionList(page);
        }

        FeedCardLayoutOuterClass.Element template = findCardTemplate(current);
        if (template == null) return clearVideoSectionList(page);

        AdultFeedOuterClass.AdultItemSectionRenderer.Builder items =
                AdultFeedOuterClass.AdultItemSectionRenderer.newBuilder();
        int added = 0;
        for (AdultVideo video : videos) {
            if (video == null || added >= MAX_FEED_ITEMS) break;
            String internalId = AdultVideoIdRegistry.getOrCreate(video);
            FeedCardLayoutOuterClass.Element card = buildCard(template, video, internalId);
            if (card == null) continue;

            NextResponseOuterClass.NewElement newElement =
                    NextResponseOuterClass.NewElement.parseFrom(card.toByteArray());
            NextResponseOuterClass.ElementRenderer elementRenderer =
                    NextResponseOuterClass.ElementRenderer.newBuilder()
                            .setNewElement(newElement).build();
            AdultFeedOuterClass.AdultTertiaryContents tertiary =
                    AdultFeedOuterClass.AdultTertiaryContents.newBuilder()
                            .setElementRenderer(elementRenderer.toByteString()).build();
            items.addTertiaryContents(tertiary);
            added++;
        }
        if (added == 0) return clearVideoSectionList(page);

        AdultFeedOuterClass.AdultSectionContents section =
                AdultFeedOuterClass.AdultSectionContents.newBuilder()
                        .setItemSectionRenderer(items.build().toByteString()).build();
        AdultFeedOuterClass.AdultSectionListRenderer replacement =
                AdultFeedOuterClass.AdultSectionListRenderer.newBuilder()
                        .addContents(section).build();
        return page.toBuilder().setSectionListRenderer(replacement.toByteString()).build();
    }

    private static BrowseResponseOuterClass.PageContents clearVideoSectionList(
            BrowseResponseOuterClass.PageContents page) {
        AdultFeedOuterClass.AdultSectionListRenderer empty =
                AdultFeedOuterClass.AdultSectionListRenderer.newBuilder().build();
        return page.toBuilder().setSectionListRenderer(empty.toByteString()).build();
    }

    @Nullable
    static FeedCardLayoutOuterClass.Element findCardTemplate(
            AdultFeedOuterClass.AdultSectionListRenderer sectionList) {
        for (AdultFeedOuterClass.AdultSectionContents section : sectionList.getContentsList()) {
            if (section.getItemSectionRenderer().isEmpty()) continue;
            try {
                AdultFeedOuterClass.AdultItemSectionRenderer itemSection =
                        AdultFeedOuterClass.AdultItemSectionRenderer.parseFrom(
                                section.getItemSectionRenderer());
                for (AdultFeedOuterClass.AdultTertiaryContents item : itemSection.getTertiaryContentsList()) {
                    NextResponseOuterClass.ElementRenderer renderer =
                            NextResponseOuterClass.ElementRenderer.parseFrom(item.getElementRenderer());
                    FeedCardLayoutOuterClass.Element candidate =
                            FeedCardLayoutOuterClass.Element.parseFrom(
                                    renderer.getNewElement().toByteArray());
                    if (candidate.hasType() && candidate.getType().hasComponentType()
                            && candidate.getType().getComponentType().hasModel()) {
                        FeedCardLayoutOuterClass.ElementModel model =
                                candidate.getType().getComponentType().getModel();
                        if (model.hasLockupModel() || model.hasVideoWithContextModel()) {
                            if (model.hasLockupModel()) {
                                return candidate;
                            }
                            CARD_TEMPLATE.onElement(
                                    candidate.getType().getComponentType().getTemplateConfig()
                                            .getUriTemplateConfig().getUri(),
                                    candidate.getType().getComponentType().getSubscriptionConfig());
                            return candidate;
                        }
                    }
                }
            } catch (Exception ignored) { }
        }
        return null;
    }

    /**
     * Finds a native Lockup/classic video card in the related-items section of a Next response.
     * The same element model and template configuration are used by the Home/Search card bridge.
     */
    @Nullable
    static FeedCardLayoutOuterClass.Element findNextCardTemplate(
            NextResponseOuterClass.ItemSectionRenderer itemSection) {
        if (itemSection == null) return null;
        for (NextResponseOuterClass.TertiaryContents item : itemSection.getTertiaryContentsList()) {
            if (!item.hasElementRenderer() || !item.getElementRenderer().hasNewElement()) continue;
            try {
                FeedCardLayoutOuterClass.Element candidate =
                        FeedCardLayoutOuterClass.Element.parseFrom(
                                item.getElementRenderer().getNewElement().toByteArray());
                if (!candidate.hasType() || !candidate.getType().hasComponentType()
                        || !candidate.getType().getComponentType().hasModel()) {
                    continue;
                }

                FeedCardLayoutOuterClass.ComponentType component =
                        candidate.getType().getComponentType();
                FeedCardLayoutOuterClass.ElementModel model = component.getModel();
                if (model.hasLockupModel()) {
                    return candidate;
                }
                if (model.hasVideoWithContextModel()
                        && component.hasTemplateConfig()
                        && component.getTemplateConfig().hasUriTemplateConfig()) {
                    CARD_TEMPLATE.onElement(
                            component.getTemplateConfig().getUriTemplateConfig().getUri(),
                            component.getSubscriptionConfig());
                    return candidate;
                }
            } catch (Exception ignored) {
                // A changed renderer shape must leave the native related list untouched.
            }
        }
        return null;
    }

    @Nullable
    static FeedCardLayoutOuterClass.Element buildCard(
            FeedCardLayoutOuterClass.Element template, AdultVideo video, String internalId) {
        try {
            FeedCardLayoutOuterClass.ComponentType component =
                    template.getType().getComponentType();
            FeedCardLayoutOuterClass.LockupModel lockup;
            String templateUri;
            if (component.getModel().hasLockupModel()) {
                lockup = component.getModel().getLockupModel();
                templateUri = component.getTemplateConfig().getUriTemplateConfig().getUri();
            } else if (component.getModel().hasVideoWithContextModel()) {
                templateUri = CARD_TEMPLATE.getUri();
                if (templateUri == null) return null;
                lockup = buildFromClassic(
                        component.getModel().getVideoWithContextModel(), video, internalId);
                if (lockup == null) return null;
            } else {
                return null;
            }
            lockup = updateLockup(lockup, video, internalId);
            FeedCardLayoutOuterClass.ComponentType.Builder updatedComponent =
                    component.toBuilder()
                            .setTemplateConfig(ElementTemplate.templateConfig(templateUri))
                            .setModel(FeedCardLayoutOuterClass.ElementModel.newBuilder()
                                    .setLockupModel(lockup));
            if (templateUri.startsWith("lockup.")) {
                updatedComponent.setSubscriptionConfig(CARD_TEMPLATE.subscriptionConfig(
                        component.getSubscriptionConfig()));
            }
            return template.toBuilder().setType(template.getType().toBuilder()
                    .setComponentType(updatedComponent)).build();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static FeedCardLayoutOuterClass.LockupModel buildFromClassic(
            FeedCardLayoutOuterClass.VideoWithContextModel classic,
            AdultVideo video, String internalId) {
        FeedCardLayoutOuterClass.LockupViewModel viewModel =
                createLockupViewModel(null, video, internalId);
        return FeedCardLayoutOuterClass.LockupModel.newBuilder()
                .setViewModel(FeedCardLayoutOuterClass.LockupViewModelHolder.newBuilder()
                        .setLockupViewModel(viewModel))
                .setContext(classic.getContext())
                .setEnvironment(classic.getEnvironment())
                .setPadding(FeedCardLayoutOuterClass.LockupPadding.newBuilder()
                        .setStart(12f).setEnd(12f).setTop(8f).setBottom(8f))
                .build();
    }

    private static FeedCardLayoutOuterClass.LockupModel updateLockup(
            FeedCardLayoutOuterClass.LockupModel original, AdultVideo video, String internalId) {
        FeedCardLayoutOuterClass.LockupViewModelHolder holder = original.getViewModel();
        FeedCardLayoutOuterClass.LockupViewModel base = holder.hasLockupViewModel()
                ? holder.getLockupViewModel() : null;
        FeedCardLayoutOuterClass.LockupViewModel updated =
                createLockupViewModel(base, video, internalId);
        return original.toBuilder().setViewModel(holder.toBuilder()
                .setLockupViewModel(updated)).build();
    }

    private static FeedCardLayoutOuterClass.LockupViewModel createLockupViewModel(
            @Nullable FeedCardLayoutOuterClass.LockupViewModel original,
            AdultVideo video, String internalId) {
        ByteString thumbnail = makeThumbnail(video.getThumbnailUrl());
        FeedCardLayoutOuterClass.ContentImage image =
                FeedCardLayoutOuterClass.ContentImage.newBuilder()
                        .setThumbnailViewModel(FeedCardLayoutOuterClass.ThumbnailViewModel.newBuilder()
                                .setImage(thumbnail)).build();

        FeedCardLayoutOuterClass.AttributedText title =
                FeedCardLayoutOuterClass.AttributedText.newBuilder()
                        .setContent(video.getTitle()).build();
        FeedCardLayoutOuterClass.MetadataRow creatorRow =
                FeedCardLayoutOuterClass.MetadataRow.newBuilder()
                        .addMetadataParts(FeedCardLayoutOuterClass.MetadataPart.newBuilder()
                                .setText(FeedCardLayoutOuterClass.AttributedText.newBuilder()
                                        .setContent(video.getCreator().isEmpty()
                                                ? video.getSourceId() : video.getCreator())))
                        .addMetadataParts(FeedCardLayoutOuterClass.MetadataPart.newBuilder()
                                .setText(FeedCardLayoutOuterClass.AttributedText.newBuilder()
                                        .setContent(video.getSourceId()))).build();
        FeedCardLayoutOuterClass.ContentMetadata metadata =
                FeedCardLayoutOuterClass.ContentMetadata.newBuilder()
                        .setContentMetadataViewModel(
                                FeedCardLayoutOuterClass.ContentMetadataViewModel.newBuilder()
                                        .addMetadataRows(creatorRow).setDelimiter(" · ")).build();
        FeedCardLayoutOuterClass.LockupMetadata lockupMetadata =
                FeedCardLayoutOuterClass.LockupMetadata.newBuilder()
                        .setLockupMetadataViewModel(
                                FeedCardLayoutOuterClass.LockupMetadataViewModel.newBuilder()
                                        .setTitle(title.toByteString()).setMetadata(metadata)).build();

        FeedCardLayoutOuterClass.InnertubeCommandHolder command =
                FeedCardLayoutOuterClass.InnertubeCommandHolder.newBuilder()
                        .setInnertubeCommand(FeedCardLayoutOuterClass.InnertubeCommand.newBuilder()
                                .setWatchEndpoint(FeedCardLayoutOuterClass.WatchEndpoint.newBuilder()
                                        .setVideoId(internalId))).build();
        FeedCardLayoutOuterClass.RendererContext context =
                FeedCardLayoutOuterClass.RendererContext.newBuilder()
                        .setAccessibilityContext(FeedCardLayoutOuterClass.AccessibilityContext.newBuilder()
                                .setLabel(video.getTitle()))
                        .setCommandContext(FeedCardLayoutOuterClass.CommandContext.newBuilder()
                                .setOnTap(command.toByteString())).build();

        FeedCardLayoutOuterClass.LockupViewModel.Builder builder =
                original == null ? FeedCardLayoutOuterClass.LockupViewModel.newBuilder()
                        : original.toBuilder();
        return builder.setContentImage(image).setMetadata(lockupMetadata)
                .setContentId(internalId).setContentType(1).setRendererContext(context).build();
    }

    private static ByteString makeThumbnail(String url) {
        if (url == null || url.isEmpty()) return ByteString.EMPTY;
        PlaylistQueueRenderer.Thumbnails thumbnails =
                PlaylistQueueRenderer.Thumbnails.newBuilder()
                        .addImages(PlaylistQueueRenderer.Thumbnail.newBuilder()
                                .setUrl(url).setWidth(1280).setHeight(720)).build();
        return thumbnails.toByteString();
    }
}
