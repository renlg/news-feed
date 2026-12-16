package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TopicPersistenceService {
    private static final int STRIPES = 64;

    private final OpTopicRepository repository;
    private final TransactionTemplate tx;
    private final Object[] locks = new Object[STRIPES];

    public TopicPersistenceService(OpTopicRepository repository,
                                   PlatformTransactionManager txManager) {
        this.repository = repository;
        this.tx = new TransactionTemplate(txManager);
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    /**
     * Insert-or-merge keyed on contentHash.
     *
     * The stripe lock MUST be held across the whole transaction INCLUDING THE COMMIT.
     * A plain @Transactional method returns (and releases a synchronized block) before
     * Spring commits, so two concurrent sources could both fail to see each other's row
     * and both attempt an INSERT -> "Unique index or primary key violation" on
     * UK_OP_TOPIC_HASH. Driving the transaction with TransactionTemplate keeps the
     * commit inside the lock. A retry covers the case where another process inserted
     * the same hash between our SELECT and INSERT.
     */
    public OpTopic upsertByContentHash(OpTopic candidate) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(candidate.contentHash, "candidate.contentHash");
        synchronized (lockFor(candidate.contentHash)) {
            try {
                return requireId(tx.execute(status -> upsertInTx(candidate)));
            } catch (DataIntegrityViolationException duplicate) {
                // Another writer won the race: reload and merge instead of failing the batch.
                return requireId(tx.execute(status -> upsertInTx(candidate)));
            }
        }
    }

    private OpTopic upsertInTx(OpTopic candidate) {
        Optional<OpTopic> existing = repository.findByContentHash(candidate.contentHash);
        if (existing.isPresent()) {
            return merge(existing.get(), candidate);
        }
        return repository.saveAndFlush(candidate);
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
        // The candidate is a freshly-built (unpersisted) topic when it lost the race;
        // carry its hot-score fields over so they are not silently dropped.
        if (candidate.id == null) {
            if (candidate.currentHotScore != null) existing.currentHotScore = candidate.currentHotScore;
            if (candidate.peakHotScore != null && (existing.peakHotScore == null
                    || candidate.peakHotScore > existing.peakHotScore)) {
                existing.peakHotScore = candidate.peakHotScore;
            }
            if (candidate.sourceCount != null && (existing.sourceCount == null
                    || candidate.sourceCount > existing.sourceCount)) {
                existing.sourceCount = candidate.sourceCount;
            }
        }
        return repository.saveAndFlush(existing);
    }
}
