package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpRawItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;

public interface OpRawItemRepository extends JpaRepository<OpRawItem, Long> {
    boolean existsBySourceIdAndExternalIdAndFetchedAt(Long sourceId, String externalId, LocalDateTime fetchedAt);
    List<OpRawItem> findBySourceIdAndFetchedAtBetween(Long sourceId, LocalDateTime from, LocalDateTime to);
}
