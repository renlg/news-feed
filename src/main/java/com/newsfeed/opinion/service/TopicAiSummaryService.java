package com.newsfeed.opinion.service;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.newsfeed.config.AiConfig;
import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.*;
import com.newsfeed.service.AiChatClient;
import java.math.BigDecimal;import java.net.http.HttpResponse;import java.time.*;import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;import org.springframework.data.domain.PageRequest;import org.springframework.scheduling.annotation.Scheduled;import org.springframework.stereotype.Service;
@Service public class TopicAiSummaryService {
 private final OpTopicRepository topics;private final OpAnalysisRepository analyses;private final AiConfig config;private final ObjectMapper mapper;private final boolean enabled;private final AtomicBoolean running=new AtomicBoolean();
 public TopicAiSummaryService(OpTopicRepository t,OpAnalysisRepository a,AiConfig c,ObjectMapper m,@Value("${opinion.ai-summary.enabled:false}") boolean e){topics=t;analyses=a;config=c;mapper=m;enabled=e;}
 @Scheduled(fixedDelay=120000) public void process(){if(!enabled||!isConfigured()||!running.compareAndSet(false,true))return;try{for(OpTopic t:topics.findByLastSeenAtAfterOrderByLastSeenAtDesc(LocalDateTime.now().minusDays(7),PageRequest.of(0,200)).stream().filter(x->x.currentHotScore!=null&&!analyses.existsByTopicIdAndAnalysisType(x.id,"summary")).limit(10).toList()){try{save(t,call(t));}catch(Exception ignored){}}}finally{running.set(false);}}
 private String call(OpTopic t)throws Exception{ObjectNode b=mapper.createObjectNode();b.put("model",config.getModel());b.put("temperature",.2);b.put("max_tokens",300);var ms=b.putArray("messages");ms.addObject().put("role","system").put("content","只输出JSON：{\"summary\":\"不超过80字中文摘要\",\"sentiment\":\"positive|neutral|negative\",\"keywords\":[\"词1\",\"词2\",\"词3\"]}");ms.addObject().put("role","user").put("content",t.title);HttpResponse<String> r=AiChatClient.send(config,mapper,b,Duration.ofSeconds(30),"topic summary");String s=r.body();JsonNode root=mapper.readTree(s);String text=root.at("/choices/0/message/content").asText("");int p=text.indexOf('{'),q=text.lastIndexOf('}');if(p<0||q<p)throw new IllegalStateException();String json=text.substring(p,q+1);JsonNode j=mapper.readTree(json);if(j.path("summary").asText("").isBlank()||j.path("sentiment").asText("").isBlank())throw new IllegalStateException();return json;}
 private void save(OpTopic t,String json){try{String sentiment=mapper.readTree(json).path("sentiment").asText();int score="positive".equals(sentiment)?1:"negative".equals(sentiment)?-1:0;OpAnalysis a=new OpAnalysis();a.analysisType="summary";a.topicId=t.id;a.rawItemId=null;a.model=config.getModel();a.resultJson=json;a.score=BigDecimal.valueOf(score);a.createdAt=LocalDateTime.now();analyses.save(a);}catch(Exception ignored){}}
 private boolean isConfigured(){return config.getKey()!=null&&!config.getKey().isBlank()&&config.getBaseUrl()!=null&&!config.getBaseUrl().isBlank()&&config.getModel()!=null&&!config.getModel().isBlank();}
}
