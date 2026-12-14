package com.newsfeed.opinion.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "op_source", indexes = {
        @Index(name = "idx_op_source_platform", columnList = "platform"),
        @Index(name = "idx_op_source_enabled", columnList = "enabled")
})
public class OpSource {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Transient public OpFetchBatch lastBatch;
    @Column(name = "feed_source_id", nullable = false, unique = true) public Long feedSourceId;
    @Column(nullable = false, length = 32) public String platform;
    @Column(name = "source_type", nullable = false, length = 16) public String sourceType;
    @Column(name = "display_name", nullable = false, length = 100) public String displayName;
    @Column(nullable = false) public Boolean enabled = true;
    @Column(nullable = false) public Integer weight = 5;
    @Column(name = "created_at", nullable = false) public LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false) public LocalDateTime updatedAt;
}
