package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpTopicDuplicateReview; import org.springframework.data.jpa.repository.*; import org.springframework.data.domain.*; import java.util.List;
public interface OpTopicDuplicateReviewRepository extends JpaRepository<OpTopicDuplicateReview,Long> {
    Page<OpTopicDuplicateReview> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<OpTopicDuplicateReview> findTop10ByStatusAndAttemptsLessThanOrderByCreatedAtAsc(String status,int attempts);

    /**
     * Confirmed same-event pairs as (topicId, candidateTopicId) projection, newest first.
     *
     * WHY a projection instead of findTop200ByStatus...: the previous implementation looped rows
     * and did 2 x findById per row (= up to 400 selects) on the ingest hot path, for EVERY
     * incoming item. This single query returns only the ids, and the caller batch-loads the
     * topics once via findAllById.
     */
    @Query("select r.topicId as topicId, r.candidateTopicId as candidateTopicId "
            + "from OpTopicDuplicateReview r where r.status='confirmed' order by r.createdAt desc")
    List<ConfirmedPair> findConfirmedPairs(Pageable pageable);

    interface ConfirmedPair {
        Long getTopicId();
        Long getCandidateTopicId();
    }
}
