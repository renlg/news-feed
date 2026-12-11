package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpRawItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OpRawItemRepository extends JpaRepository<OpRawItem, Long> {
    boolean existsBySourceIdAndExternalIdAndFetchedAt(Long sourceId, String externalId, LocalDateTime fetchedAt);
    List<OpRawItem> findBySourceIdAndFetchedAtBetween(Long sourceId, LocalDateTime from, LocalDateTime to);
    @Modifying
    @Query("delete from OpRawItem i where i.fetchedAt < :cutoff")
    int deleteOlderThan(LocalDateTime cutoff);
}
