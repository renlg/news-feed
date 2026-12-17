package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import org.springframework.stereotype.Component;

@Component
public class AlertRuleEngine {
    public record Rule(String code, String level, String detail) {}
    public Rule keywordNegative(OpKeyword keyword) { return keyword != null && Boolean.TRUE.equals(keyword.isNegative) ? new Rule("keyword_negative", "critical", keyword.word) : null; }
    public Rule rankTop3(OpRawItem item, boolean hit) { return hit && item.rank != null && item.rank <= 3 ? new Rule("hot_rank_top3", "warning", "rank=" + item.rank) : null; }
    public Rule growth2x(Long previous, Long current) { return previous != null && current != null && previous > 0 && current >= previous * 2 ? new Rule("hot_growth_2x", "warning", current + " vs " + previous) : null; }
    public Rule crossSource3(int sourceCount) { return sourceCount >= 3 ? new Rule("cross_source_3", "warning", "sources=" + sourceCount) : null; }
    public Rule sourceUnhealthy(long failCount) { return failCount >= 3 ? new Rule("source_unhealthy", "warning", "failCount=" + failCount) : null; }
    public String dedupKey(String ruleCode, Long topicId, LocalDateTime now) {
        long hour = now.toEpochSecond(ZoneOffset.UTC) / 3600;
        return sha256(ruleCode + topicId + hour);
    }
    private String sha256(String value) { try { byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)); StringBuilder out = new StringBuilder(); for (byte b : hash) out.append(String.format("%02x", b)); return out.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }
}
