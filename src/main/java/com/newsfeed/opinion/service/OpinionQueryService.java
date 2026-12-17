package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.stream.Collectors;

@Service
public class OpinionQueryService {
    private final OpTopicRepository topics; private final OpAlertRepository alerts; private final OpSourceRepository sources; private final OpKeywordRepository keywords; private final OpFetchBatchRepository batches;
    private final OpHitRepository hits; private final OpMetricSnapshotRepository metrics; private final OpRawItemRepository rawItems;
    public OpinionQueryService(OpTopicRepository topics, OpAlertRepository alerts, OpSourceRepository sources, OpKeywordRepository keywords,
            OpFetchBatchRepository batches, OpHitRepository hits, OpMetricSnapshotRepository metrics, OpRawItemRepository rawItems) {
        this.topics = topics; this.alerts = alerts; this.sources = sources; this.keywords = keywords; this.batches = batches;
        this.hits = hits; this.metrics = metrics; this.rawItems = rawItems;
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
        return batches.findAllByOrderByStartedAtDesc(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "startedAt")));
    }
    public Page<OpTopic> topicPage(int page, int size) { return topics.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "lastSeenAt"))); }
    public Map<String,Object> detail(Long id) {
        Map<String,List<Map<String,Object>>> series = new LinkedHashMap<>();
        for (String name : List.of("hot_score", "hot_value", "rank")) series.put(name, metrics.findByTargetTypeAndTargetIdAndMetricOrderByCapturedAtAsc("topic", id, name).stream().map(m -> Map.<String,Object>of("t", m.capturedAt.toString(), "v", m.value)).toList());
        return Map.of("topic", topics.findById(id).orElseThrow(), "items", rawItems.findTopicItems(id),
                "metrics", metrics.findTop50ByTargetTypeAndTargetIdOrderByCapturedAtDesc("topic", id),
                "metricSeries", series,
                "alerts", alerts.findAll().stream().filter(a -> id.equals(a.topicId)).collect(Collectors.toList()));
    }
    public List<OpAlert> alertsForStatus(String status) { return "all".equals(status) ? alerts.findAll() : alerts.findByStatusOrderByCreatedAtDesc(status); }
    public List<OpKeyword> allKeywords() { return keywords.findAll(); }
    public record SourceRow(OpSource source, String statusText, String statusClass, OpFetchBatch lastBatch) {}
    public List<SourceRow> sourcesWithBatches() {
        return sources.findAll().stream().map(source -> {
            OpFetchBatch batch = batches.findTopBySourceIdOrderByStartedAtDesc(source.id).orElse(null);
            String status = batch == null ? "never fetched" : batch.status;
            String css = "success".equals(status) ? "ok" : "failed".equals(status) ? "error" : "running".equals(status) ? "running" : "muted";
            return new SourceRow(source, status, css, batch);
        }).collect(Collectors.toList());
    }
}
