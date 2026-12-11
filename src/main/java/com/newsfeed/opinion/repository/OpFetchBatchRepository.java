package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpFetchBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface OpFetchBatchRepository extends JpaRepository<OpFetchBatch, Long> {
    Optional<OpFetchBatch> findTopBySourceIdOrderByStartedAtDesc(Long sourceId);
}
