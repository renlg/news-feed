package com.newsfeed.service.json;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newsfeed.model.Article;
import com.newsfeed.model.FeedSource;
import com.newsfeed.service.FeedParser;
import com.newsfeed.service.SafeHttpFetcher;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class JsonFeedParser implements FeedParser {
    private final ObjectMapper mapper = new ObjectMapper();
    private final SafeHttpFetcher fetcher;

    public JsonFeedParser(SafeHttpFetcher fetcher) { this.fetcher = fetcher; }

    @Override public String supportedProtocol() { return "JSON"; }

    public List<Article> parse(String url, FeedSource source) {
        return parseItems(url, source).stream().map(item -> Article.builder()
                .title(item.title()).link(item.url()).content(item.contentText())
                .summary(item.contentText()).author(item.author()).publishedAt(item.publishedAt())
                .fetchedAt(LocalDateTime.now()).feedSourceId(source.getId()).build()).toList();
    }

    public List<JsonFeedItem> parseItems(String url, FeedSource source) {
        try {
            JsonNode config = mapper.readTree(Optional.ofNullable(source.getParserConfig()).orElse("{}"));
            Map<String, String> headers = new HashMap<>();
            config.path("headers").fields().forEachRemaining(e -> headers.put(e.getKey(), e.getValue().asText()));
            var response = fetcher.fetch(url, headers, config.path("cookieWarmup").asText(null));
            try (var input = fetcher.limited(response.body())) {
                return parseItemsFromJson(mapper.readTree(input).toString(), source);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse JSON feed from " + url + ": " + e.getMessage(), e);
        }
    }

    public List<JsonFeedItem> parseItemsFromJson(String json, FeedSource source) {
        try {
            JsonNode config = mapper.readTree(Optional.ofNullable(source.getParserConfig()).orElse("{}"));
            JsonNode list = at(mapper.readTree(json), config.path("listPath").asText());
                List<JsonFeedItem> result = new ArrayList<>();
                if (!list.isArray()) return result;
                // 只有「榜单型」源才可按数组顺序推导 rank：category=hotlist、没配显式 rank 路径、
                // 且带热度字段。华尔街见闻快讯也是 hotlist 但没有 hotValue，是时序流不是榜单，必须排除。
                boolean deriveRank = !config.has("rank")
                        && "hotlist".equalsIgnoreCase(source.getCategory())
                        && (config.has("hotValue") || config.has("hotValueText"));
                for (JsonNode item : list) {
                    String content = value(item, config.path("contentText").asText());
                    String title = value(item, config.path("title").asText());
                    if (title == null || title.isBlank()) title = content == null ? null : content.substring(0, Math.min(100, content.length()));
                    if (title == null || title.isBlank()) continue;
                    String externalId = value(item, config.path("externalId").asText());
                    String link = value(item, config.path("url").asText());
                    if (link == null) link = template(config.path("urlTemplate").asText(null), title, externalId);
                    if (link == null) link = source.getUrl() + "#" + URLEncoder.encode(title, StandardCharsets.UTF_8);
                    // 跳过的空标题不占名次，只给实际加入结果的条目顺序排名。
                    Integer rank = integer(value(item, config.path("rank").asText()));
                    if (deriveRank) rank = result.size() + 1;
                    result.add(new JsonFeedItem(externalId, title, link,
                            value(item, config.path("author").asText()), content,
                            rank,
                            hotValue(item, config), value(item, config.path("label").asText()),
                            mapper.writeValueAsString(item), time(value(item, config.path("publishedAtUnix").asText()))));
                }
                return result;
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse JSON fixture: " + e.getMessage(), e);
        }
    }

    private Long hotValue(JsonNode item, JsonNode config) {
        String direct = value(item, config.path("hotValue").asText());
        if (direct != null) return number(direct);
        String text = value(item, config.path("hotValueText").asText());
        if (text == null) return null;
        var match = java.util.regex.Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*(万|亿)?").matcher(text.replace(",", ""));
        if (!match.find()) return null;
        double multiplier = "亿".equals(match.group(2)) ? 100_000_000 : "万".equals(match.group(2)) ? 10_000 : 1;
        return (long) (Double.parseDouble(match.group(1)) * multiplier);
    }

    private Long number(String value) { try { return Long.parseLong(value.replace(",", "").trim()); } catch (Exception e) { return null; } }
    private Integer integer(String value) { try { return value == null ? null : Integer.valueOf(value); } catch (Exception e) { return null; } }
    private String template(String template, String title, String id) { return template == null ? null : template.replace("{title}", title).replace("{urlencodedTitle}", URLEncoder.encode(title, StandardCharsets.UTF_8)).replace("{externalId}", id == null ? "" : id); }
    private String value(JsonNode node, String path) { if (path == null || path.isBlank()) return null; JsonNode value = at(node, path); return value.isMissingNode() || value.isNull() ? null : value.isValueNode() ? value.asText() : value.toString(); }
    private JsonNode at(JsonNode node, String path) {
        if (path == null || path.isBlank()) return node;
        JsonNode current = node;
        String normalized = path.startsWith("$.") ? path.substring(2) : path;
        for (String part : normalized.split("\\.")) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("([^\\[]+)(?:\\[(\\d+|\\*)\\])?").matcher(part);
            if (!matcher.matches()) return MissingNode.getInstance();
            current = current.path(matcher.group(1));
            if (matcher.group(2) != null && !"*".equals(matcher.group(2))) current = current.path(Integer.parseInt(matcher.group(2)));
        }
        return current;
    }
    private LocalDateTime time(String text) { try { long value = Long.parseLong(text); return LocalDateTime.ofInstant(Instant.ofEpochMilli(text.length() == 13 ? value : value * 1000), ZoneOffset.UTC); } catch (Exception e) { return null; } }
}
