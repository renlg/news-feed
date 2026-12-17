package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import com.newsfeed.service.json.JsonFeedItem;
import com.newsfeed.model.FeedSource;
import com.newsfeed.model.Article;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class OpinionIngestService {
    private final OpSourceRepository sources;
    private final OpFetchBatchRepository batches;
    private final OpRawItemRepository rawItems;
    private final OpKeywordRepository keywords;
    private final OpHitRepository hits;
    private final OpMetricSnapshotRepository metrics;
    private final OpAlertRepository alerts;
    private final OpTopicItemRepository topicItems;
    private final KeywordMatcher matcher;
    private final TopicMerger merger;
    private final AlertRuleEngine rules;
    private final SimHashService simHashes;
    private final HotScoreNormalizer normalizer;
    private final OpSyncCursorRepository cursors;

    public OpinionIngestService(OpSourceRepository sources, OpFetchBatchRepository batches, OpRawItemRepository rawItems,
            OpKeywordRepository keywords, OpHitRepository hits, OpMetricSnapshotRepository metrics,
            OpAlertRepository alerts, OpTopicItemRepository topicItems, KeywordMatcher matcher,
            TopicMerger merger, AlertRuleEngine rules, SimHashService simHashes, HotScoreNormalizer normalizer) {
        this(sources,batches,rawItems,keywords,hits,metrics,alerts,topicItems,matcher,merger,rules,simHashes,normalizer,null);
    }
    @Autowired
    public OpinionIngestService(OpSourceRepository sources, OpFetchBatchRepository batches, OpRawItemRepository rawItems,
            OpKeywordRepository keywords, OpHitRepository hits, OpMetricSnapshotRepository metrics,
            OpAlertRepository alerts, OpTopicItemRepository topicItems, KeywordMatcher matcher,
            TopicMerger merger, AlertRuleEngine rules, SimHashService simHashes, HotScoreNormalizer normalizer,
            OpSyncCursorRepository cursors) {
        this.sources = sources; this.batches = batches; this.rawItems = rawItems; this.keywords = keywords;
        this.hits = hits; this.metrics = metrics; this.alerts = alerts; this.topicItems = topicItems;
        this.matcher = matcher; this.merger = merger; this.rules = rules;
        this.simHashes = simHashes;
        this.normalizer = normalizer;
        this.cursors = cursors;
    }

    @Transactional
    public OpFetchBatch ingest(FeedSource feed, List<JsonFeedItem> items) {
        OpFetchBatch batch = begin(feed, items.size());
        try {
            ingestItems(batch, feed, items);
            return finish(batch, batch.newCount);
        } catch (RuntimeException e) {
            fail(batch, e);
            throw e;
        }
    }

    @Transactional
    public OpFetchBatch begin(FeedSource feed, int expected) {
        OpSource source = sources.findByFeedSourceId(feed.getId()).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        OpFetchBatch batch = new OpFetchBatch();
        batch.sourceId = source.id; batch.startedAt = now; batch.status = "running"; batch.itemCount = expected;
        return batches.save(batch);
    }

    @Transactional
    public void ingestItems(OpFetchBatch batch, FeedSource feed, List<JsonFeedItem> items) {
        int saved = 0;
        OpSource source = sources.findByFeedSourceId(feed.getId()).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        List<OpRawItem> normalized = items.stream().map(item -> toRaw(source.id, batch.id, item, now)).toList();
        normalizer.normalize(normalized);
        Map<Long, OpMetricSnapshot> previousByTopic = new HashMap<>();
        for (OpRawItem raw : normalized) {
            if ((raw.externalId != null && rawItems.existsBySourceIdAndExternalId(raw.sourceId, raw.externalId))
                    || rawItems.existsBySourceIdAndContentHash(raw.sourceId, raw.contentHash)) continue;
            raw = rawItems.save(raw); saved++;
            TopicMerger.Result merged = merger.merge(raw);
            OpTopicItem link = new OpTopicItem(); link.id = new OpTopicItem.Id(); link.id.topicId = merged.topic().id; link.id.rawItemId = raw.id; link.isPrimary = merged.isNew(); topicItems.save(link);
            for (OpKeyword keyword : keywords.findByEnabledTrue()) {
                if (!matcher.matches(keyword, raw.title + " " + Optional.ofNullable(raw.contentText).orElse(""))) continue;
                OpHit hit = new OpHit(); hit.rawItemId = raw.id; hit.keywordId = keyword.id; hit.matchedText = raw.title; hit.hitAt = now; hits.save(hit);
                createAlert(rules.keywordNegative(keyword), merged.topic(), raw, keyword, now);
            }
            createAlert(rules.rankTop3(raw, true), merged.topic(), raw, null, now);
            int sourceCount = merged.topic().sourceCount == null ? 1 : merged.topic().sourceCount;
            createAlert(rules.crossSource3(sourceCount), merged.topic(), raw, null, now);
            if (raw.hotScore != null) {
                // 缓存批次开始前的快照，避免同批次同 topic 的 raw 互相比较。
                OpMetricSnapshot previous = previousByTopic.computeIfAbsent(merged.topic().id,
                        id -> metrics.findTopByTargetTypeAndTargetIdAndMetricAndCapturedAtLessThanOrderByCapturedAtDesc("topic", id, "hot_score", now));
                if (previous != null && previous.capturedAt != null && java.time.Duration.between(previous.capturedAt, now).toHours() <= 24)
                    createAlert(rules.growth2x(previous.value.longValue(), raw.hotScore.longValue()), merged.topic(), raw, null, now);
            }
            metric(merged.topic().id, "hot_value", raw.hotValue, now);
            metric(merged.topic().id, "hot_score", raw.hotScore == null ? null : raw.hotScore.longValue(), now);
            metric(merged.topic().id, "rank", raw.rank == null ? null : raw.rank.longValue(), now);
        }
        batch.newCount = saved;
    }

    @Transactional
    public OpFetchBatch finish(OpFetchBatch batch, int newCount) {
        batch.newCount = newCount;
        batch.status = newCount > 0 ? "success" : "no_change";
        batch.finishedAt = LocalDateTime.now();
        batch.durationMs = java.time.Duration.between(batch.startedAt, batch.finishedAt).toMillis();
        OpFetchBatch saved = batches.save(batch);
        // 只有 success 才清零 failCount；no_change 不算失败但也不算成功恢复
        if ("success".equals(saved.status)) syncSuccess(saved);
        else syncNeutral(saved);
        return saved;
    }

    @Transactional
    public void fail(OpFetchBatch batch, Exception error) {
        batch.status = "failed";
        batch.finishedAt = LocalDateTime.now();
        batch.errorMessage = error.getMessage();
        batch.durationMs = java.time.Duration.between(batch.startedAt, batch.finishedAt).toMillis();
        batches.save(batch); syncFailure(batch);
    }

    @Transactional
    public void noData(OpFetchBatch batch, Exception error) {
        batch.status = "no_data";
        batch.finishedAt = LocalDateTime.now();
        batch.errorMessage = error.getMessage();
        batch.durationMs = java.time.Duration.between(batch.startedAt, batch.finishedAt).toMillis();
        batches.save(batch); syncNeutral(batch);
    }
    private OpSyncCursor cursor(Long id) { OpSyncCursor c=cursors.findById(id).orElseGet(()->{OpSyncCursor x=new OpSyncCursor();x.sourceId=id;return x;}); return c; }
    private void syncSuccess(OpFetchBatch b) { if(cursors==null)return; OpSyncCursor c=cursor(b.sourceId);c.failCount=0;c.lastFetchedAt=b.finishedAt;c.lastSuccessBatchId=b.id;c.circuitOpenUntil=null;cursors.save(c); }
    private void syncNeutral(OpFetchBatch b) { if(cursors==null)return; OpSyncCursor c=cursor(b.sourceId);c.lastFetchedAt=b.finishedAt;cursors.save(c); }
    private void syncFailure(OpFetchBatch b) { if(cursors==null)return; OpSyncCursor c=cursor(b.sourceId);c.failCount=(c.failCount==null?0:c.failCount)+1;c.lastFetchedAt=b.finishedAt;cursors.save(c);if(c.failCount==3){OpSource s=sources.findById(b.sourceId).orElse(null);AlertRuleEngine.Rule r=rules.sourceUnhealthy(c.failCount);if(s!=null&&r!=null){String e=java.util.Objects.toString(b.errorMessage,"");OpAlert a=new OpAlert();a.level=r.level();a.ruleCode=r.code();a.title="源异常："+s.displayName;a.detail="sourceId="+b.sourceId+", failCount="+c.failCount+", error="+e.substring(0,Math.min(200,e.length()));a.topicId=null;a.createdAt=b.finishedAt;a.status="open";a.dedupKey=rules.dedupKey(r.code(),b.sourceId,b.finishedAt);if(!alerts.existsByDedupKey(a.dedupKey))alerts.save(a);}} }

    public List<JsonFeedItem> convertArticles(List<Article> articles) {
        return articles.stream().map(a -> new JsonFeedItem(null, a.getTitle(), a.getLink(),
                a.getAuthor(), a.getContent(), null, null, null, "{}", a.getPublishedAt())).toList();
    }

    private OpRawItem toRaw(Long sourceId, Long batchId, JsonFeedItem item, LocalDateTime now) {
        OpRawItem raw = new OpRawItem(); raw.sourceId = sourceId; raw.batchId = batchId; raw.externalId = item.externalId(); raw.title = item.title(); raw.url = item.url(); raw.author = item.author(); raw.contentText = item.contentText(); raw.rank = item.rank(); raw.hotValue = item.hotValue(); raw.label = item.label(); raw.extraJson = item.extraJson(); raw.publishedAt = item.publishedAt(); raw.fetchedAt = now; raw.contentHash = sha256(item.title().trim().toLowerCase(Locale.ROOT)); raw.simhash = simHashes.hash(item.title()); return raw;
    }
    private void metric(Long id, String name, Long value, LocalDateTime at) { if (value == null) return; OpMetricSnapshot m = new OpMetricSnapshot(); m.targetType = "topic"; m.targetId = id; m.metric = name; m.value = java.math.BigDecimal.valueOf(value); m.capturedAt = at; metrics.save(m); }
    private void createAlert(AlertRuleEngine.Rule rule, OpTopic topic, OpRawItem raw, OpKeyword keyword, LocalDateTime now) { if (rule == null) return; String key = rules.dedupKey(rule.code(), topic.id, now); if (alerts.existsByDedupKey(key)) return; OpAlert alert = new OpAlert(); alert.topicId = topic.id; alert.rawItemId = raw.id; alert.keywordId = keyword == null ? null : keyword.id; alert.level = rule.level(); alert.ruleCode = rule.code(); alert.title = raw.title; alert.detail = rule.detail(); alert.createdAt = now; alert.status = "open"; alert.dedupKey = key; alerts.save(alert); }
    private String sha256(String value) { try { byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)); StringBuilder result = new StringBuilder(); for (byte b : bytes) result.append(String.format("%02x", b)); return result.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }
}
