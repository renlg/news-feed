package com.newsfeed.opinion;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import com.newsfeed.opinion.service.TopicPersistenceService;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Regression: two sources (微博热搜 + 微博榜单) fetching concurrently inserted the same
 * contentHash and blew up with "Unique index or primary key violation: UK_OP_TOPIC_HASH".
 *
 * The fix is to hold the serialisation lock in the CALLER (FeedFetchWorker.INGEST_LOCK),
 * i.e. outside the @Transactional boundary, so it spans the commit. A lock inside the
 * transactional method (or a TransactionTemplate with default REQUIRED propagation that
 * merely joins the caller's transaction) does NOT prevent the race, and retrying after
 * the violation in the same transaction poisons the Hibernate session.
 *
 * These tests pin the behaviour this class is responsible for: the merge path still
 * carries over the losing candidate's score fields, and the insert path still returns the
 * saved row.
 */
class TopicPersistenceServiceTest {

    private OpTopic candidate(String hash) {
        OpTopic t = new OpTopic();
        t.contentHash = hash;
        t.title = "某热搜";
        t.itemCount = 1;
        t.sourceCount = 1;
        t.currentHotScore = 88;
        t.peakHotScore = 88;
        return t;
    }

    /** Merge into an existing row keeps its id and accumulates itemCount. */
    @Test
    void mergesIntoExistingRowByContentHash() {
        OpTopicRepository repo = mock(OpTopicRepository.class);
        OpTopic existing = new OpTopic();
        existing.id = 42L;
        existing.contentHash = "hash-race";
        existing.title = "某热搜";
        existing.itemCount = 3;
        existing.sourceCount = 1;
        existing.peakHotValue = 500L;
        when(repo.findByContentHash("hash-race")).thenReturn(Optional.of(existing));
        when(repo.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> inv.getArgument(0));

        TopicPersistenceService service = new TopicPersistenceService(repo);
        OpTopic result = service.upsertByContentHash(candidate("hash-race"));

        assertEquals(42L, result.id, "existing row must be reused, not replaced");
        assertEquals(4, result.itemCount, "itemCount accumulates (3 + 1)");
        assertEquals(500L, result.peakHotValue, "peakHotValue keeps the historical max");
    }

    /** A clean insert returns the persisted row. */
    @Test
    void cleanInsertReturnsSavedTopic() {
        OpTopicRepository repo = mock(OpTopicRepository.class);
        when(repo.findByContentHash("hash-new")).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> {
            OpTopic t = inv.getArgument(0);
            t.id = 7L;
            return t;
        });

        TopicPersistenceService service = new TopicPersistenceService(repo);
        OpTopic result = service.upsertByContentHash(candidate("hash-new"));

        assertEquals(7L, result.id);
        assertEquals("hash-new", result.contentHash);
    }
}
