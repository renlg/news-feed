package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface OpAlertRepository extends JpaRepository<OpAlert, Long> {
    boolean existsByDedupKey(String dedupKey);
    List<OpAlert> findByStatusOrderByCreatedAtDesc(String status);
    List<OpAlert> findTop10ByOrderByCreatedAtDesc();
    long countByStatus(String status);
    @org.springframework.data.jpa.repository.Query("select a from OpAlert a where a.status='open' and a.notifiedAt is null and (a.notificationAttempts is null or a.notificationAttempts < 3) order by a.createdAt asc")
    List<OpAlert> findPendingNotifications(org.springframework.data.domain.Pageable pageable);
}
