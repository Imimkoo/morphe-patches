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

            FeedCardLayoutOuterClass.Element template =
                    AdultBrowseResponseBridge.findNextCardTemplate(originalSection);
            if (template == null) return original;

            UnifiedAdultVideoPage page = AdultUnifiedPlatform.getInstance()
                    .loadRelatedInitial(MAX_RELATED_ITEMS);
            if (page == null || page.getVideos().isEmpty()) return original;

            NextResponseOuterClass.ItemSectionRenderer.Builder replacement =
                    originalSection.toBuilder().clearTertiaryContents();
            int added = 0;
            for (AdultVideo video : page.getVideos()) {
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

            if (added == 0) return original;

            NextResponseOuterClass.SecondaryContents updatedRelated =
                    relatedContents.toBuilder()
                            .setItemSectionRenderer(replacement.build()).build();
            List updated = new ArrayList(original);
            updated.set(relatedIndex, updatedRelated);
            return updated;
        } catch (Exception ignored) {
            // Unknown response AB tests or malformed provider data must not break the watch page.
            return original;
        }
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
