package com.newsfeed.opinion;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import com.newsfeed.opinion.service.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 项1：op_sync_cursor 维护 + 连续 3 次失败发 source_unhealthy 告警。
 * 全部用 Proxy 手写假 repo（VM 上 Mockito 会挂）。
 */
class SourceHealthTest {

    /** 假仓库容器：按接口类型返回 Proxy，行为由 lambda 决定。 */
    static <T> T fake(Class<T> iface, java.util.function.BiFunction<String, Object[], Object> handler) {
        return iface.cast(Proxy.newProxyInstance(SourceHealthTest.class.getClassLoader(), new Class[]{iface},
                (p, m, a) -> {
                    Object r = handler.apply(m.getName(), a == null ? new Object[0] : a);
                    if (r != NOT_HANDLED) return r;
                    return defaultValue(m.getReturnType());
                }));
    }
    static final Object NOT_HANDLED = new Object();
    static Object defaultValue(Class<?> t) {
        if (t == Optional.class) return Optional.empty();
        if (t == boolean.class || t == Boolean.class) return false;
        if (t == int.class || t == Integer.class) return 0;
        if (t == long.class || t == Long.class) return 0L;
        if (t == List.class) return List.of();
        return null;
    }

    /** 构造一个可观测的 ingest service；cursor/alerts/sources 用内存 Map 承载。 */
    static class Harness {
        final Map<Long, OpSyncCursor> cursorStore = new HashMap<>();
        final Map<String, OpAlert> alertStore = new LinkedHashMap<>();
        final Map<Long, OpFetchBatch> batchStore = new HashMap<>();
        final OpSource source = new OpSource();
        final OpinionIngestService svc;
        long nextId = 1;

        Harness() {
            source.id = 7L; source.displayName = "测试源"; source.platform = "json"; source.sourceType = "hotlist";
            OpSyncCursorRepository cursors = fake(OpSyncCursorRepository.class, (n, a) -> switch (n) {
                case "findById" -> Optional.ofNullable(cursorStore.get(a[0]));
                case "save" -> { OpSyncCursor c = (OpSyncCursor) a[0]; cursorStore.put(c.sourceId, c); yield c; }
                default -> NOT_HANDLED;
            });
            OpAlertRepository alerts = fake(OpAlertRepository.class, (n, a) -> switch (n) {
                case "existsByDedupKey" -> alertStore.containsKey(a[0]);
                case "save" -> { OpAlert x = (OpAlert) a[0]; alertStore.put(x.dedupKey, x); yield x; }
                default -> NOT_HANDLED;
            });
            OpSourceRepository sources = fake(OpSourceRepository.class, (n, a) -> {
                if ("findById".equals(n) && Long.valueOf(7L).equals(a[0])) return Optional.of(source);
                if ("findByFeedSourceId".equals(n)) return Optional.of(source);
                return NOT_HANDLED;
            });
            OpFetchBatchRepository batches = fake(OpFetchBatchRepository.class, (n, a) -> switch (n) {
                case "save" -> { OpFetchBatch b = (OpFetchBatch) a[0]; if (b.id == null) b.id = nextId++; batchStore.put(b.id, b); yield b; }
                case "findById" -> Optional.ofNullable(batchStore.get(a[0]));
                default -> NOT_HANDLED;
            });
            OpRawItemRepository raw = fake(OpRawItemRepository.class, (n, a) -> NOT_HANDLED);
            OpKeywordRepository keywords = fake(OpKeywordRepository.class, (n, a) -> NOT_HANDLED);
            OpHitRepository hits = fake(OpHitRepository.class, (n, a) -> NOT_HANDLED);
            OpMetricSnapshotRepository metrics = fake(OpMetricSnapshotRepository.class, (n, a) -> NOT_HANDLED);
            OpTopicItemRepository topicItems = fake(OpTopicItemRepository.class, (n, a) -> NOT_HANDLED);

            svc = new OpinionIngestService(sources, batches, raw, keywords, hits, metrics, alerts, topicItems,
                    new KeywordMatcher(), new TopicMerger(fake(OpTopicRepository.class, (n, a) -> NOT_HANDLED)), new AlertRuleEngine(), new SimHashService(),
                    new HotScoreNormalizer(), cursors);
        }
    }

    private OpFetchBatch begin(Harness h) {
        com.newsfeed.model.FeedSource feed = new com.newsfeed.model.FeedSource();
        feed.setId(203L);
        return h.svc.begin(feed, 10);
    }

    @Test
    void successResetsFailCount() {
        Harness h = new Harness();
        OpSyncCursor pre = new OpSyncCursor();
        pre.sourceId = 7L; pre.failCount = 2;
        h.cursorStore.put(7L, pre);

        h.svc.finish(begin(h), 3);

        assertEquals(0, h.cursorStore.get(7L).failCount, "成功必须把 failCount 清零");
        assertNotNull(h.cursorStore.get(7L).lastSuccessBatchId);
        assertNull(h.cursorStore.get(7L).circuitOpenUntil);
    }

    @Test
    void threeFailuresRaiseExactlyOneAlert() {
        Harness h = new Harness();

        for (int i = 0; i < 3; i++) h.svc.fail(begin(h), new IllegalStateException("boom-" + i));

        assertEquals(3, h.cursorStore.get(7L).failCount);
        assertEquals(1, h.alertStore.size(), "满 3 次失败应恰好产出 1 条告警");
        OpAlert a = h.alertStore.values().iterator().next();
        assertEquals("source_unhealthy", a.ruleCode);
        assertEquals("warning", a.level);
        assertEquals("open", a.status);
        assertTrue(a.title.contains("测试源"), "标题应带源名: " + a.title);
        assertTrue(a.detail.contains("sourceId=7"), "detail 应带 sourceId: " + a.detail);
        assertTrue(a.detail.contains("boom-2"), "detail 应带最后一次错误信息: " + a.detail);
        assertNull(a.topicId, "源级告警没有 topicId");

        // 第 4、5 次失败不应再新增告警
        h.svc.fail(begin(h), new IllegalStateException("boom-3"));
        h.svc.fail(begin(h), new IllegalStateException("boom-4"));
        assertEquals(5, h.cursorStore.get(7L).failCount);
        assertEquals(1, h.alertStore.size(), "超过阈值后不得每批都发新告警");
    }

    @Test
    void noDataDoesNotIncrementFailCount() {
        Harness h = new Harness();
        h.svc.noData(begin(h), new IllegalStateException("empty"));
        assertEquals(0, h.cursorStore.get(7L).failCount, "no_data 不算失败");
        assertTrue(h.alertStore.isEmpty());
    }

    @Test
    void noChangeDoesNotIncrementFailCount() {
        Harness h = new Harness();
        h.svc.finish(begin(h), 0); // finish 且 newCount=0 → no_change
        assertEquals("no_change", h.batchStore.get(1L).status);
        assertEquals(0, h.cursorStore.get(7L).failCount, "no_change 不算失败");
    }

    @Test
    void beginDoesNotMarkSuccess() {
        Harness h = new Harness();
        begin(h);
        OpSyncCursor c = h.cursorStore.get(7L);
        assertTrue(c == null || c.lastSuccessBatchId == null,
                "begin() 只是建批次，绝不能当成成功写入 cursor");
    }
}
