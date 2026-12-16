package com.newsfeed.service;

import com.newsfeed.model.Article;
import com.newsfeed.model.FeedSource;
import com.newsfeed.config.CanonicalTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.newsfeed.opinion.service.OpinionIngestService;
import com.newsfeed.service.json.JsonFeedParser;
import java.io.IOException;

@Slf4j
@Service
public class FeedFetchWorker {

    /**
     * Serialises opinion ingestion across fetch threads.
     *
     * Why a lock HERE and not inside TopicPersistenceService: a lock placed inside a
     * @Transactional method is released before Spring commits, so two threads can both
     * pass the check-then-insert and hit
     * "Unique index or primary key violation: UK_OP_TOPIC_HASH". Holding it in the
     * caller means it spans the entire ingestItems() transaction INCLUDING its commit.
     * Not REQUIRES_NEW: that reintroduces the H2 nested-connection self-deadlock.
     */
    private static final Object INGEST_LOCK = new Object();

    private final FeedSourceService feedSourceService;
    private final ArticleService articleService;
    private final List<FeedParser> feedParsers;
    private final FetchLogService fetchLogService;
    private final FeedFetchService feedFetchService;
    private final OpinionIngestService opinionIngestService;

    @Value("${newsfeed.fetch.max-articles-per-feed:500}")
    private int maxArticlesPerFeed;

    private final Map<String, FeedParser> parserMap = new HashMap<>();

    public FeedFetchWorker(FeedSourceService feedSourceService,
                           ArticleService articleService,
                           List<FeedParser> feedParsers,
                           FetchLogService fetchLogService,
                           @Lazy FeedFetchService feedFetchService,
                           OpinionIngestService opinionIngestService) {
        this.feedSourceService = feedSourceService;
        this.articleService = articleService;
        this.feedParsers = feedParsers;
        this.fetchLogService = fetchLogService;
        this.feedFetchService = feedFetchService;
        this.opinionIngestService = opinionIngestService;
    }

    private FeedParser getParser(String protocol) {
        if (parserMap.isEmpty()) {
            for (FeedParser parser : feedParsers) {
                parserMap.put(parser.supportedProtocol().toUpperCase(), parser);
            }
        }
        return parserMap.getOrDefault(protocol.toUpperCase(),
                parserMap.get("RSS"));
    }

    @Async("fetchExecutor")
    public void processSource(FeedSource source) {
        if (!Boolean.TRUE.equals(source.getEnabled())) {
            log.info("Feed '{}' is disabled, skipping fetch", source.getName());
            return;
        }
        if ("data-sync".equalsIgnoreCase(source.getProtocol())) {
            log.info("Feed '{}' is data-sync source, skipping rss fetch", source.getName());
            return;
        }
        feedFetchService.markFetching(source.getId());
        com.newsfeed.opinion.model.OpFetchBatch opinionBatch = null;
        try {
            int saved = 0;
            try {
                FeedParser parser = getParser(source.getProtocol());
                boolean opinion = "hotlist".equalsIgnoreCase(source.getCategory())
                        || "article".equalsIgnoreCase(source.getCategory());
                if (opinion) {
                    opinionBatch = opinionIngestService.begin(source, 0);
                }
                if (opinion && "JSON".equalsIgnoreCase(source.getProtocol())
                        && parser instanceof JsonFeedParser jsonParser) {
                    var items = jsonParser.parseItems(source.getUrl(), source);
                    opinionBatch.itemCount = items.size();
                    synchronized (INGEST_LOCK) {
                        opinionIngestService.ingestItems(opinionBatch, source, items);
                    }
                    var batch = opinionIngestService.finish(opinionBatch, opinionBatch.newCount);
                    feedSourceService.updateLastFetchedAt(source.getId());
                    fetchLogService.logSuccess(source.getId(), source.getName(), batch.newCount);
                    return;
                }
                List<Article> articles = parser.parse(source.getUrl(), source);
                if (opinion) {
                    var items = opinionIngestService.convertArticles(articles);
                    opinionBatch.itemCount = items.size();
                    synchronized (INGEST_LOCK) {
                        opinionIngestService.ingestItems(opinionBatch, source, items);
                    }
                    var batch = opinionIngestService.finish(opinionBatch, opinionBatch.newCount);
                    feedSourceService.updateLastFetchedAt(source.getId());
                    fetchLogService.logSuccess(source.getId(), source.getName(), batch.newCount);
                    return;
                }

                if (!articles.isEmpty()) {
                    int totalParsed = articles.size();
                    LocalDateTime cutoff = CanonicalTime.now().minusDays(30);
                    articles = articles.stream()
                            .filter(a -> {
                                LocalDateTime articleTime = a.getPublishedAt() != null
                                        ? a.getPublishedAt() : a.getFetchedAt();
                                return articleTime != null && articleTime.isAfter(cutoff);
                            })
                            .toList();
                    int skippedOld = totalParsed - articles.size();

                    int limit = Math.min(articles.size(), maxArticlesPerFeed);
                    saved = articleService.saveArticles(articles.subList(0, limit));
                    log.info("Feed '{}': parsed {} articles, skipped {} old, saved {} new",
                            source.getName(), totalParsed, skippedOld, saved);
                }

                feedSourceService.updateLastFetchedAt(source.getId());
                fetchLogService.logSuccess(source.getId(), source.getName(), saved);
            } catch (Exception e) {
                if (opinionBatch != null && "running".equals(opinionBatch.status)) {
                    if (isExternalDataError(e)) opinionIngestService.noData(opinionBatch, e);
                    else opinionIngestService.fail(opinionBatch, e);
                }
                log.error("Error processing feed '{}': {}", source.getName(), e.getMessage(), e);
                fetchLogService.logFailure(source.getId(), source.getName(), e.getMessage());
                // Still stamp the attempt: without this, isDue() sees lastFetchedAt==null and
                // retries every 60s forever when a source fails (e.g. upstream 403). The
                // configured interval (15/60 min) must apply to failures too.
                feedSourceService.updateLastFetchedAt(source.getId());
            }
        } finally {
            feedFetchService.unmarkFetching(source.getId());
        }
    }

    private boolean isExternalDataError(Exception error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof IOException) return true;
            current = current.getCause();
        }
        String message = String.valueOf(error.getMessage()).toLowerCase();
        return message.contains("failed to parse json feed")
                || message.contains("http status") || message.contains("http 状态")
                || message.contains("feed server returned http");
    }
}
