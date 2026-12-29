package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class OpinionQueryService {
    private final OpTopicRepository topics; private final OpAlertRepository alerts; private final OpSourceRepository sources; private final OpKeywordRepository keywords; private final OpFetchBatchRepository batches;
    private final OpHitRepository hits; private final OpMetricSnapshotRepository metrics; private final OpRawItemRepository rawItems; private final OpSyncCursorRepository cursors; private final OpAnalysisRepository analyses;
    public OpinionQueryService(OpTopicRepository topics, OpAlertRepository alerts, OpSourceRepository sources, OpKeywordRepository keywords,
            OpFetchBatchRepository batches, OpHitRepository hits, OpMetricSnapshotRepository metrics, OpRawItemRepository rawItems) {
        this(topics,alerts,sources,keywords,batches,hits,metrics,rawItems,null,null);
    }
    @Autowired
    public OpinionQueryService(OpTopicRepository topics, OpAlertRepository alerts, OpSourceRepository sources, OpKeywordRepository keywords,
            OpFetchBatchRepository batches, OpHitRepository hits, OpMetricSnapshotRepository metrics, OpRawItemRepository rawItems, OpSyncCursorRepository cursors, OpAnalysisRepository analyses) {
        this.topics = topics; this.alerts = alerts; this.sources = sources; this.keywords = keywords; this.batches = batches;
        this.hits = hits; this.metrics = metrics; this.rawItems = rawItems; this.cursors=cursors; this.analyses=analyses;
    }
    public Map<String,Object> overview() {
        LocalDate today = LocalDate.now();
        LocalDateTime start = today.atStartOfDay(), end = start.plusDays(1);
        int todayNew = batches.findAll().stream().filter(b -> b.finishedAt != null && !b.finishedAt.isBefore(start) && b.finishedAt.isBefore(end))
                .mapToInt(b -> b.newCount == null ? 0 : b.newCount).sum();
        LocalDateTime now = batches.findLatestSuccessfulStartedAt().orElseGet(LocalDateTime::now);
        List<OpTopic> hotTopics = trendTopics(now);
        return Map.of("todayNew", todayNew, "todayHits", hits.countByHitAtBetween(start, end),
                "hotTopics", hotTopics,
                "openAlerts", alerts.countByStatus("open"), "sourceCount", sources.count(),
                "recentAlerts", alerts.findTop10ByOrderByCreatedAtDesc(), "lastBatches", batchPage(0, 20).getContent());
    }
    List<OpTopic> trendTopics(LocalDateTime now) {
        return rankTrendTopics(topics.findTrendCandidates("active", now.minusDays(7)), now);
    }

    public static List<OpTopic> rankTrendTopics(List<OpTopic> candidates, LocalDateTime now) {
        return candidates.stream().filter(t -> staleHours(t.lastSeenAt, now) <= 24.0)
                .peek(t -> t.trendScore = trendScore(t.currentHotScore, t.lastSeenAt, now))
                .sorted(Comparator.comparing((OpTopic t) -> t.trendScore, Comparator.reverseOrder())
                        .thenComparing(t -> t.lastSeenAt, Comparator.reverseOrder())
                        .thenComparing(t -> t.id, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(10).toList();
    }

    static double trendScore(Integer baseScore, LocalDateTime lastSeenAt, LocalDateTime now) {
        return (baseScore == null ? 0 : baseScore) * Math.pow(2, -staleHours(lastSeenAt, now) / 6.0);
    }

    private static double staleHours(LocalDateTime lastSeenAt, LocalDateTime now) {
        return Math.max(0, Duration.between(lastSeenAt, now).toMinutes() / 60.0);
    }
    public Page<OpFetchBatch> batchPage(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        // NOTE: 不要用 findAllByOrderByStartedAtDesc(...) + Sort 组合 —— 派生方法已带 order by，
        // Sort 会再追加一个相同的排序键（order by started_at desc, started_at desc），
        // H2 2.3.232 在这种重复排序键 + 大数据量分页下会抛 NPE / 断开连接（线上 500 根因）。
        return batches.findAll(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "startedAt")));
    }
    public Page<OpTopic> topicPage(int page, int size) { return topics.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "lastSeenAt"))); }
    public Map<String,Object> detail(Long id) {
        Map<String,List<Map<String,Object>>> series = new LinkedHashMap<>();
        for (String name : List.of("hot_score", "hot_value", "rank")) series.put(name, metrics.findByTargetTypeAndTargetIdAndMetricOrderByCapturedAtAsc("topic", id, name).stream().map(m -> Map.<String,Object>of("t", m.capturedAt.toString(), "v", m.value)).toList());
        Map<String,Object> result=new LinkedHashMap<>(); result.put("topic", topics.findById(id).orElseThrow()); result.put("items", rawItems.findTopicItems(id));
        OpAnalysis aiSummary = analyses==null?null:analyses.findTopByTopicIdAndAnalysisTypeOrderByCreatedAtDesc(id,"summary").orElse(null);
        result.put("summary", aiSummary);
        result.put("summaryText", aiSummary==null?null:summaryText(aiSummary.resultJson));
        result.put("summarySentiment", aiSummary==null?null:summarySentiment(aiSummary.resultJson));
        result.put("metrics", metrics.findTop50ByTargetTypeAndTargetIdOrderByCapturedAtDesc("topic", id)); result.put("metricSeries", series);
        result.put("alerts", alerts.findAll().stream().filter(a -> id.equals(a.topicId)).collect(Collectors.toList()));
        return result;
    }
    public List<OpAlert> alertsForStatus(String status) { return "all".equals(status) ? alerts.findAll() : alerts.findByStatusOrderByCreatedAtDesc(status); }
    public List<OpKeyword> allKeywords() { return keywords.findAll(); }
    public record SourceRow(OpSource source, String statusText, String statusClass, OpFetchBatch lastBatch, int failCount, LocalDateTime lastSuccessAt) {}
    public List<SourceRow> sourcesWithBatches() {
        return sources.findAll().stream().map(source -> {
            OpFetchBatch batch = batches.findTopBySourceIdOrderByStartedAtDesc(source.id).orElse(null);
            String status = batch == null ? "never fetched" : batch.status;
            String css = "success".equals(status) ? "ok" : "failed".equals(status) ? "error" : "running".equals(status) ? "running" : "muted";
            OpSyncCursor c=cursors==null?null:cursors.findById(source.id).orElse(null);
            LocalDateTime successAt=c==null||c.lastSuccessBatchId==null?null:batches.findById(c.lastSuccessBatchId).map(x->x.finishedAt).orElse(null);
            return new SourceRow(source, status, css, batch, c==null||c.failCount==null?0:c.failCount, successAt);
        }).collect(Collectors.toList());
    }

    /** 从 op_analysis.result_json 里取摘要文本，解析失败返回 null（模板只做展示，不能因此 500）。 */
    public static String summaryText(String json) {
        String v = jsonField(json, "summary");
        return v == null || v.isBlank() ? null : v;
    }
    public static String summarySentiment(String json) {
        String v = jsonField(json, "sentiment");
        return v == null ? "neutral" : ("positive".equals(v) || "negative".equals(v)) ? v : "neutral";
    }
    private static String jsonField(String json, String field) {
        if (json == null) return null;
        try {
            com.fasterxml.jackson.databind.JsonNode n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json).path(field);
            return n.isTextual() ? n.asText() : null;
        } catch (Exception e) { return null; }
    }
}
