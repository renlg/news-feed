package com.newsfeed.opinion;

import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpTopicRepository;
import com.newsfeed.opinion.service.TopicPersistenceService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Regression: two sources (微博热搜 + 微博榜单) fetched concurrently inserted the same
 * contentHash and blew up with "Unique index or primary key violation: UK_OP_TOPIC_HASH".
 *
 * upsertByContentHash must survive losing the insert race: retry once, find the row the
 * other writer committed, and merge into it instead of failing the whole fetch batch.
 */
class TopicPersistenceServiceTest {

    private PlatformTransactionManager txManager() {
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(tm.getTransaction(any())).thenReturn(status);
        return tm;
    }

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

    /** First INSERT throws (other writer won the race); the retry must merge, not throw. */
    @Test
    void duplicateInsertRaceRetriesAndMerges() {
        OpTopicRepository repo = mock(OpTopicRepository.class);
        OpTopic winner = new OpTopic();
        winner.id = 42L;
        winner.contentHash = "hash-race";
        winner.title = "某热搜";
        winner.itemCount = 3;
        winner.sourceCount = 1;
        winner.peakHotValue = 500L;

        // 1st attempt: nothing visible yet -> tries to insert
        // 2nd attempt (after the violation): the other writer's row is now visible
        when(repo.findByContentHash("hash-race"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(repo.saveAndFlush(any(OpTopic.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Unique index or primary key violation: UK_OP_TOPIC_HASH"))
                .thenAnswer(inv -> inv.getArgument(0));

        TopicPersistenceService service = new TopicPersistenceService(repo, txManager());

        OpTopic result = assertDoesNotThrow(() -> service.upsertByContentHash(candidate("hash-race")),
                "losing the insert race must merge into the winner, not throw");

        assertNotNull(result, "must return the merged topic");
        assertEquals(42L, result.id, "must return the row written by the other source");
        verify(repo, times(2)).findByContentHash("hash-race");
    }

    /** A successful insert path still behaves as before: save the candidate. */
    @Test
    void cleanInsertReturnsSavedTopic() {
        OpTopicRepository repo = mock(OpTopicRepository.class);
        when(repo.findByContentHash("hash-new")).thenReturn(Optional.empty());
        when(repo.saveAndFlush(any(OpTopic.class))).thenAnswer(inv -> {
            OpTopic t = inv.getArgument(0);
            t.id = 7L;
            return t;
        });

        TopicPersistenceService service = new TopicPersistenceService(repo, txManager());
        OpTopic result = service.upsertByContentHash(candidate("hash-new"));

        assertEquals(7L, result.id);
        assertEquals("hash-new", result.contentHash);
    }
}
