package com.newsfeed.opinion;
import com.newsfeed.opinion.service.TopicAiDedupService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TopicAiDedupServiceTest {
 @Test void similarChineseTitlesPass(){assertTrue(TopicAiDedupService.bigramOverlap("某明星官宣离婚","XX官宣离婚 双方已无商业关联")>=.5);}
 @Test void unrelatedTitlesFail(){assertTrue(TopicAiDedupService.bigramOverlap("某明星离婚","A股大涨")<.5);}
 @Test void ratiosAreObservable(){assertEquals(0.0,TopicAiDedupService.bigramOverlap("甲","乙"));}
}
