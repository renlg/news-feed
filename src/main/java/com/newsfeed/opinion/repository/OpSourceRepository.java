package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpSource;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface OpSourceRepository extends JpaRepository<OpSource, Long> {
    Optional<OpSource> findByFeedSourceId(Long feedSourceId);
}
