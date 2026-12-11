-- 舆情监控系统首期数据源种子（2026-12-14 实测可用，全部无需权限）
-- 说明：
--   1) feed_source 是 news-feed 既有表（复用其调度/去重/日志），本脚本仅 INSERT
--   2) protocol=JSON 走新增的 JsonFeedParser；protocol=RSS 走既有 RssFeedParser
--   3) parser_config 为 JSON 文本，字段映射见 docs/opinion-monitor-design.md §3.3
--   4) 幂等：按 (name) 判重，已存在则跳过（应用层导入时用 name 查重）

-- ============ JSON 热榜/快讯源 ============

-- 1. 微博热搜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '微博热搜', 'https://weibo.com/ajax/side/hotSearch', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '微博热搜');

-- 2. 微博榜单
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '微博榜单', 'https://weibo.com/ajax/statuses/hot_band', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '微博榜单');

-- 3. 抖音热榜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '抖音热榜', 'https://www.iesdouyin.com/web/api/v2/hotsearch/billboard/word/', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '抖音热榜');

-- 4. 百度热榜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '百度热榜', 'https://top.baidu.com/api/board?platform=wise&tab=realtime', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '百度热榜');

-- 5. 头条热榜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '头条热榜', 'https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '头条热榜');

-- 6. 知乎热榜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '知乎热榜', 'https://api.zhihu.com/topstory/hot-list?limit=50', 'JSON', 5, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '知乎热榜');

-- 7. B站热门视频
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT 'B站热门视频', 'https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all', 'JSON', 10, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = 'B站热门视频');

-- 8. B站热搜
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT 'B站热搜', 'https://api.bilibili.com/x/web-interface/search/square?limit=20', 'JSON', 10, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = 'B站热搜');

-- 9. B站综合热门
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT 'B站综合热门', 'https://api.bilibili.com/x/web-interface/popular?ps=20&pn=1', 'JSON', 10, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = 'B站综合热门');

-- 10. 贴吧热议
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '贴吧热议', 'https://tieba.baidu.com/hottopic/browse/topicList', 'JSON', 10, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '贴吧热议');

-- 11. 华尔街见闻快讯
INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '华尔街见闻快讯', 'https://api-one-wscn.awtmt.com/apiv1/content/lives?channel=global-channel&limit=30', 'JSON', 10, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '华尔街见闻快讯');

-- ============ RSS 源（走既有 RssFeedParser） ============

INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '中国新闻网滚动', 'https://www.chinanews.com.cn/rss/scroll-news.xml', 'RSS', 15, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '中国新闻网滚动');

INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '人民网时政', 'http://www.people.com.cn/rss/politics.xml', 'RSS', 15, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '人民网时政');

INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '爱范儿', 'https://www.ifanr.com/feed', 'RSS', 15, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '爱范儿');

INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT '少数派', 'https://sspai.com/feed', 'RSS', 30, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = '少数派');

INSERT INTO feed_source (name, url, protocol, fetch_interval_minutes, enabled, ai_categorize, created_at, updated_at)
SELECT 'Solidot', 'https://www.solidot.org/index.rss', 'RSS', 30, TRUE, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM feed_source WHERE name = 'Solidot');
