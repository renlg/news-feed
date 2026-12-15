package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*; import com.newsfeed.opinion.repository.*;
import java.util.*; import java.util.concurrent.atomic.AtomicReference;
import org.springframework.data.domain.PageRequest; import org.springframework.stereotype.Service; import org.springframework.transaction.support.TransactionTemplate;

@Service public class HotScoreBackfillService {
    private final OpRawItemRepository raw; private final OpTopicItemRepository links; private final OpTopicRepository topics; private final HotScoreNormalizer normalizer; private final TransactionTemplate tx;
    public HotScoreBackfillService(OpRawItemRepository r,OpTopicItemRepository l,OpTopicRepository t,HotScoreNormalizer n,TransactionTemplate tx){raw=r;links=l;topics=t;normalizer=n;this.tx=tx;}
    public Map<String,Integer> backfill(){int items=0; Set<Long> topicIds=new HashSet<>(); long[] cursor={0}; while(true){AtomicReference<Integer> n=new AtomicReference<>(0); List<Long> ids=tx.execute(status->{List<OpRawItem> batch=raw.findUnscoredHotAfter(cursor[0],PageRequest.of(0,500)); if(batch.isEmpty())return List.<Long>of(); normalizer.normalize(batch); raw.saveAll(batch); n.set(batch.size()); batch.forEach(i->links.findByIdRawItemId(i.id).forEach(x->topicIds.add(x.id.topicId))); return batch.stream().map(i->i.id).toList();}); if(ids==null||ids.isEmpty())break; cursor[0]=ids.get(ids.size()-1);items+=n.get(); try{Thread.sleep(50);}catch(InterruptedException e){Thread.currentThread().interrupt();break;} } if(!topicIds.isEmpty())tx.execute(s->{topics.refreshHotScores(topicIds);return null;}); System.out.println("backfill hotscore: items="+items+" topics="+topicIds.size()); return Map.of("items",items,"topics",topicIds.size()); }
}
