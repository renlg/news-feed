package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpRawItem;
import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.time.LocalDateTime;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import com.newsfeed.opinion.repository.OpRawItemRepository;

@Component
public class TopicMerger {
    public record Result(OpTopic topic, boolean isNew) {}
    private final OpTopicRepository repository;
    private final TopicPersistenceService persistence;
    private final OpRawItemRepository rawItems;
    private final TopicAiDedupService aiDedup;
    @Autowired
    public TopicMerger(OpTopicRepository repository, TopicPersistenceService persistence, OpRawItemRepository rawItems, TopicAiDedupService aiDedup) { this.repository = repository; this.persistence = persistence; this.rawItems = rawItems; this.aiDedup=aiDedup; }
    public TopicMerger(OpTopicRepository repository) { this.repository = repository; this.persistence = null; this.rawItems = null; this.aiDedup=null; }

    public Result merge(OpRawItem item) {
        OpTopic topic = repository.findByContentHash(item.contentHash).orElse(null);
        if (topic == null && item.simhash != null) {
            var page = PageRequest.of(0, 2000, Sort.by(Sort.Direction.DESC, "lastSeenAt"));
            for (OpTopic candidate : repository.findByOrderByLastSeenAtDesc(page)) {
                if (candidate.simhash != null && Long.bitCount(candidate.simhash ^ item.simhash) <= 3) {
                    topic = candidate;
                    break;
                }
            }
        }
        if (topic == null && aiDedup != null) {
            Long confirmed=aiDedup.findConfirmedSameEventTopic(item);
            if(confirmed!=null) topic=repository.findById(confirmed).orElse(null);
        }
        boolean isNew = topic == null;
        if (isNew) {
            topic = new OpTopic();
            topic.title = item.title;
            topic.contentHash = item.contentHash;
            topic.simhash = item.simhash;
            topic.firstSeenAt = item.fetchedAt;
            topic.createdAt = item.fetchedAt;
            topic.status = "active";
            topic.sourceCount = 1;   // a brand-new topic has exactly one contributing source
            topic.itemCount = 0;
        }
        topic.lastSeenAt = item.fetchedAt == null ? LocalDateTime.now() : item.fetchedAt;
        topic.itemCount = (topic.itemCount == null ? 0 : topic.itemCount) + 1;
        topic.peakHotValue = max(topic.peakHotValue, item.hotValue);
        topic.currentHotScore = item.hotScore;
        topic.peakHotScore = max(topic.peakHotScore, item.hotScore);
        // NOTE: the current item's op_topic_item link is saved AFTER this call (see
        // OpinionIngestService.ingestItems), so countDistinctSources() cannot see it yet.
        // We therefore add 1 ONLY when this source has not already contributed to the topic —
        // unconditionally adding 1 double-counts sources that keep re-reporting the same topic.
        if (rawItems != null && topic.id != null) {
            long others = rawItems.countDistinctSourcesExcluding(topic.id, item.sourceId);
            topic.sourceCount = (int) others + 1;
        }
        OpTopic saved = persistence == null ? repository.saveAndFlush(topic)
                : persistence.upsertByContentHash(topic);
        if(isNew && aiDedup!=null) aiDedup.enqueue(saved,aiDedup.findCandidates(saved));
        return new Result(saved,isNew);
    }

    private Long max(Long left, Long right) {
        if (left == null) return right;
        if (right == null) return left;
        return Math.max(left, right);
    }
    private Integer max(Integer left, Integer right) { if (left == null) return right; if (right == null) return left; return Math.max(left, right); }
}
