package com.newsfeed.opinion;
import com.newsfeed.opinion.controller.OpinionApiController; import com.newsfeed.opinion.model.OpAlert; import com.newsfeed.opinion.repository.OpAlertRepository; import org.junit.jupiter.api.Test; import org.springframework.http.ResponseEntity; import java.lang.reflect.*; import java.util.*; import static org.junit.jupiter.api.Assertions.*;
class AlertActionTest {
  @Test void actionsValidateAndPersist() { List<OpAlert> saved=new ArrayList<>(); OpAlert a=new OpAlert(); a.id=1L; OpAlertRepository r=(OpAlertRepository)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{OpAlertRepository.class},(p,m,x)->{if(m.getName().equals("findById"))return Optional.of(a); if(m.getName().equals("save")){saved.add((OpAlert)x[0]);return x[0];} return false;}); OpinionApiController c=new OpinionApiController(null,r,null,null,null,null,null,null);
  ResponseEntity<?> bad=c.alertAction(1L,"bogus",null); assertEquals(400,bad.getStatusCode().value()); assertTrue(saved.isEmpty());
  String note="n".repeat(600); ResponseEntity<?> ok=c.alertAction(1L,"close",note); assertEquals(200,ok.getStatusCode().value()); assertEquals("closed",a.status); assertNotNull(a.closedBy); assertNotNull(a.closedAt); assertEquals(500,a.resolutionNote.length()); assertEquals(1,saved.size()); }
}
