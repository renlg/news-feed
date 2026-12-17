package com.newsfeed.opinion.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "op_topic", indexes = {
        @Index(name = "idx_op_topic_last_seen", columnList = "last_seen_at"),
        @Index(name = "idx_op_topic_status", columnList = "status")
}, uniqueConstraints = @UniqueConstraint(name = "uk_op_topic_hash", columnNames = "content_hash"))
public class OpTopic {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false, length = 500) public String title;
    @Column(name = "content_hash", nullable = false, length = 64) public String contentHash;
    @Column(nullable = false) public Long simhash;
    @Column(name = "first_seen_at", nullable = false) public LocalDateTime firstSeenAt;
    @Column(name = "last_seen_at", nullable = false) public LocalDateTime lastSeenAt;
    @Column(nullable = false) public Integer sourceCount = 0;
    @Column(nullable = false) public Integer itemCount = 0;
    public Long peakHotValue;
    @Column(name = "current_hot_score") public Integer currentHotScore;
    @Column(name = "peak_hot_score") public Integer peakHotScore;
    @Column(nullable = false, length = 16) public String status = "active";
    @Column(name = "created_at", nullable = false) public LocalDateTime createdAt;
    @Transient public Double trendScore;
}
