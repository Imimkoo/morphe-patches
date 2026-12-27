package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.UnifiedAdultVideoPage;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass;
import app.morphe.extension.youtube.innertube.NextResponseOuterClass;

/**
 * Replaces only the native related-items section of a YouTube Next response.
 * Original response content is retained whenever the expected section or card template is absent.
 */
@SuppressWarnings({"unused", "rawtypes", "unchecked"})
public final class AdultNextResponseBridge {
    private static final int MAX_RELATED_ITEMS = 24;
    private static final String RELATED_SECTION_ID = "related-items";

    private AdultNextResponseBridge() {}

    /**
     * The target parser returns the parsed NextResponse secondary-contents list. Keeping the
     * signature as List allows the patch to remain independent of YouTube's obfuscated wrapper.
     */
    public static List rewrite(List original) {
        if (original == null || original.isEmpty()) return original;

        try {
            int relatedIndex = findRelatedSection(original);
            if (relatedIndex < 0) return original;

            NextResponseOuterClass.SecondaryContents relatedContents =
                    (NextResponseOuterClass.SecondaryContents) original.get(relatedIndex);
            NextResponseOuterClass.ItemSectionRenderer originalSection =
                    relatedContents.getItemSectionRenderer();
            if (alreadyContainsIbrahimCard(originalSection)) return original;

            FeedCardLayoutOuterClass.Element template =
                    AdultBrowseResponseBridge.findNextCardTemplate(originalSection);
            if (template == null) return clearRelatedItems(original, relatedIndex);

            UnifiedAdultVideoPage page = AdultUnifiedPlatform.getInstance()
                    .loadRelatedInitial(MAX_RELATED_ITEMS);
            if (page == null || page.getVideos().isEmpty()) {
                return clearRelatedItems(original, relatedIndex);
            }

            return rewriteRelatedItems(original, relatedIndex, template, page.getVideos());
        } catch (Exception ignored) {
            // Unknown response AB tests or malformed provider data must not break the watch page.
            return original;
        }
    }

    /**
     * Builds a replacement related section from a native YouTube card template. Package visibility
     * allows deterministic fixture tests without performing provider network requests.
     */
    static List rewriteRelatedItems(
            List original, int relatedIndex, FeedCardLayoutOuterClass.Element template,
            List<AdultVideo> videos) throws Exception {
        if (original == null || relatedIndex < 0 || relatedIndex >= original.size()) {
            return original;
        }
        Object value = original.get(relatedIndex);
        if (!(value instanceof NextResponseOuterClass.SecondaryContents)) return original;

        NextResponseOuterClass.SecondaryContents relatedContents =
                (NextResponseOuterClass.SecondaryContents) value;
        if (!relatedContents.hasItemSectionRenderer()
                || !RELATED_SECTION_ID.equals(
                        relatedContents.getItemSectionRenderer().getSectionIdentifier())) {
            return original;
        }
        NextResponseOuterClass.ItemSectionRenderer originalSection =
                relatedContents.getItemSectionRenderer();
        if (alreadyContainsIbrahimCard(originalSection)) return original;
        if (template == null || videos == null || videos.isEmpty()) {
            return clearRelatedItems(original, relatedIndex);
        }

        NextResponseOuterClass.ItemSectionRenderer.Builder replacement =
                originalSection.toBuilder().clearTertiaryContents();
        int added = 0;
        for (AdultVideo video : videos) {
            if (video == null || added >= MAX_RELATED_ITEMS) break;

            String internalId = AdultVideoIdRegistry.getOrCreate(video);
            FeedCardLayoutOuterClass.Element card =
                    AdultBrowseResponseBridge.buildCard(template, video, internalId);
            if (card == null) continue;

            NextResponseOuterClass.NewElement newElement =
                    NextResponseOuterClass.NewElement.parseFrom(card.toByteArray());
            NextResponseOuterClass.ElementRenderer renderer =
                    NextResponseOuterClass.ElementRenderer.newBuilder()
                            .setNewElement(newElement).build();
            replacement.addTertiaryContents(
                    NextResponseOuterClass.TertiaryContents.newBuilder()
                            .setElementRenderer(renderer).build());
            added++;
        }

        if (added == 0) return clearRelatedItems(original, relatedIndex);

        NextResponseOuterClass.SecondaryContents updatedRelated =
                relatedContents.toBuilder()
                        .setItemSectionRenderer(replacement.build()).build();
        List updated = new ArrayList(original);
        updated.set(relatedIndex, updatedRelated);
        return updated;
    }

    private static List clearRelatedItems(List original, int relatedIndex) {
        if (original == null || relatedIndex < 0 || relatedIndex >= original.size()) {
            return original;
        }
        Object value = original.get(relatedIndex);
        if (!(value instanceof NextResponseOuterClass.SecondaryContents)) return original;

        NextResponseOuterClass.SecondaryContents relatedContents =
                (NextResponseOuterClass.SecondaryContents) value;
        if (!relatedContents.hasItemSectionRenderer()
                || !RELATED_SECTION_ID.equals(
                        relatedContents.getItemSectionRenderer().getSectionIdentifier())) {
            return original;
        }

        NextResponseOuterClass.ItemSectionRenderer section =
                relatedContents.getItemSectionRenderer();
        if (section.getTertiaryContentsCount() == 0) return original;

        NextResponseOuterClass.SecondaryContents cleared =
                relatedContents.toBuilder().setItemSectionRenderer(
                        section.toBuilder().clearTertiaryContents().build()).build();
        List updated = new ArrayList(original);
        updated.set(relatedIndex, cleared);
        return updated;
    }

    private static boolean alreadyContainsIbrahimCard(
            NextResponseOuterClass.ItemSectionRenderer section) {
        for (NextResponseOuterClass.TertiaryContents item : section.getTertiaryContentsList()) {
            if (!item.hasElementRenderer() || !item.getElementRenderer().hasNewElement()) continue;
            try {
                FeedCardLayoutOuterClass.Element element =
                        FeedCardLayoutOuterClass.Element.parseFrom(
                                item.getElementRenderer().getNewElement().toByteArray());
                if (!element.hasType() || !element.getType().hasComponentType()
                        || !element.getType().getComponentType().hasModel()) continue;
                FeedCardLayoutOuterClass.ElementModel model =
                        element.getType().getComponentType().getModel();
                if (!model.hasLockupModel()) continue;
                FeedCardLayoutOuterClass.LockupViewModelHolder holder =
                        model.getLockupModel().getViewModel();
                if (holder.hasLockupViewModel()
                        && holder.getLockupViewModel().getContentId().startsWith("IBR")) {
                    return true;
                }
            } catch (Exception ignored) {
                // Ignore non-video elements in the related section.
            }
        }
        return false;
    }

    private static int findRelatedSection(List contents) {
        for (int i = 0; i < contents.size(); i++) {
            Object item = contents.get(i);
            if (!(item instanceof NextResponseOuterClass.SecondaryContents)) continue;

            NextResponseOuterClass.SecondaryContents secondary =
                    (NextResponseOuterClass.SecondaryContents) item;
            if (secondary.hasItemSectionRenderer()
                    && RELATED_SECTION_ID.equals(
                            secondary.getItemSectionRenderer().getSectionIdentifier())) {
                return i;
            }
        }
        return -1;
    }
}
