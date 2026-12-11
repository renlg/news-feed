package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpTopic;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface OpTopicRepository extends JpaRepository<OpTopic, Long> {
    Optional<OpTopic> findByContentHash(String contentHash);
    List<OpTopic> findTop10ByStatusOrderByPeakHotValueDesc(String status);
}
