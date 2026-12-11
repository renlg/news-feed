package com.newsfeed.opinion.repository;

import com.newsfeed.opinion.model.OpHit;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OpHitRepository extends JpaRepository<OpHit, Long> {
    long countByHitAtBetween(LocalDateTime from, LocalDateTime to);
}
