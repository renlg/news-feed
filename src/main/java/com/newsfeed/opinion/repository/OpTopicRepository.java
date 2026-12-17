package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpTopic;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
public interface OpTopicRepository extends JpaRepository<OpTopic, Long> {
    Optional<OpTopic> findByContentHash(String contentHash);
    List<OpTopic> findTop10ByStatusOrderByPeakHotValueDesc(String status);
    /** Overview TOP10: rank by the normalised CURRENT score, newest first on ties.
     *  peakHotValue is a historical maximum that never decreases, so it kept yesterday's
     *  big stories pinned to the top forever. NULL scores sort last. */
    @Query("select t from OpTopic t where t.status = :status order by coalesce(t.currentHotScore, -1) desc, t.lastSeenAt desc")
    List<OpTopic> findHotTopics(java.lang.String status, Pageable pageable);
    @Query("select t from OpTopic t where t.status = :status and t.currentHotScore is not null and t.lastSeenAt >= :since")
    List<OpTopic> findTrendCandidates(String status, java.time.LocalDateTime since);
    List<OpTopic> findByOrderByLastSeenAtDesc(Pageable pageable);
    List<OpTopic> findByLastSeenAtAfterOrderByLastSeenAtDesc(java.time.LocalDateTime since, Pageable pageable);
    @Modifying @Query(value="update op_topic t set current_hot_score=(select r.hot_score from op_topic_item ti join op_raw_item r on r.id=ti.raw_item_id where ti.topic_id=t.id order by r.fetched_at desc, r.id desc limit 1), peak_hot_score=(select max(r.hot_score) from op_topic_item ti join op_raw_item r on r.id=ti.raw_item_id where ti.topic_id=t.id) where t.id in (:ids)", nativeQuery=true)
    int refreshHotScores(@org.springframework.data.repository.query.Param("ids") Collection<Long> ids);
}
