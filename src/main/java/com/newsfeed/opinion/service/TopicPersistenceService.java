package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.util.Optional;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicPersistenceService {
    private static final int STRIPES = 64;

    private final OpTopicRepository repository;
    private final Object[] locks = new Object[STRIPES];

    public TopicPersistenceService(OpTopicRepository repository) {
        this.repository = repository;
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    @Transactional
    public OpTopic upsertByContentHash(OpTopic candidate) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(candidate.contentHash, "candidate.contentHash");
        synchronized (lockFor(candidate.contentHash)) {
            Optional<OpTopic> existing = repository.findByContentHash(candidate.contentHash);
            return requireId(existing.map(value -> merge(value, candidate))
                    .orElseGet(() -> repository.saveAndFlush(candidate)));
        }
    }

    @Transactional
    public OpTopic reloadByContentHash(String contentHash) {
        OpTopic existing = repository.findByContentHash(contentHash).orElseThrow();
            existing.itemCount = (existing.itemCount == null ? 0 : existing.itemCount) + 1;
        return requireId(repository.saveAndFlush(existing));
    }

    private Object lockFor(String hash) { return locks[Math.floorMod(hash.hashCode(), STRIPES)]; }

    private OpTopic requireId(OpTopic topic) {
        return Objects.requireNonNull(topic, "upsert returned null topic");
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
