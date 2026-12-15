package com.newsfeed.opinion;

import com.newsfeed.opinion.model.OpRawItem;
import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpRawItemRepository;
import com.newsfeed.opinion.repository.OpTopicRepository;
import com.newsfeed.opinion.service.TopicMerger;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Regression tests for the sourceCount / hotScore merge maths that were silently wrong.
 *
 * Uses the 1-arg TopicMerger constructor (no persistence, no rawItems) plus a stubbed
 * OpRawItemRepository so the assertions are about the arithmetic, not the DB.
 */
class TopicMergerSourceCountTest {

    private OpRawItem item(Long sourceId, String title, Long hotValue, Integer hotScore) {
        OpRawItem i = new OpRawItem();
        i.sourceId = sourceId;
        i.title = title;
        i.contentHash = "hash-" + title;
        i.fetchedAt = LocalDateTime.now();
        i.hotValue = hotValue;
        i.hotScore = hotScore;
        return i;
    }

    /**
     * Same source re-reporting an existing topic must NOT inflate sourceCount.
     *
     * Before the fix the merge did `countDistinctSources(topicId) + 1` unconditionally, so a
     * topic announced by 微博 every cycle went 1 -> 2 -> 3 ... even though only one source ever
     * reported it. The fix counts distinct sources EXCLUDING the incoming one, then adds 1.
     */
    @Test
    void sameSourceReReportingDoesNotInflateSourceCount() {
        OpTopicRepository topics = mock(OpTopicRepository.class);
        // topic with id 7 already known by contentHash
        OpTopic existing = new OpTopic();
        existing.id = 7L;
        existing.title = "某事件";
        existing.contentHash = "hash-某事件";
        existing.sourceCount = 1;
        existing.itemCount = 5;
        when(topics.findByContentHash("hash-某事件")).thenReturn(java.util.Optional.of(existing));
        when(topics.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> inv.getArgument(0));

        OpRawItemRepository rawItems = mock(OpRawItemRepository.class);
        // the source itself already contributed -> excluding it leaves 0 others
        when(rawItems.countDistinctSourcesExcluding(7L, 1L)).thenReturn(0L);

        TopicMerger merger = new TopicMerger(topics, null, rawItems, null);
        // persistence == null, rawItems is a mock -> the 1-arg-augmented ctor path is fine
        TopicMerger.Result result = mergeWith(merger, item(1L, "某事件", null, null));

        assertEquals(1, result.topic().sourceCount,
                "same source re-reporting must keep sourceCount at 1, not 2");
        assertFalse(result.isNew());
    }

    /** A genuinely new source contributing to an existing topic must raise the count by one. */
    @Test
    void newSourceRaisesSourceCountByOne() {
        OpTopicRepository topics = mock(OpTopicRepository.class);
        OpTopic existing = new OpTopic();
        existing.id = 7L;
        existing.title = "某事件";
        existing.contentHash = "hash-某事件";
        existing.sourceCount = 1;
        existing.itemCount = 5;
        when(topics.findByContentHash("hash-某事件")).thenReturn(java.util.Optional.of(existing));
        when(topics.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> inv.getArgument(0));

        OpRawItemRepository rawItems = mock(OpRawItemRepository.class);
        // one OTHER source (id 1) already reported it; incoming source is id 2
        when(rawItems.countDistinctSourcesExcluding(7L, 2L)).thenReturn(1L);

        TopicMerger merger = new TopicMerger(topics, null, rawItems, null);
        TopicMerger.Result result = mergeWith(merger, item(2L, "某事件", null, null));

        assertEquals(2, result.topic().sourceCount,
                "a second distinct source must bring sourceCount from 1 to 2");
    }

    /**
     * A brand-new topic must start with sourceCount = 1, not 0.
     *
     * The merge sets sourceCount=0 in the isNew branch and then skips the recount because
     * topic.id is still null at that point (it is assigned by the save). Nothing backfills it,
     * so single-item topics showed 「0 个来源」 in production.
     */
    @Test
    void brandNewTopicStartsAtOneSource() {
        OpTopicRepository topics = mock(OpTopicRepository.class);
        when(topics.findByContentHash(any())).thenReturn(java.util.Optional.empty());
        when(topics.findByOrderByLastSeenAtDesc(any())).thenReturn(java.util.List.of());
        when(topics.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> {
            OpTopic t = inv.getArgument(0);
            t.id = 99L;
            return t;
        });

        TopicMerger merger = new TopicMerger(topics, null, null, null);
        TopicMerger.Result result = merger.merge(item(5L, "全新话题", null, null));

        assertTrue(result.isNew(), "first sighting of this contentHash must create a new topic");
        assertEquals(1, result.topic().sourceCount,
                "a brand-new topic must report 1 contributing source, not 0");
    }

    /** hotScore aggregation: current = latest item's score, peak = max ever seen. */
    @Test
    void hotScoreAggregatesCurrentAndPeak() {
        OpTopicRepository topics = mock(OpTopicRepository.class);
        OpTopic existing = new OpTopic();
        existing.id = 7L;
        existing.title = "某事件";
        existing.contentHash = "hash-某事件";
        existing.currentHotScore = 90;
        existing.peakHotScore = 90;
        when(topics.findByContentHash("hash-某事件")).thenReturn(java.util.Optional.of(existing));
        when(topics.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> inv.getArgument(0));

        TopicMerger merger = new TopicMerger(topics, null, null, null);
        TopicMerger.Result result = mergeWith(merger, item(1L, "某事件", 1_000L, 40));

        assertEquals(40, result.topic().currentHotScore,
                "currentHotScore must follow the latest item (40), not stay at the old 90");
        assertEquals(90, result.topic().peakHotScore,
                "peakHotScore must keep the historical max (90), not drop to 40");
    }

    /**
     * TopicMerger.merge is invoked reflectively-free here: the 4-arg constructor is public, but
     * the merge signature needs a real item; this helper just keeps the tests readable.
     */
    private TopicMerger.Result mergeWith(TopicMerger merger, OpRawItem item) {
        return merger.merge(item);
    }
}
