package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface OpAlertRepository extends JpaRepository<OpAlert, Long> {
    boolean existsByDedupKey(String dedupKey);
    List<OpAlert> findByStatusOrderByCreatedAtDesc(String status);
    List<OpAlert> findTop10ByOrderByCreatedAtDesc();
    long countByStatus(String status);
}
