package com.newsfeed.opinion.controller;
import com.newsfeed.opinion.model.*; import com.newsfeed.opinion.repository.*; import com.newsfeed.opinion.service.OpinionQueryService; import com.newsfeed.service.FeedFetchWorker; import com.newsfeed.repository.FeedSourceRepository; import java.util.*; import org.springframework.http.*; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/opinion") public class OpinionApiController {
 private final OpinionQueryService query; private final OpAlertRepository alerts; private final OpKeywordRepository keywords; private final OpSourceRepository sources; private final FeedSourceRepository feeds; private final FeedFetchWorker worker; private final com.newsfeed.opinion.repository.OpFetchBatchRepository batches; private final OpTopicDuplicateReviewRepository duplicates;
 public OpinionApiController(OpinionQueryService q,OpAlertRepository a,OpKeywordRepository k,OpSourceRepository s,FeedSourceRepository f,FeedFetchWorker w,com.newsfeed.opinion.repository.OpFetchBatchRepository b,OpTopicDuplicateReviewRepository d){query=q;alerts=a;keywords=k;sources=s;feeds=f;worker=w;batches=b;duplicates=d;}
 @GetMapping("/duplicates") public Object duplicates(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size){return duplicates.findAllByOrderByCreatedAtDesc(org.springframework.data.domain.PageRequest.of(Math.max(0,page),Math.max(1,Math.min(100,size))));}
 @GetMapping("/overview") public Object overview(){return query.overview();}
 @GetMapping("/topics") public Object topics(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size){return query.topicPage(page,size);}
 @GetMapping("/batches") public Object batchList(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return query.batchPage(page,size);}
 @GetMapping("/topics/{id}") public Object detail(@PathVariable Long id){return query.detail(id);}
 @GetMapping("/alerts") public Object alertList(@RequestParam(defaultValue="open")String status){return alerts.findByStatusOrderByCreatedAtDesc(status);}
 @PostMapping("/alerts/{id}/{action}") public Object alertAction(@PathVariable Long id,@PathVariable String action){OpAlert a=alerts.findById(id).orElseThrow();a.status=action.equals("ack")?"acked":action.equals("ignore")?"ignored":"closed";return alerts.save(a);}
 @GetMapping("/sources") public Object sourceList(){return sources.findAll();}
 @PostMapping("/sources/{id}/fetch") public Object fetch(@PathVariable Long id){OpSource source=sources.findById(id).orElseThrow();feeds.findById(source.feedSourceId).ifPresent(worker::processSource);var batch=batches.findTopBySourceIdOrderByStartedAtDesc(source.id).orElseThrow();return Map.of("sourceId",id,"status",batch.status,"itemCount",batch.itemCount,"newCount",batch.newCount);}
 @GetMapping("/keywords") public Object keywordList(){return keywords.findAll();}
 @PostMapping("/keywords") public OpKeyword create(@RequestBody OpKeyword k){return keywords.save(k);}
 @PutMapping("/keywords/{id}") public OpKeyword update(@PathVariable Long id,@RequestBody OpKeyword k){k.id=id;return keywords.save(k);}
 @DeleteMapping("/keywords/{id}") public ResponseEntity<Void> delete(@PathVariable Long id){keywords.deleteById(id);return ResponseEntity.noContent().build();}
}
