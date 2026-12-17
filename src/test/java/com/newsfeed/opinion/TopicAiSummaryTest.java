package com.newsfeed.opinion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.newsfeed.config.AiConfig;
import com.newsfeed.opinion.model.OpAnalysis;
import com.newsfeed.opinion.model.OpTopic;
import com.newsfeed.opinion.repository.OpAnalysisRepository;
import com.newsfeed.opinion.repository.OpTopicRepository;
import com.newsfeed.opinion.service.TopicAiSummaryService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 项4：LLM 摘要写入 op_analysis。用 JDK 自带 HttpServer 做 stub 后端（不需要 Mockito）。
 */
class TopicAiSummaryTest {

    static final Object NOT_HANDLED = new Object();

    static <T> T fake(Class<T> iface, java.util.function.BiFunction<String, Object[], Object> handler) {
        return iface.cast(Proxy.newProxyInstance(TopicAiSummaryTest.class.getClassLoader(), new Class[]{iface},
                (p, m, a) -> {
                    Object r = handler.apply(m.getName(), a == null ? new Object[0] : a);
                    if (r != NOT_HANDLED) return r;
                    Class<?> t = m.getReturnType();
                    if (t == Optional.class) return Optional.empty();
                    if (t == boolean.class || t == Boolean.class) return false;
                    if (t == int.class || t == Integer.class) return 0;
                    if (t == long.class || t == Long.class) return 0L;
                    if (t == List.class) return List.of();
                    return null;
                }));
    }

    HttpServer server;
    int port;
    volatile String llmBody = "{}";
    volatile int calls = 0;

    @BeforeEach
    void startStub() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/v1/chat/completions", ex -> {
            calls++;
            String payload = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":" +
                    new ObjectMapper().writeValueAsString(llmBody) + "}}]}";
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stopStub() {
        if (server != null) server.stop(0);
    }

    AiConfig cfg() {
        AiConfig c = new AiConfig();
        c.setBaseUrl("http://127.0.0.1:" + port);
        c.setKey("test-key");
        c.setModel("test-model");
        return c;
    }

    OpTopic topic(long id, String title) {
        OpTopic t = new OpTopic();
        t.id = id; t.title = title; t.currentHotScore = 88;
        t.lastSeenAt = LocalDateTime.now();
        return t;
    }

    TopicAiSummaryService svc(AiConfig c, OpTopicRepository topics, OpAnalysisRepository analyses, boolean enabled) {
        return new TopicAiSummaryService(topics, analyses, c, new ObjectMapper(), enabled);
    }

    @Test
    void validJsonIsPersistedToOpAnalysis() {
        llmBody = "{\"summary\":\"某地发生地震，暂无伤亡报告。\",\"sentiment\":\"negative\",\"keywords\":[\"地震\",\"伤亡\"]}";
        List<OpAnalysis> saved = new ArrayList<>();
        OpTopicRepository topics = fake(OpTopicRepository.class, (n, a) -> switch (n) {
            case "findByLastSeenAtAfterOrderByLastSeenAtDesc" -> List.of(topic(11L, "某地地震"));
            default -> NOT_HANDLED;
        });
        OpAnalysisRepository analyses = fake(OpAnalysisRepository.class, (n, a) -> switch (n) {
            case "existsByTopicIdAndAnalysisType" -> false;
            case "save" -> { OpAnalysis x = (OpAnalysis) a[0]; saved.add(x); yield x; }
            default -> NOT_HANDLED;
        });

        svc(cfg(), topics, analyses, true).process();

        assertEquals(1, calls, "enabled 且有候选时应调用一次 LLM");
        assertEquals(1, saved.size(), "合法 JSON 应写入一条 op_analysis");
        OpAnalysis a = saved.get(0);
        assertEquals("summary", a.analysisType);
        assertEquals(11L, a.topicId);
        assertNull(a.rawItemId, "话题级摘要没有 rawItemId");
        assertEquals("test-model", a.model);
        assertTrue(a.resultJson.contains("某地发生地震"), "resultJson 应保留 LLM 原始 JSON");
        assertEquals(0, new BigDecimal("-1").compareTo(a.score), "negative → score = -1");
        assertNotNull(a.createdAt);
    }

    @Test
    void nonJsonLlmAnswerIsSkippedWithoutThrowing() {
        llmBody = "抱歉，我无法分析这个话题。"; // 没有 JSON
        List<OpAnalysis> saved = new ArrayList<>();
        OpTopicRepository topics = fake(OpTopicRepository.class, (n, a) ->
                "findByLastSeenAtAfterOrderByLastSeenAtDesc".equals(n) ? List.of(topic(12L, "随便一个话题")) : NOT_HANDLED);
        OpAnalysisRepository analyses = fake(OpAnalysisRepository.class, (n, a) -> switch (n) {
            case "existsByTopicIdAndAnalysisType" -> false;
            case "save" -> { saved.add((OpAnalysis) a[0]); yield a[0]; }
            default -> NOT_HANDLED;
        });

        assertDoesNotThrow(() -> svc(cfg(), topics, analyses, true).process());
        assertTrue(saved.isEmpty(), "非 JSON 回复不得写入 op_analysis");
    }

    @Test
    void disabledFlagNeverCallsLlm() {
        llmBody = "{\"summary\":\"x\",\"sentiment\":\"neutral\"}";
        OpTopicRepository topics = fake(OpTopicRepository.class, (n, a) -> NOT_HANDLED);
        OpAnalysisRepository analyses = fake(OpAnalysisRepository.class, (n, a) -> NOT_HANDLED);

        svc(cfg(), topics, analyses, false).process();

        assertEquals(0, calls, "enabled=false 时一次都不能调 LLM");
    }

    @Test
    void unconfiguredAiIsSkipped() {
        llmBody = "{\"summary\":\"x\",\"sentiment\":\"neutral\"}";
        AiConfig blank = new AiConfig();
        blank.setBaseUrl(""); blank.setKey(""); blank.setModel("");
        OpTopicRepository topics = fake(OpTopicRepository.class, (n, a) -> NOT_HANDLED);
        OpAnalysisRepository analyses = fake(OpAnalysisRepository.class, (n, a) -> NOT_HANDLED);

        assertDoesNotThrow(() -> svc(blank, topics, analyses, true).process());
        assertEquals(0, calls, "AI 未配置时必须安全跳过");
    }

    @Test
    void topicAlreadySummarizedIsSkipped() {
        llmBody = "{\"summary\":\"x\",\"sentiment\":\"neutral\"}";
        OpTopicRepository topics = fake(OpTopicRepository.class, (n, a) ->
                "findByLastSeenAtAfterOrderByLastSeenAtDesc".equals(n) ? List.of(topic(13L, "已有摘要")) : NOT_HANDLED);
        OpAnalysisRepository analyses = fake(OpAnalysisRepository.class, (n, a) ->
                "existsByTopicIdAndAnalysisType".equals(n) ? Boolean.TRUE : NOT_HANDLED);

        svc(cfg(), topics, analyses, true).process();

        assertEquals(0, calls, "已有 summary 的话题不应重复调 LLM");
    }
}
