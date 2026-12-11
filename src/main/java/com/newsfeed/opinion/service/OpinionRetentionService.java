package com.newsfeed.opinion.service;

import com.newsfeed.opinion.repository.OpFetchBatchRepository;
import com.newsfeed.opinion.repository.OpRawItemRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OpinionRetentionService {
    private static final Logger log = LoggerFactory.getLogger(OpinionRetentionService.class);
    private final OpRawItemRepository raw;
    private final OpFetchBatchRepository batches;
    public OpinionRetentionService(OpRawItemRepository raw, OpFetchBatchRepository batches) {
        this.raw = raw;
        this.batches = batches;
    }
    @Transactional
    @Scheduled(cron = "0 0 2 * * *")
    public int purge() {
        int rawDeleted = raw.deleteOlderThan(LocalDateTime.now().minusDays(90));
        int batchDeleted = batches.deleteOlderThan(LocalDateTime.now().minusDays(180));
        log.info("Opinion retention removed {} raw items and {} fetch batches", rawDeleted, batchDeleted);
        return rawDeleted + batchDeleted;
    }
}
