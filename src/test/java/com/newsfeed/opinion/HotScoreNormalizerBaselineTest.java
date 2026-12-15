package com.newsfeed.opinion;
import com.newsfeed.opinion.model.*; import com.newsfeed.opinion.repository.*; import com.newsfeed.opinion.service.*; import org.junit.jupiter.api.*; import java.util.*; import static org.junit.jupiter.api.Assertions.*; import static org.mockito.Mockito.*;
class HotScoreNormalizerBaselineTest {
 private final OpSourceHotBaselineRepository repo=mock(OpSourceHotBaselineRepository.class); private final HotScoreNormalizer n=new HotScoreNormalizer(repo);
 private OpRawItem x(Long v,Integer r){var x=new OpRawItem();x.sourceId=1L;x.hotValue=v;x.rank=r;return x;}
 private OpSourceHotBaseline b(){var b=new OpSourceHotBaseline();b.sourceId=1L;b.sampleCount=100;b.minValue=10L;b.p50=100L;b.p75=200L;b.p90=400L;b.p99=800L;return b;}
 @BeforeEach void set(){when(repo.findAll()).thenReturn(List.of(b()));}
 @Test void stability(){var a=x(1_000_000L,1);var c=x(1_000_000L,1);n.normalize(List.of(a));n.normalize(List.of(c,x(50_000_000L,2),x(10L,3)));assertEquals(a.hotScore,c.hotScore);}
 @Test void anchorsAndClamp(){var b=b();when(repo.findAll()).thenReturn(List.of(b));var a=List.of(x(10L,1),x(100L,1),x(400L,1),x(800L,1),x(900L,1));n.normalize(a);assertEquals(List.of(0,50,90,100,100),a.stream().map(i->i.hotScore).toList());}
 @Test void monotonicAndDegenerate(){var b=b();b.p50=100L;b.p75=100L;when(repo.findAll()).thenReturn(List.of(b));var a=List.of(10L,50L,100L,200L,400L,800L).stream().map(v->x(v,1)).toList();n.normalize(a);for(int i=1;i<a.size();i++)assertTrue(a.get(i).hotScore>=a.get(i-1).hotScore);}
 @Test void fallbackRankAndNull(){var b=b();b.sampleCount=2;when(repo.findAll()).thenReturn(List.of(b));var a=Arrays.asList(x(100L,1),x(null,10),x(null,50),x(null,60),x(null,null));n.normalize(a);assertNotNull(a.get(0).hotScore);assertEquals(Arrays.asList(82,2,0,null),a.subList(1,5).stream().map(i->i.hotScore).toList());}
}
