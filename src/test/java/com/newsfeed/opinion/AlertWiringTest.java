package com.newsfeed.opinion;

import com.newsfeed.opinion.model.*;
import com.newsfeed.opinion.repository.OpAlertRepository;
import com.newsfeed.opinion.service.AlertRuleEngine;
import com.newsfeed.opinion.service.OpinionIngestService;
import org.junit.jupiter.api.Test;
import java.lang.reflect.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AlertWiringTest {
    @Test void createAlertAllowsNullKeyword() throws Exception {
        List<OpAlert> saved = new ArrayList<>();
        OpAlertRepository repo = repo(saved, false);
        Method m = OpinionIngestService.class.getDeclaredMethod("createAlert", AlertRuleEngine.Rule.class, OpTopic.class, OpRawItem.class, OpKeyword.class, LocalDateTime.class);
        m.setAccessible(true);
        OpTopic topic = new OpTopic(); topic.id = 7L;
        OpRawItem raw = new OpRawItem(); raw.id = 8L; raw.title = "plain"; raw.rank = 2;
        m.invoke(service(repo), new AlertRuleEngine().rankTop3(raw, true), topic, raw, null, LocalDateTime.now());
        assertEquals(1, saved.size());
        assertNull(saved.get(0).keywordId);
    }

    @Test void wiringRulesSaveExpectedAlerts() throws Exception {
        List<OpAlert> saved = new ArrayList<>(); OpAlertRepository repo = repo(saved, false);
        Method m = OpinionIngestService.class.getDeclaredMethod("createAlert", AlertRuleEngine.Rule.class, OpTopic.class, OpRawItem.class, OpKeyword.class, LocalDateTime.class); m.setAccessible(true);
        OpTopic topic = new OpTopic(); topic.id = 1L; OpRawItem raw = new OpRawItem(); raw.id = 2L; raw.title = "x"; raw.rank = 2;
        AlertRuleEngine rules = new AlertRuleEngine(); LocalDateTime now = LocalDateTime.now();
        m.invoke(service(repo), rules.rankTop3(raw, true), topic, raw, null, now);
        m.invoke(service(repo), rules.crossSource3(3), topic, raw, null, now.plusHours(1));
        m.invoke(service(repo), rules.growth2x(100L, 200L), topic, raw, null, now.plusHours(2));
        assertEquals(Set.of("hot_rank_top3", "cross_source_3", "hot_growth_2x"), saved.stream().map(a -> a.ruleCode).collect(java.util.stream.Collectors.toSet()));
        assertNull(rules.crossSource3(2)); assertNull(rules.growth2x(null, 200L));
    }

 private static OpinionIngestService service(OpAlertRepository alerts) { return new OpinionIngestService(null,null,null,null,null,null,alerts,null,null,null,new AlertRuleEngine(),new com.newsfeed.opinion.service.SimHashService(),null); }
    private static OpAlertRepository repo(List<OpAlert> saved, boolean pending) { return (OpAlertRepository) Proxy.newProxyInstance(OpAlertRepository.class.getClassLoader(), new Class[]{OpAlertRepository.class}, (p,m,a) -> { if (m.getName().equals("save")) { saved.add((OpAlert)a[0]); return a[0]; } if (m.getName().equals("existsByDedupKey")) return false; return pending ? List.of() : false; }); }
}
