package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.util.Optional;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TopicPersistenceService {
    private static final int STRIPES = 64;
    private static final Logger log = LoggerFactory.getLogger(TopicPersistenceService.class);

    private final OpTopicRepository repository;
    private final TransactionTemplate requiresNewTx;
    private final Object[] locks = new Object[STRIPES];

    public TopicPersistenceService(OpTopicRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehaviorName("PROPAGATION_REQUIRES_NEW");
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    public OpTopic upsertByContentHash(OpTopic candidate) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(candidate.contentHash, "candidate.contentHash");
        try {
            synchronized (lockFor(candidate.contentHash)) {
                return requireId(requiresNewTx.execute(status -> {
                    Optional<OpTopic> existing = repository.findByContentHash(candidate.contentHash);
                    return existing.map(value -> merge(value, candidate))
                            .orElseGet(() -> repository.saveAndFlush(candidate));
                }));
            }
        } catch (DataIntegrityViolationException e) {
            log.warn("Duplicate op_topic content_hash {}; recovering after commit conflict", candidate.contentHash);
            return requireId(requiresNewTx.execute(status -> repository.findByContentHash(candidate.contentHash)
                    .map(existing -> merge(existing, candidate))
                    .orElseThrow(() -> e)));
        }
    }

    public OpTopic reloadByContentHash(String contentHash) {
        return requireId(requiresNewTx.execute(status -> {
            OpTopic existing = repository.findByContentHash(contentHash).orElseThrow();
            existing.itemCount = (existing.itemCount == null ? 0 : existing.itemCount) + 1;
            return repository.saveAndFlush(existing);
        }));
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
