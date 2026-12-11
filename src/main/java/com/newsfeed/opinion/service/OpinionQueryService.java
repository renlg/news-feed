package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;

@Service
public class OpinionQueryService {
    public final OpTopicRepository topics; public final OpAlertRepository alerts; public final OpSourceRepository sources; public final OpKeywordRepository keywords; public final OpFetchBatchRepository batches;
    public OpinionQueryService(OpTopicRepository topics, OpAlertRepository alerts, OpSourceRepository sources, OpKeywordRepository keywords, OpFetchBatchRepository batches) { this.topics=topics; this.alerts=alerts; this.sources=sources; this.keywords=keywords; this.batches=batches; }
    public Map<String,Object> overview() { return Map.of("todayNew", batches.findAll().stream().filter(b -> b.finishedAt != null && b.finishedAt.toLocalDate().equals(java.time.LocalDate.now())).mapToInt(b -> b.newCount == null ? 0 : b.newCount).sum(), "todayHits", 0, "hotTopics", topics.findTop10ByStatusOrderByPeakHotValueDesc("active"), "openAlerts", alerts.findByStatusOrderByCreatedAtDesc("open").size(), "sourceCount", sources.count(), "keywordCount", keywords.count(), "recentAlerts", alerts.findByStatusOrderByCreatedAtDesc("open"), "lastBatches", batches.findAll()); }
    public Page<OpTopic> topicPage(int page, int size) { return topics.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "lastSeenAt"))); }
    public Map<String,Object> detail(Long id) { return Map.of("topic", topics.findById(id).orElseThrow(), "items", List.of(), "metrics", List.of(), "alerts", List.of()); }
}
