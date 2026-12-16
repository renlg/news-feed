package com.newsfeed.opinion.service;

import com.newsfeed.model.FeedSource;
import com.newsfeed.opinion.model.OpKeyword;
import com.newsfeed.opinion.model.OpSource;
import com.newsfeed.opinion.repository.OpKeywordRepository;
import com.newsfeed.opinion.repository.OpSourceRepository;
import com.newsfeed.repository.FeedSourceRepository;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class OpinionSourceSeeder implements ApplicationRunner {
    private final FeedSourceRepository feeds; private final OpSourceRepository sources; private final OpKeywordRepository keywords;
    public OpinionSourceSeeder(FeedSourceRepository f, OpSourceRepository s, OpKeywordRepository k) { feeds=f; sources=s; keywords=k; }
    private static final String[] JSON = {"微博热搜|weibo|https://weibo.com/ajax/side/hotSearch", "微博榜单|weibo|https://weibo.com/ajax/statuses/hot_band", "抖音热榜|douyin|https://www.iesdouyin.com/web/api/v2/hotsearch/billboard/word/", "百度热榜|baidu|https://top.baidu.com/api/board?platform=wise&tab=realtime", "头条热榜|toutiao|https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc", "知乎热榜|zhihu|https://api.zhihu.com/topstory/hot-list?limit=50", "B站热门视频|bilibili|https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all", "B站热搜|bilibili|https://api.bilibili.com/x/web-interface/search/square?limit=20", "B站综合热门|bilibili|https://api.bilibili.com/x/web-interface/popular?ps=20&pn=1", "贴吧热议|tieba|https://tieba.baidu.com/hottopic/browse/topicList", "华尔街见闻快讯|wallstreetcn|https://api-one-wscn.awtmt.com/apiv1/content/lives?channel=global-channel&limit=30"};
    private static final String[] RSS = {"中国新闻网滚动|https://www.chinanews.com.cn/rss/scroll-news.xml", "人民网时政|http://www.people.com.cn/rss/politics.xml", "爱范儿|https://www.ifanr.com/feed", "少数派|https://sspai.com/feed", "Solidot|https://www.solidot.org/index.rss"};
    @Override public void run(ApplicationArguments args) { for (String spec : JSON) seed(spec.split("\\|"), "JSON", "hotlist"); for (String spec : RSS) seed(spec.split("\\|"), "RSS", "article"); keyword("地震", false); keyword("遇难", true); keyword("事故", true); }
    private void seed(String[] p, String protocol, String category) { FeedSource feed=feeds.findAll().stream().filter(x->x.getName().equals(p[0])).findFirst().orElseGet(FeedSource::new); feed.setName(p[0]);feed.setUrl(p[p.length-1]);feed.setProtocol(protocol);feed.setCategory(category);feed.setParserConfig(config(p.length > 1 ? p[1] : "rss", p[0]));feed.setEnabled(true);feed.setFetchIntervalMinutes(p[0].contains("微博") ? 60 : 15);feed=feeds.save(feed); if(sources.findByFeedSourceId(feed.getId()).isEmpty()){OpSource s=new OpSource();s.feedSourceId=feed.getId();s.platform=protocol.equals("RSS")?"rss":p.length>1?p[1]:"rss";s.sourceType=category;s.displayName=feed.getName();s.enabled=true;s.weight=protocol.equals("RSS")?2:5;s.createdAt=LocalDateTime.now();s.updatedAt=s.createdAt;sources.save(s);} }
    private String config(String platform, String name) { return switch (platform) { case "weibo" -> (name != null && name.contains("榜单"))
            ? "{\"listPath\":\"$.data.band_list[*]\",\"title\":\"word\",\"hotValue\":\"num\",\"rank\":\"rank\",\"externalId\":\"word_scheme\",\"headers\":{\"Referer\":\"https://weibo.com/\"}}"
            : "{\"listPath\":\"$.data.realtime[*]\",\"title\":\"word\",\"hotValue\":\"num\",\"rank\":\"rank\",\"externalId\":\"word_scheme\",\"headers\":{\"Referer\":\"https://weibo.com/\"}}";
        case "douyin" -> "{\"listPath\":\"$.word_list[*]\",\"title\":\"word\",\"hotValue\":\"hot_value\"}"; case "baidu" -> "{\"listPath\":\"$.data.cards[0].content[0].content[*]\",\"title\":\"word\",\"rank\":\"index\"}"; case "toutiao" -> "{\"listPath\":\"$.data[*]\",\"title\":\"Title\",\"hotValue\":\"HotValue\",\"externalId\":\"ClusterIdStr\"}"; case "zhihu" -> "{\"listPath\":\"$.data[*]\",\"title\":\"target.title\",\"externalId\":\"target.id\",\"hotValueText\":\"detail_text\"}"; case "bilibili" -> "{\"listPath\":\"$.data.list[*]\",\"title\":\"title\",\"hotValue\":\"stat.view\",\"externalId\":\"bvid\",\"cookieWarmup\":\"https://www.bilibili.com/\",\"headers\":{\"Referer\":\"https://www.bilibili.com/\"}}"; case "tieba" -> "{\"listPath\":\"$.data.bang_topic.topic_list[*]\",\"title\":\"topic_name\",\"hotValue\":\"discuss_num\",\"rank\":\"idx_num\"}"; case "wallstreetcn" -> "{\"listPath\":\"$.data.items[*]\",\"title\":\"title\",\"contentText\":\"content_text\",\"publishedAtUnix\":\"display_time\",\"externalId\":\"id\"}"; default -> "{}"; }; }
    private void keyword(String word, boolean negative) { if(keywords.findByWordAndGroupName(word, "default").isPresent())return; OpKeyword k=new OpKeyword();k.word=word;k.groupName="default";k.matchType="contains";k.isNegative=negative;k.enabled=true;k.createdAt=LocalDateTime.now();keywords.save(k); }
}
