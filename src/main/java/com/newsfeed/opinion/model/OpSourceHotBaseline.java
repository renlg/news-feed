package com.newsfeed.opinion.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity @Table(name = "op_source_hot_baseline")
public class OpSourceHotBaseline {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name="source_id", nullable=false, unique=true) public Long sourceId;
    @Column(nullable=false) public Integer sampleCount;
    public Long p50, p75, p90, p99, minValue, maxValue;
    @Column(name="updated_at", nullable=false) public LocalDateTime updatedAt;
    @Transient public String displayName;
    @Transient public String platform;
}
