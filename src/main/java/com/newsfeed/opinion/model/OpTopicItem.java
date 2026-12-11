package com.newsfeed.opinion.model;
import jakarta.persistence.*;
import java.util.Objects;
@Entity @Table(name="op_topic_item", indexes=@Index(name="idx_op_topic_item_raw", columnList="raw_item_id"))
public class OpTopicItem {
    @EmbeddedId public Id id;
    @Column(name="is_primary", nullable=false) public Boolean isPrimary=false;
    @Embeddable public static class Id {
        @Column(name="topic_id") public Long topicId;
        @Column(name="raw_item_id") public Long rawItemId;
        @Override public boolean equals(Object other) { if (this == other) return true; if (!(other instanceof Id id)) return false; return Objects.equals(topicId,id.topicId) && Objects.equals(rawItemId,id.rawItemId); }
        @Override public int hashCode() { return Objects.hash(topicId, rawItemId); }
    }
}
