package com.newsfeed.opinion;

import com.newsfeed.opinion.service.OpinionQueryService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 详情页 AI 摘要展示：result_json 解析不能 500（坏 JSON 要安全降级）。
 */
class SummaryDisplayTest {

    @Test
    void extractsSummaryTextAndSentiment() {
        String json = "{\"summary\":\"某地地震\",\"sentiment\":\"negative\",\"keywords\":[\"地震\"]}";
        assertEquals("某地地震", OpinionQueryService.summaryText(json));
        assertEquals("negative", OpinionQueryService.summarySentiment(json));
    }

    @Test
    void unknownSentimentFallsBackToNeutral() {
        assertEquals("neutral", OpinionQueryService.summarySentiment("{\"summary\":\"x\",\"sentiment\":\"未知\"}"));
        assertEquals("neutral", OpinionQueryService.summarySentiment("{\"summary\":\"x\"}"));
    }

    @Test
    void brokenJsonDegradesInsteadOfThrowing() {
        assertNull(OpinionQueryService.summaryText("{not json"));
        assertNull(OpinionQueryService.summaryText(null));
        assertEquals("neutral", OpinionQueryService.summarySentiment("{not json"));
        assertNull(OpinionQueryService.summaryText("{\"summary\":\"   \"}"), "空白摘要按无摘要处理");
    }
}
