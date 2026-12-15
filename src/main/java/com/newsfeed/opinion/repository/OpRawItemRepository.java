package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpRawItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OpRawItemRepository extends JpaRepository<OpRawItem, Long> {
    interface TopicItemView {
        String getPlatform();
        String getDisplayName();
        String getTitle();
        String getUrl();
        Long getHotValue();
        Integer getRank();
        LocalDateTime getFetchedAt();
    }

    @Query("select s.platform as platform, s.displayName as displayName, i.title as title, i.url as url, "
            + "i.hotValue as hotValue, i.rank as rank, i.fetchedAt as fetchedAt "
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
}
