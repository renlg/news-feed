package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpTopicItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
public interface OpTopicItemRepository extends JpaRepository<OpTopicItem, OpTopicItem.Id> {
    List<OpTopicItem> findByIdTopicId(Long topicId);
    List<OpTopicItem> findByIdRawItemId(Long rawItemId);
}
