package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpRawItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OpRawItemRepository extends JpaRepository<OpRawItem, Long> {
    @Query("select count(distinct i.sourceId) from OpTopicItem ti join OpRawItem i on i.id=ti.id.rawItemId where ti.id.topicId=:topicId")
    long countDistinctSources(Long topicId);

    /**
     * Distinct sources on a topic EXCLUDING one source. Used by TopicMerger because the current
     * item's link row is not yet persisted when the merge runs, so its own source must be
     * excluded and then re-added exactly once — otherwise repeated reports by the same source
     * would inflate sourceCount.
     */
    @Query("select count(distinct i.sourceId) from OpTopicItem ti join OpRawItem i on i.id=ti.id.rawItemId "
            + "where ti.id.topicId=:topicId and i.sourceId<>:excludedSourceId")
    long countDistinctSourcesExcluding(Long topicId, Long excludedSourceId);
    interface TopicItemView {
        String getPlatform();
        String getDisplayName();
        String getTitle();
        String getUrl();
        Long getHotValue();
        /** Normalised 0-100 heat; must be selected below or the detail template
         *  (item.hotScore) throws a SpringEL evaluation error -> HTTP 500. */
        Integer getHotScore();
        Integer getRank();
        LocalDateTime getFetchedAt();
    }

    @Query("select s.platform as platform, s.displayName as displayName, i.title as title, i.url as url, "
            + "i.hotValue as hotValue, i.hotScore as hotScore, i.rank as rank, i.fetchedAt as fetchedAt "
            + "from OpTopicItem ti join OpRawItem i on i.id = ti.id.rawItemId join OpSource s on s.id = i.sourceId "
            + "where ti.id.topicId = :topicId order by i.fetchedAt desc")
    List<TopicItemView> findTopicItems(Long topicId);

    boolean existsBySourceIdAndExternalIdAndFetchedAt(Long sourceId, String externalId, LocalDateTime fetchedAt);
    boolean existsBySourceIdAndExternalId(Long sourceId, String externalId);
    boolean existsBySourceIdAndContentHash(Long sourceId, String contentHash);
    List<OpRawItem> findBySourceIdAndFetchedAtBetween(Long sourceId, LocalDateTime from, LocalDateTime to);
    @Modifying
    @Query("delete from OpRawItem i where i.fetchedAt < :cutoff")
    int deleteOlderThan(LocalDateTime cutoff);
    @Query("select i from OpRawItem i where i.hotScore is null and i.hotValue is not null and i.id > :after order by i.id")
    List<OpRawItem> findUnscoredHotAfter(Long after, org.springframework.data.domain.Pageable page);
}
