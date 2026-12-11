package com.newsfeed.opinion.model;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
@Entity @Table(name="op_metric_snapshot", indexes=@Index(name="idx_op_metric_target_time", columnList="target_type,target_id,metric,captured_at"))
public class OpMetricSnapshot {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="target_type", nullable=false, length=16) public String targetType;
 @Column(name="target_id", nullable=false) public Long targetId;
 @Column(nullable=false, length=32) public String metric;
 @Column(name="\"value\"", nullable=false, precision=18, scale=3) public BigDecimal value;
 @Column(name="captured_at", nullable=false) public LocalDateTime capturedAt;
}
