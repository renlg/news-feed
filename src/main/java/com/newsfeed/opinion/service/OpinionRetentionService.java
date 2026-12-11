package com.newsfeed.opinion.service;
import com.newsfeed.opinion.repository.OpRawItemRepository;
import com.newsfeed.opinion.repository.OpFetchBatchRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
@Service public class OpinionRetentionService {
    private final OpRawItemRepository raw; private final OpFetchBatchRepository batches;
    public OpinionRetentionService(OpRawItemRepository raw, OpFetchBatchRepository batches) { this.raw=raw; this.batches=batches; }
    @Scheduled(cron="0 0 2 * * *") public void purge() { }
}
