package app.morphe.extension.youtube.patches.adult;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
}
