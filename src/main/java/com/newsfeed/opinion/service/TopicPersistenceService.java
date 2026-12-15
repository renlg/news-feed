package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicPersistenceService {
    private final OpTopicRepository repository;

    public TopicPersistenceService(OpTopicRepository repository) { this.repository = repository; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OpTopic upsertByContentHash(OpTopic candidate) {
        return repository.findByContentHash(candidate.contentHash)
                .map(existing -> merge(existing, candidate))
                .orElseGet(() -> repository.saveAndFlush(candidate));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OpTopic reloadByContentHash(String contentHash) {
        OpTopic existing = repository.findByContentHash(contentHash).orElseThrow();
        existing.itemCount = (existing.itemCount == null ? 0 : existing.itemCount) + 1;
        return repository.saveAndFlush(existing);
    }

    private OpTopic merge(OpTopic existing, OpTopic candidate) {
        if (candidate.id == null) {
            existing.itemCount = (existing.itemCount == null ? 0 : existing.itemCount)
                    + (candidate.itemCount == null ? 1 : candidate.itemCount);
        } else {
            existing.itemCount = candidate.itemCount;
        }
        existing.lastSeenAt = candidate.lastSeenAt;
        if (candidate.peakHotValue != null && (existing.peakHotValue == null
                || candidate.peakHotValue > existing.peakHotValue)) {
            existing.peakHotValue = candidate.peakHotValue;
        }
        return repository.saveAndFlush(existing);
    }
}
