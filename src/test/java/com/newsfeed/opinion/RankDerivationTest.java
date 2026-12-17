package com.newsfeed.opinion;

import com.newsfeed.model.FeedSource;
import com.newsfeed.service.json.JsonFeedItem;
import com.newsfeed.service.json.JsonFeedParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 项3：hotlist 源在 parserConfig 没有 rank 时，按数组顺序回填 derived rank。
 */
class RankDerivationTest {

    private static FeedSource source(String category, String parserConfig) {
        FeedSource s = new FeedSource();
        s.setId(1L);
        s.setName("t");
        s.setUrl("https://example.com/api");
        s.setProtocol("JSON");
        s.setCategory(category);
        s.setParserConfig(parserConfig);
        return s;
    }

    private final JsonFeedParser parser = new JsonFeedParser(null);

    private static final String BODY = "{\"data\":[" +
            "{\"word\":\"甲\"},{\"word\":\"乙\"},{\"word\":\"丙\"},{\"word\":\"丁\"}]}";

    @Test
    void hotlistWithoutRankConfigGetsSequentialRank() {
        // 真实形态照抄抖音热榜：listPath $.word_list[*]，无 rank 字段
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"hotValue\":\"hot\"}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY, source("hotlist", cfg));

        assertEquals(4, items.size());
        assertEquals(1, items.get(0).rank());
        assertEquals(2, items.get(1).rank());
        assertEquals(3, items.get(2).rank());
        assertEquals(4, items.get(3).rank());
    }

    @Test
    void explicitRankConfigIsRespectedNotOverwritten() {
        // 有 rank 配置（微博/百度/贴吧）→ 用配置值
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"rank\":\"word\"}";
        // 这里 word 不是数字，显式配置下应保持配置解析结果（null），不能被顺序覆盖
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY, source("hotlist", cfg));
        assertEquals(4, items.size());
        for (JsonFeedItem it : items) assertNull(it.rank(), "配了 rank 路径时不得用数组顺序覆盖");

        String cfg2 = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"rank\":\"idx\"}";
        String body2 = "{\"data\":[{\"word\":\"甲\",\"idx\":7},{\"word\":\"乙\",\"idx\":9}]}";
        List<JsonFeedItem> items2 = parser.parseItemsFromJson(body2, source("hotlist", cfg2));
        assertEquals(7, items2.get(0).rank());
        assertEquals(9, items2.get(1).rank());
    }

    @Test
    void nonHotlistSourceKeepsRankNull() {
        // RSS/article 类源（华尔街见闻、中国新闻网等）不受影响
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"hotValue\":\"hot\"}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY, source("article", cfg));
        assertEquals(4, items.size());
        for (JsonFeedItem it : items) assertNull(it.rank(), "非 hotlist 源不应推导 rank");
    }

    @Test
    void skippedBlankTitleItemsDoNotConsumeARankSlot() {
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"hotValue\":\"hot\"}";
        String body = "{\"data\":[{\"word\":\"甲\"},{\"word\":\"  \"},{\"word\":\"丙\"}]}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(body, source("hotlist", cfg));
        // 空标题被 continue 跳过，不占名次 → 甲=1, 丙=2（而不是 1 和 3）
        assertEquals(2, items.size());
        assertEquals(1, items.get(0).rank());
        assertEquals(2, items.get(1).rank());
    }

    @Test
    void hotlistRankIsCaseInsensitiveOnCategory() {
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"hotValue\":\"hot\"}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY, source("HotList", cfg));
        assertEquals(1, items.get(0).rank());
    }

    @Test
    void timeSeriesSourceWithoutHotValueIsNotTreatedAsHotlist() {
        // 华尔街见闻快讯：category 也是 hotlist，但 parserConfig 没有 hotValue 字段，
        // 是时序快讯流不是排行榜 —— 按数组顺序推导会让"最新 3 条"变成"热榜前 3 名"。
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"title\",\"contentText\":\"content_text\"}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY.replace("word", "title"), source("hotlist", cfg));
        assertEquals(4, items.size());
        for (JsonFeedItem it : items) assertNull(it.rank(), "无热度字段的时序快讯流不得推导 rank");
    }

    @Test
    void hotValueTextSourceStillDerivesRank() {
        // 知乎热榜用 hotValueText（"1234 万热度"），没有 hotValue —— 仍是榜单，应推导 rank
        String cfg = "{\"listPath\":\"$.data[*]\",\"title\":\"word\",\"hotValueText\":\"text\"}";
        List<JsonFeedItem> items = parser.parseItemsFromJson(BODY, source("hotlist", cfg));
        assertEquals(1, items.get(0).rank());
    }
}
