package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpSourceHotBaseline;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import java.time.LocalDateTime;
import java.util.*;

public interface OpSourceHotBaselineRepository extends JpaRepository<OpSourceHotBaseline, Long> {
    @Query("select distinct i.sourceId from OpRawItem i where i.hotValue is not null and i.fetchedAt >= :since")
    List<Long> findSourceIdsWithHotValuesSince(LocalDateTime since);
    @Query("select i.hotValue from OpRawItem i where i.sourceId=:sourceId and i.hotValue is not null and i.fetchedAt >= :since order by i.hotValue")
    List<Long> findHotValuesSince(Long sourceId, LocalDateTime since, Pageable page);
    Optional<OpSourceHotBaseline> findBySourceId(Long sourceId);
}
