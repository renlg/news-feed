package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Topic persistence.
 *
 * NOTE on concurrency: two sources fetching at the same time (微博热搜 + 微博榜单) used to
 * insert the same contentHash concurrently and blow up with
 * "Unique index or primary key violation: UK_OP_TOPIC_HASH". The insert path therefore
 * must run inside a single globally serialised ingest (see
 * FeedFetchWorker#INGEST_LOCK) — a lock held INSIDE this @Transactional method is
 * useless, because Spring commits only after the method returns and the lock is already
 * released by then. Retrying after a violation in the same transaction is equally
 * useless: Hibernate poisons the session ("don't flush the Session after an exception
 * occurs"). Serialising outside the transaction is the fix; REQUIRES_NEW was rejected
 * because it re-introduces the H2 nested-connection self-deadlock.
 */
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
        // The candidate is a freshly-built (unpersisted) topic when the merge happens
        // right after a create attempt: carry its hot-score fields over, otherwise the
        // first sighting's score would be dropped.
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
