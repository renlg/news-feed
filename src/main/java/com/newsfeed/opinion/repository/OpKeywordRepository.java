package com.newsfeed.opinion.repository;
import com.newsfeed.opinion.model.OpKeyword;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface OpKeywordRepository extends JpaRepository<OpKeyword, Long> {
    List<OpKeyword> findByEnabledTrue();
    Optional<OpKeyword> findByWordAndGroupName(String word, String groupName);
}
