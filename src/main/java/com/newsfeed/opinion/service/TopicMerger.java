package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpRawItem;
import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.time.LocalDateTime;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

@Component
public class TopicMerger {
    public record Result(OpTopic topic, boolean isNew) {}
    private final OpTopicRepository repository;
    private final TopicPersistenceService persistence;
    @Autowired
    public TopicMerger(OpTopicRepository repository, TopicPersistenceService persistence) { this.repository = repository; this.persistence = persistence; }
    public TopicMerger(OpTopicRepository repository) { this(repository, new TopicPersistenceService(repository)); }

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
        boolean isNew = topic == null;
        if (isNew) {
            topic = new OpTopic();
            topic.title = item.title;
            topic.contentHash = item.contentHash;
            topic.simhash = item.simhash;
            topic.firstSeenAt = item.fetchedAt;
            topic.createdAt = item.fetchedAt;
            topic.status = "active";
            topic.sourceCount = 0;
            topic.itemCount = 0;
        }
        topic.lastSeenAt = item.fetchedAt == null ? LocalDateTime.now() : item.fetchedAt;
        topic.itemCount = (topic.itemCount == null ? 0 : topic.itemCount) + 1;
        topic.peakHotValue = max(topic.peakHotValue, item.hotValue);
        try {
            return new Result(persistence.upsertByContentHash(topic), isNew);
        } catch (DataIntegrityViolationException e) {
            return new Result(persistence.reloadByContentHash(item.contentHash), false);
        }
    }

    private Long max(Long left, Long right) {
        if (left == null) return right;
        if (right == null) return left;
        return Math.max(left, right);
    }
}
