package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpSourceHotBaseline;
import com.newsfeed.opinion.repository.OpSourceHotBaselineRepository;
import java.time.*; import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional;

@Service public class HotBaselineService {
    private final OpSourceHotBaselineRepository repo;
    public HotBaselineService(OpSourceHotBaselineRepository repo){this.repo=repo;}
    @Scheduled(cron="0 30 3 * * *") public void scheduledRefresh(){refresh();}
    @Transactional public int refresh(){ LocalDateTime since=LocalDateTime.now().minusDays(7); int count=0;
        for(Long source:repo.findSourceIdsWithHotValuesSince(since)){List<Long> v=repo.findHotValuesSince(source,since,PageRequest.of(0,20000)); if(v.isEmpty())continue; OpSourceHotBaseline b=repo.findBySourceId(source).orElseGet(OpSourceHotBaseline::new); b.sourceId=source;b.sampleCount=v.size();b.minValue=v.get(0);b.maxValue=v.get(v.size()-1);b.p50=q(v,50);b.p75=q(v,75);b.p90=q(v,90);b.p99=q(v,99);b.updatedAt=LocalDateTime.now();repo.save(b);count++;} System.out.println("hot baseline refreshed sources="+count); return count; }
    private Long q(List<Long> v,int p){return v.get((int)Math.ceil(p/100.0*v.size())-1);}
}
