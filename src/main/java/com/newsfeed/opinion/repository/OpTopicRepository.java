package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpTopic;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import org.springframework.data.domain.Pageable;
public interface OpTopicRepository extends JpaRepository<OpTopic, Long> {
    Optional<OpTopic> findByContentHash(String contentHash);
    List<OpTopic> findTop10ByStatusOrderByPeakHotValueDesc(String status);
    List<OpTopic> findByOrderByLastSeenAtDesc(Pageable pageable);
    List<OpTopic> findByLastSeenAtAfterOrderByLastSeenAtDesc(java.time.LocalDateTime since, Pageable pageable);
}
