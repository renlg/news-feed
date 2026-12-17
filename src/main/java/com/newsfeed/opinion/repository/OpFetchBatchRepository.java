package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpFetchBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.*;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
public interface OpFetchBatchRepository extends JpaRepository<OpFetchBatch, Long> {
    Page<OpFetchBatch> findAllByOrderByStartedAtDesc(Pageable pageable);
    Optional<OpFetchBatch> findTopBySourceIdOrderByStartedAtDesc(Long sourceId);
    @Query("select max(b.startedAt) from OpFetchBatch b where b.status = 'success'")
    Optional<LocalDateTime> findLatestSuccessfulStartedAt();
    @Modifying
    @Query("delete from OpFetchBatch b where b.startedAt < :cutoff")
    int deleteOlderThan(LocalDateTime cutoff);
}
