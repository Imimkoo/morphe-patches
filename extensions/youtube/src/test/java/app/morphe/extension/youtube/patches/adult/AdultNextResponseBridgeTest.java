package app.morphe.extension.youtube.patches.adult;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.youtube.innertube.FeedCardLayoutOuterClass;
import app.morphe.extension.youtube.innertube.NextResponseOuterClass;

import static org.junit.Assert.*;

public class AdultNextResponseBridgeTest {
    private static NextResponseOuterClass.SecondaryContents section(String id) {
        return NextResponseOuterClass.SecondaryContents.newBuilder()
                .setItemSectionRenderer(
                        NextResponseOuterClass.ItemSectionRenderer.newBuilder()
                                .setSectionIdentifier(id))
                .build();
    }

    private static FeedCardLayoutOuterClass.Element lockupTemplate() {
        FeedCardLayoutOuterClass.LockupViewModel viewModel =
                FeedCardLayoutOuterClass.LockupViewModel.newBuilder()
                        .setContentId("native-template")
                        .setContentType(1)
                        .build();
        FeedCardLayoutOuterClass.LockupModel lockup =
                FeedCardLayoutOuterClass.LockupModel.newBuilder()
                        .setViewModel(FeedCardLayoutOuterClass.LockupViewModelHolder.newBuilder()
                                .setLockupViewModel(viewModel))
                        .build();
        FeedCardLayoutOuterClass.ComponentType component =
                FeedCardLayoutOuterClass.ComponentType.newBuilder()
                        .setTemplateConfig(FeedCardLayoutOuterClass.TemplateConfig.newBuilder()
                                .setUriTemplateConfig(
                                        FeedCardLayoutOuterClass.UriTemplateConfig.newBuilder()
                                                .setUri("lockup.e-fe|fixture-hash")))
                        .setModel(FeedCardLayoutOuterClass.ElementModel.newBuilder()
                                .setLockupModel(lockup))
                        .build();
        return FeedCardLayoutOuterClass.Element.newBuilder()
                .setType(FeedCardLayoutOuterClass.ElementType.newBuilder()
                        .setComponentType(component))
                .build();
    }

    private static NextResponseOuterClass.SecondaryContents relatedSection(
            FeedCardLayoutOuterClass.Element template) throws Exception {
        NextResponseOuterClass.NewElement element =
                NextResponseOuterClass.NewElement.parseFrom(template.toByteArray());
        NextResponseOuterClass.ElementRenderer renderer =
                NextResponseOuterClass.ElementRenderer.newBuilder()
                        .setNewElement(element).build();
        NextResponseOuterClass.ItemSectionRenderer itemSection =
                NextResponseOuterClass.ItemSectionRenderer.newBuilder()
                        .setSectionIdentifier("related-items")
                        .addTertiaryContents(NextResponseOuterClass.TertiaryContents.newBuilder()
                                .setElementRenderer(renderer))
                        .build();
        return NextResponseOuterClass.SecondaryContents.newBuilder()
                .setItemSectionRenderer(itemSection).build();
    }

    private static AdultVideo sampleVideo() {
        return new AdultVideo("bridge-test", "sample-1", "Related fixture title", "Fixture creator",
                "https://source.example/thumb.jpg", "https://source.example/watch/sample-1",
                60_000L, 0L, null);
    }

    @Test
    public void keepsTheOriginalListWhenNoRelatedSectionExists() {
        List<NextResponseOuterClass.SecondaryContents> original =
                new ArrayList<>(Collections.singletonList(section("comments")));
        assertSame(original, AdultNextResponseBridge.rewrite(original));
    }

    @Test
    public void keepsTheOriginalRelatedSectionWhenNoNativeCardTemplateExists() {
        List<NextResponseOuterClass.SecondaryContents> original =
                new ArrayList<>(Collections.singletonList(section("related-items")));
        assertSame(original, AdultNextResponseBridge.rewrite(original));
        assertEquals("related-items",
                original.get(0).getItemSectionRenderer().getSectionIdentifier());
        assertEquals(0,
                original.get(0).getItemSectionRenderer().getTertiaryContentsCount());
    }

    @Test
    public void preservesUnrecognizedListValuesWithoutThrowing() {
        List<Object> original = new ArrayList<>();
        original.add("not-a-secondary-content");
        original.add(null);
        assertSame(original, AdultNextResponseBridge.rewrite(original));
    }

    @Test
    public void keepsNullAndEmptyResponsesUnchanged() {
        assertNull(AdultNextResponseBridge.rewrite(null));
        List<Object> empty = new ArrayList<>();
        assertSame(empty, AdultNextResponseBridge.rewrite(empty));
    }

    @Test
    public void clearsOrdinaryYouTubeRelatedVideosWhenProviderFeedIsEmpty() throws Exception {
        NextResponseOuterClass.SecondaryContents comments = section("comments");
        List<NextResponseOuterClass.SecondaryContents> original = new ArrayList<>();
        original.add(comments);
        original.add(relatedSection(lockupTemplate()));

        List<?> updated = AdultNextResponseBridge.rewriteRelatedItems(
                original, 1, lockupTemplate(), Collections.emptyList());

        assertNotSame(original, updated);
        assertSame(comments, updated.get(0));
        NextResponseOuterClass.SecondaryContents updatedRelated =
                (NextResponseOuterClass.SecondaryContents) updated.get(1);
        assertEquals(0,
                updatedRelated.getItemSectionRenderer().getTertiaryContentsCount());
    }

    @Test
    public void buildsNativeYouTubeRelatedCardsAndPreservesOtherSections() throws Exception {
        NextResponseOuterClass.SecondaryContents comments = section("comments");
        List<NextResponseOuterClass.SecondaryContents> original = new ArrayList<>();
        original.add(comments);
        original.add(relatedSection(lockupTemplate()));

        AdultVideo video = sampleVideo();
        List<AdultVideo> videos = Collections.singletonList(video);
        List<?> updated = AdultNextResponseBridge.rewriteRelatedItems(
                original, 1, lockupTemplate(), videos);

        assertNotSame(original, updated);
        assertEquals(2, updated.size());
        assertSame(comments, updated.get(0));

        NextResponseOuterClass.SecondaryContents updatedRelated =
                (NextResponseOuterClass.SecondaryContents) updated.get(1);
        assertEquals("related-items",
                updatedRelated.getItemSectionRenderer().getSectionIdentifier());
        assertEquals(1,
                updatedRelated.getItemSectionRenderer().getTertiaryContentsCount());

        NextResponseOuterClass.NewElement newElement =
                updatedRelated.getItemSectionRenderer().getTertiaryContents(0)
                        .getElementRenderer().getNewElement();
        FeedCardLayoutOuterClass.Element card =
                FeedCardLayoutOuterClass.Element.parseFrom(newElement.toByteArray());
        FeedCardLayoutOuterClass.LockupViewModel result =
                card.getType().getComponentType().getModel().getLockupModel()
                        .getViewModel().getLockupViewModel();

        assertTrue(result.getContentId().startsWith("IBR"));
        assertEquals("Related fixture title",
                FeedCardLayoutOuterClass.AttributedText.parseFrom(
                        result.getMetadata().getLockupMetadataViewModel().getTitle()).getContent());
        assertSame(video, AdultVideoIdRegistry.find(result.getContentId()));
        assertSame(updated, AdultNextResponseBridge.rewriteRelatedItems(
                updated, 1, lockupTemplate(), videos));
    }
}
