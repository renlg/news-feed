package com.newsfeed.opinion.model;
import jakarta.persistence.*; import java.time.LocalDateTime;
@Entity @Table(name="op_topic_duplicate_review") public class OpTopicDuplicateReview {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id; @Column(name="topic_id",nullable=false) public Long topicId; @Column(name="candidate_topic_id",nullable=false) public Long candidateTopicId; @Column(name="ai_same_event") public Boolean aiSameEvent; @Column(name="ai_confidence") public Integer aiConfidence; @Column(name="ai_reason",length=500) public String aiReason; @Column(name="ai_model",length=100) public String aiModel; @Column(nullable=false,length=32) public String status="pending"; @Column(nullable=false) public Integer attempts=0; @Column(name="created_at",nullable=false) public LocalDateTime createdAt; @Column(name="reviewed_at") public LocalDateTime reviewedAt;
}
