package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpMetricSnapshot;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
public interface OpMetricSnapshotRepository extends JpaRepository<OpMetricSnapshot, Long> {
    List<OpMetricSnapshot> findTop50ByTargetTypeAndTargetIdOrderByCapturedAtDesc(String type, Long id);
}
