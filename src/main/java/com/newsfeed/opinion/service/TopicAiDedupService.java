package com.newsfeed.opinion.service;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.newsfeed.config.AiConfig;
import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import com.newsfeed.service.AiChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.net.http.HttpResponse; import java.time.*; import java.util.*; import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class TopicAiDedupService {
 private final OpTopicDuplicateReviewRepository reviews; private final OpTopicRepository topics; private final AiConfig config; private final ObjectMapper mapper; private final AtomicBoolean running=new AtomicBoolean();
 private final int lookbackDays,maxCandidates;
 public TopicAiDedupService(OpTopicDuplicateReviewRepository r,OpTopicRepository t,AiConfig c,ObjectMapper m,@Value("${opinion.ai-dedup.lookback-days:3}") int days,@Value("${opinion.ai-dedup.max-candidates:5}") int max){reviews=r;topics=t;config=c;mapper=m;lookbackDays=days;maxCandidates=max;}
 public void enqueue(OpTopic topic,Iterable<OpTopic> candidates){if(topic.id==null)return;for(OpTopic c:candidates)if(c.id!=null&&!topic.id.equals(c.id)){var x=new OpTopicDuplicateReview();x.topicId=topic.id;x.candidateTopicId=c.id;x.createdAt=LocalDateTime.now();x.status="pending";x.attempts=0;reviews.save(x);}}
 public List<OpTopic> findCandidates(OpTopic topic){if(topic==null||topic.title==null)return List.of();var pool=topics.findByLastSeenAtAfterOrderByLastSeenAtDesc(LocalDateTime.now().minusDays(lookbackDays),org.springframework.data.domain.PageRequest.of(0,200));return pool.stream().filter(x->!Objects.equals(x.id,topic.id)).map(x->new AbstractMap.SimpleEntry<>(x,bigramOverlap(topic.title,x.title))).filter(e->e.getValue()>=.5||simClose(topic.simhash,e.getKey().simhash)).sorted((a,b)->Double.compare(b.getValue(),a.getValue())).limit(maxCandidates).map(Map.Entry::getKey).toList();}
 public static double bigramOverlap(String a,String b){Set<String>x=shingles(a),y=shingles(b);if(x.isEmpty()||y.isEmpty())return 0;Set<String> i=new HashSet<>(x);i.retainAll(y);return i.size()/(double)Math.min(x.size(),y.size());}
 private static Set<String> shingles(String s){String z=s==null?"":s.replaceAll("[\\s\\p{Punct}\\p{IsPunctuation}]","");Set<String> r=new HashSet<>();for(int i=0;i+1<z.length();i++)r.add(z.substring(i,i+2));return r;}
 private static boolean simClose(Long a,Long b){return a!=null&&b!=null&&Long.bitCount(a^b)<=12;}
 public Long findConfirmedSameEventTopic(OpRawItem item){
  if(item==null||item.title==null)return null;
  // Bounded: one projection query for the newest confirmed pairs, then ONE batch topic load.
  // The previous version did 2 x findById per review row (up to 400 selects per ingested item)
  // which would have hammered the DB on the ingest hot path.
  var pairs=reviews.findConfirmedPairs(org.springframework.data.domain.PageRequest.of(0,200));
  if(pairs.isEmpty())return null;
  var ids=new LinkedHashSet<Long>();
  for(var p:pairs){if(p.getTopicId()!=null)ids.add(p.getTopicId());if(p.getCandidateTopicId()!=null)ids.add(p.getCandidateTopicId());}
  var loaded=new HashMap<Long,OpTopic>();
  for(OpTopic t:topics.findAllById(ids))loaded.put(t.id,t);
  for(var p:pairs){
   OpTopic a=loaded.get(p.getTopicId()), b=loaded.get(p.getCandidateTopicId());
   if(a!=null&&close(item,a))return a.id;
   if(b!=null&&close(item,b))return b.id;
  }
  return null;
 }
 private boolean close(OpRawItem i,OpTopic t){return bigramOverlap(i.title,t.title)>=.5||simClose(i.simhash,t.simhash);}
 @Scheduled(fixedDelay=120000) public void processPending(){if(!running.compareAndSet(false,true))return;try{if(!isConfigured())return;for(var r:reviews.findTop10ByStatusAndAttemptsLessThanOrderByCreatedAtAsc("pending",3)){try{judge(r); }catch(Exception e){r.attempts=(r.attempts==null?0:r.attempts)+1;if(r.attempts>=3)r.status="error";reviews.save(r);}}}finally{running.set(false);}}
 private void judge(OpTopicDuplicateReview r)throws Exception{var a=topics.findById(r.topicId).orElseThrow();var b=topics.findById(r.candidateTopicId).orElseThrow();var result=judge(a,b);r.aiSameEvent=result.same;r.aiConfidence=result.confidence;r.aiReason=result.reason;r.aiModel=config.getModel();r.status=result.same&&result.confidence>=70?"confirmed":"rejected";r.reviewedAt=LocalDateTime.now();r.attempts=(r.attempts==null?0:r.attempts)+1;reviews.save(r);}
 record Decision(boolean same,int confidence,String reason){}
 Decision judge(OpTopic a,OpTopic b)throws Exception{if(!isConfigured())return new Decision(false,0,"");ObjectNode body=mapper.createObjectNode();body.put("model",config.getModel());body.put("temperature",.2);body.put("max_tokens",500);var msgs=body.putArray("messages");msgs.addObject().put("role","system").put("content","只输出JSON，不要Markdown代码围栏。严格格式：{\"sameEvent\":true|false,\"confidence\":0..100,\"reason\":\"不超过60字中文\"}。same-event定义为同一个真实世界事件(同一主体+同一动作/结果)，不是同一领域或同一话题类别。不同平台措辞不同但主体+动作相同，应判定为同一事件。");msgs.addObject().put("role","user").put("content","话题A："+a.title+"\n话题B："+b.title);HttpResponse<String> response=AiChatClient.send(config,mapper,body,Duration.ofSeconds(30),"topic dedup");JsonNode root=mapper.readTree(response.body());String text=root.at("/choices/0/message/content").asText("");int s=text.indexOf('{'),e=text.lastIndexOf('}');if(s<0||e<s)throw new IllegalStateException("invalid AI JSON");JsonNode j=mapper.readTree(text.substring(s,e+1));return new Decision(j.path("sameEvent").asBoolean(false),Math.max(0,Math.min(100,j.path("confidence").asInt(0))),j.path("reason").asText(""));}
 private boolean isConfigured(){return config.getKey()!=null&&!config.getKey().isBlank()&&config.getBaseUrl()!=null&&!config.getBaseUrl().isBlank();}
}
