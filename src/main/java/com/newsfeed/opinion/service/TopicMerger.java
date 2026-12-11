package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpRawItem;
import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

@Component
public class TopicMerger {
    public record Result(OpTopic topic, boolean isNew) {}
    private final OpTopicRepository repository;
    public TopicMerger(OpTopicRepository repository) { this.repository = repository; }

    public Result merge(OpRawItem item) {
        OpTopic topic = repository.findByContentHash(item.contentHash).orElse(null);
        if (topic == null && item.simhash != null) {
            for (OpTopic candidate : repository.findAll()) {
                if (candidate.contentHash.equals(item.contentHash) || hamming(candidate, item.simhash) <= 3) {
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
            topic.firstSeenAt = item.fetchedAt;
            topic.createdAt = item.fetchedAt;
            topic.status = "active";
            topic.sourceCount = 0;
            topic.itemCount = 0;
        }
        topic.lastSeenAt = item.fetchedAt == null ? LocalDateTime.now() : item.fetchedAt;
        topic.itemCount = topic.itemCount + 1;
        topic.peakHotValue = max(topic.peakHotValue, item.hotValue);
        return new Result(repository.save(topic), isNew);
    }

    private int hamming(OpTopic topic, long value) { return Integer.bitCount((int) (value ^ topic.contentHash.hashCode())); }
    private Long max(Long left, Long right) { return left == null ? right : right == null ? left : Math.max(left, right); }
}
