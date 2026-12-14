package com.newsfeed.opinion;

import com.newsfeed.model.FeedSource;
import com.newsfeed.service.json.JsonFeedItem;
import com.newsfeed.service.json.JsonFeedParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JsonFeedParserTest {
    private JsonFeedParser parser() { return new JsonFeedParser(null); }
    private FeedSource source(String config) { FeedSource source = new FeedSource(); source.setParserConfig(config); return source; }

    @Test void dirtyJsonValuesAreExtracted() {
        JsonFeedParser parser = parser();
        JsonFeedItem toutiao = parser.parseItemsFromJson("{\"data\":[{\"Title\":\"头条\",\"HotValue\":\"1234567\"}]}", source("{\"listPath\":\"$.data[*]\",\"title\":\"Title\",\"hotValue\":\"HotValue\"}")).get(0);
        assertEquals(1234567L, toutiao.hotValue());
        JsonFeedItem zhihu = parser.parseItemsFromJson("{\"data\":[{\"target\":{\"title\":\"知乎\",\"id\":12345},\"detail_text\":\"1969 万热度\"}]}", source("{\"listPath\":\"$.data[*]\",\"title\":\"target.title\",\"externalId\":\"target.id\",\"hotValueText\":\"detail_text\"}")).get(0);
        assertEquals(19690000L, zhihu.hotValue()); assertEquals("12345", zhihu.externalId());
        JsonFeedItem wall = parser.parseItemsFromJson("{\"data\":{\"items\":[{\"title\":\"\",\"content_text\":\"华尔街见闻消息\",\"display_time\":1797248554}]}}", source("{\"listPath\":\"$.data.items[*]\",\"title\":\"title\",\"contentText\":\"content_text\",\"publishedAtUnix\":\"display_time\"}")).get(0);
        assertTrue(wall.title().startsWith("华尔街见闻")); assertEquals(2026, wall.publishedAt().getYear());
    }

    @Test void missingOptionalFieldsAndTitlesAreSafe() {
        JsonFeedParser parser = parser();
        var baidu = parser.parseItemsFromJson("{\"data\":{\"cards\":[{\"content\":[{\"word\":\"百度一\"},{\"word\":\"百度二\",\"index\":2}]}]}}", source("{\"listPath\":\"$.data.cards[0].content[*]\",\"title\":\"word\",\"rank\":\"index\"}"));
        assertNull(baidu.get(0).rank()); assertEquals(2, baidu.get(1).rank());
        var skipped = parser.parseItemsFromJson("{\"items\":[{\"id\":1},{\"title\":\"保留\"}]}", source("{\"listPath\":\"$.items[*]\",\"title\":\"title\"}"));
        assertEquals(1, skipped.size()); assertEquals("保留", skipped.get(0).title());
    }
}
