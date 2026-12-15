package com.newsfeed.opinion;
import com.newsfeed.opinion.model.OpRawItem; import com.newsfeed.opinion.service.HotScoreNormalizer; import org.junit.jupiter.api.Test; import java.util.*; import static org.junit.jupiter.api.Assertions.*;
class HotScoreNormalizerTest { private OpRawItem x(Long v,Integer r){var x=new OpRawItem();x.hotValue=v;x.rank=r;return x;}
 @Test void numericBatch(){var a=List.of(x(50_000_000L,1),x(40_000_000L,2),x(100L,3),x(50L,4));new HotScoreNormalizer().normalize(a);assertEquals(List.of(100,77,30,15),a.stream().map(i->i.hotScore).toList());}
 @Test void rankOnly(){var a=List.of(x(null,1),x(null,2),x(null,3));new HotScoreNormalizer().normalize(a);assertEquals(List.of(100,98,96),a.stream().map(i->i.hotScore).toList());}
 @Test void allNull(){var a=List.of(x(null,null));new HotScoreNormalizer().normalize(a);assertNull(a.get(0).hotScore);}
 @Test void single(){var a=List.of(x(9L,null));new HotScoreNormalizer().normalize(a);assertEquals(100,a.get(0).hotScore);}
 @Test void nonPositiveFallsBackRank(){var a=List.of(x(0L,1),x(-1L,2));new HotScoreNormalizer().normalize(a);assertEquals(List.of(100,98),a.stream().map(i->i.hotScore).toList());}}
