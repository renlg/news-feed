package com.newsfeed.service;

import com.newsfeed.model.FeedSource;
import com.newsfeed.config.CanonicalTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.newsfeed.opinion.model.OpSyncCursor;
import com.newsfeed.opinion.repository.OpSourceRepository;
import com.newsfeed.opinion.repository.OpSyncCursorRepository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
public class FeedFetchService {

    private final FeedSourceService feedSourceService;
    private final FeedFetchWorker feedFetchWorker;
    private final OpSyncCursorRepository cursors;
    private final OpSourceRepository opinionSources;

    private final Set<Long> fetchingSourceIds = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    public FeedFetchService(FeedSourceService f, FeedFetchWorker w, OpSyncCursorRepository c, OpSourceRepository o) { feedSourceService=f;feedFetchWorker=w;cursors=c;opinionSources=o; }

    @Scheduled(fixedRate = 60000)
    public void fetchDueFeeds() {
        List<FeedSource> enabledSources = feedSourceService.findEnabled();
        LocalDateTime now = CanonicalTime.now();

        for (FeedSource source : enabledSources) {
            if ("data-sync".equalsIgnoreCase(source.getProtocol())) {
                continue;
            }
            if (fetchingSourceIds.contains(source.getId())) {
                log.debug("Feed source {} is still being fetched, skipping", source.getId());
                continue;
            }
            if (isDue(source, now)) {
                fetchingSourceIds.add(source.getId());
                feedFetchWorker.processSource(source);
            }
        }
    }

    public void markFetching(Long sourceId) {
        fetchingSourceIds.add(sourceId);
    }

    public void unmarkFetching(Long sourceId) {
        fetchingSourceIds.remove(sourceId);
    }

    public boolean isDue(FeedSource source, LocalDateTime now) {
        if (source.getLastFetchedAt() == null) {
            return true;
        }
        // op_sync_cursor 的主键是 op_source.id，不是 feed_source.id（两者不同：1-16 vs 203-215）。
        Long opinionSourceId = opinionSources.findByFeedSourceId(source.getId()).map(o -> o.id).orElse(null);
        OpSyncCursor cursor = opinionSourceId == null ? null : cursors.findById(opinionSourceId).orElse(null);
        int interval = cursor != null && cursor.failCount != null && cursor.failCount > 0
                ? FetchBackoff.delayMinutes(cursor.failCount) : source.getFetchIntervalMinutes() != null
                ? source.getFetchIntervalMinutes() : 15;
        return source.getLastFetchedAt().plusMinutes(interval).isBefore(now);
    }
}
