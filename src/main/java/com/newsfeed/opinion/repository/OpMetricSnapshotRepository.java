package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpMetricSnapshot;
import java.util.List;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
public interface OpMetricSnapshotRepository extends JpaRepository<OpMetricSnapshot, Long> {
    List<OpMetricSnapshot> findTop50ByTargetTypeAndTargetIdOrderByCapturedAtDesc(String type, Long id);
    OpMetricSnapshot findTopByTargetTypeAndTargetIdAndMetricAndCapturedAtLessThanOrderByCapturedAtDesc(String type, Long id, String metric, LocalDateTime capturedAt);
    List<OpMetricSnapshot> findByTargetTypeAndTargetIdAndMetricOrderByCapturedAtAsc(String type, Long id, String metric);
}
