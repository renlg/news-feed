package com.newsfeed.opinion;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.service.OpinionQueryService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TrendScoreTest {
    @Test void ranksFreshTopicsAndFiltersStaleTopics() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 13, 12, 0);
        OpTopic old = topic(1L, 100, now.minusHours(1));
        OpTopic fresh = topic(2L, 78, now);
        OpTopic stale = topic(3L, 100, now.minusHours(30));

        List<OpTopic> result = OpinionQueryService.rankTrendTopics(List.of(old, fresh, stale), now);

        assertEquals(List.of(old, fresh), result);
        assertEquals(78.0, fresh.trendScore, 0.0001);
        assertEquals(100 * Math.pow(2, -1.0 / 6.0), old.trendScore, 0.0001);
    }

    private static OpTopic topic(Long id, int score, LocalDateTime seen) {
        OpTopic topic = new OpTopic();
        topic.id = id;
        topic.currentHotScore = score;
        topic.lastSeenAt = seen;
        return topic;
    }
}
