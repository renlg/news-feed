package com.newsfeed.opinion;

import com.newsfeed.opinion.model.OpSyncCursor;
import com.newsfeed.opinion.repository.OpSyncCursorRepository;
import com.newsfeed.service.FetchBackoff;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 退避公式 + cursor 主键语义。
 */
class FetchBackoffTest {

    @Test
    void backoffGrowsAndCaps() {
        assertEquals(15, FetchBackoff.delayMinutes(0));
        assertEquals(15, FetchBackoff.delayMinutes(-3));
        assertEquals(15, FetchBackoff.delayMinutes(1));
        assertEquals(30, FetchBackoff.delayMinutes(2));
        assertEquals(60, FetchBackoff.delayMinutes(3));
        assertEquals(120, FetchBackoff.delayMinutes(4));
        assertEquals(240, FetchBackoff.delayMinutes(5));
        assertEquals(240, FetchBackoff.delayMinutes(6));
        assertEquals(240, FetchBackoff.delayMinutes(99));
    }

    @Test
    void cursorFakeRepoWorksWithProxy() {
        Map<Long, OpSyncCursor> store = new HashMap<>();
        OpSyncCursorRepository repo = (OpSyncCursorRepository) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class[]{OpSyncCursorRepository.class},
                (p, m, a) -> {
                    if (m.getName().equals("findById")) return Optional.ofNullable(store.get((Long) a[0]));
                    if (m.getName().equals("save")) {
                        OpSyncCursor c = (OpSyncCursor) a[0];
                        store.put(c.sourceId, c);
                        return c;
                    }
                    return false;
                });
        OpSyncCursor c = new OpSyncCursor();
        c.sourceId = 5L; c.failCount = 2;
        repo.save(c);
        assertEquals(2, repo.findById(5L).orElseThrow().failCount);
        assertTrue(repo.findById(999L).isEmpty(), "cursor 用 op_source.id 做键，未命中应返回空");
    }
}
