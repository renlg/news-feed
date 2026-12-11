# 舆情监控系统 — 架构与数据库设计（v1.0）

> 本文档是交给 codex 实现的**权威设计规格**。所有表结构、接口契约、字段映射均已在 2026-12-14 实测验证。
> 用户语言：中文。UI 中文。

## 0. 核心约束（必须遵守）

1. **数据采集层必须复用 `news-feed` 已有的同步功能**，不得从零重写抓取框架。
   - news-feed 已是 Spring Boot 3 + H2 + `FeedParser` 插件化解析框架 + `@Scheduled` 调度 + 去重 + 抓取日志。
   - 复用的具体对象：`FeedSource`（源配置实体）、`FeedParser`（`supportedProtocol()` SPI）、`FeedFetchService`（`@Scheduled(fixedRate=60000)` 到点拉取）、`FeedFetchWorker`（`@Async` 执行 + 30 天过滤 + 失败日志）、`ArticleService.saveArticles`（按 `link` 幂等）、`FetchLogService`（成功/失败审计）。
   - 新增能力只在**这套框架的扩展点上加**：新增 `protocol`（`JSON`/`HOTLIST`）与对应 `FeedParser` 实现 + `feed_source` 加配置列。**禁止另起一套爬虫调度体系。**
2. **首期只配无需权限的公开源**：不要 API Key、不要登录、不要 Cookie 会话。
3. 原始数据永久保留（举证）；聚合/分析结果与原始层分表。
4. 第一优先级是**预警**，看板次之。

## 1. 复用方式（news-feed 同步功能 → 舆情采集层）

### 1.1 现状（已在本机源码核实）

| 组件 | 位置 | 现有行为 |
|---|---|---|
| `FeedSource` | `model/FeedSource.java` | `name/url/protocol/fetchIntervalMinutes/enabled/lastFetchedAt` + `@ManyToMany` tags |
| `FeedParser` | `service/FeedParser.java` | SPI：`String supportedProtocol()` + `List<Article> parse(String url, FeedSource source)` |
| `FeedFetchService` | `service/FeedFetchService.java` | `@Scheduled(fixedRate=60000)`；跳过 `protocol=data-sync`；按 `lastFetchedAt + interval` 判到期；并发标记防重入 |
| `FeedFetchWorker` | `service/FeedFetchWorker.java` | `@Async("fetchExecutor")`；按 `protocol` 选 parser（找不到回退 RSS）；30 天窗口过滤；`max-articles-per-feed` 限流；成功/失败写 `FetchLogService` |
| `RssFeedParser` | `service/rss/RssFeedParser.java` | 只支持 `RSS`/Atom；SSRF 防护（禁内网/回环/私网、限 10MB、最多 5 跳重定向、禁 DOCTYPE） |
| `ArticleService.saveArticles` | `service/ArticleService.java` | 按 `link` 幂等（`existsByLink`），返回新增条数 |

**关键扩展点**：`FeedFetchWorker.getParser(protocol)` 用 `parserMap.getOrDefault(protocol, parserMap.get("RSS"))`。所以只要新 parser 声明 `supportedProtocol()="JSON"`，在 `feed_source` 里把 `protocol` 设为 `JSON`，调度/日志/去重链路**全部自动复用**，零改动。

### 1.2 必须新增的东西（最小改动集）

**A. `FeedSource` 加 2 个配置列（JSON 文本）**
```java
@Column(name="parser_config", columnDefinition="TEXT") private String parserConfig;   // 字段映射 JSON
@Column(name="category") private String category;                                     // 舆情源分类：hotlist/news/social
```
`parserConfig` 给 `JsonFeedParser` 读；`category` 用于舆情侧区分热榜快照与文章流。

**B. 新增 `JsonFeedParser implements FeedParser`**（`protocol = "JSON"`）
- 读 `source.getParserConfig()`，按配置的 JSONPath 从响应里抽取列表与字段。
- **禁止硬编码任一站点的字段名**：全部走配置。这样加新源只改数据库一行，不需要发版。
- 复用 `RssFeedParser` 的 SSRF/大小/重定向防护逻辑：把 `fetchWithValidatedRedirects` + `validatePublicHttpUri` + `SizeLimitedInputStream` 抽成共享组件 `SafeHttpFetcher`（两个 parser 都用），**不要复制粘贴**。
- `Referer` 需求通过 `parserConfig.headers` 支持（B站必须带）。

**C. `feed_source` 之外新增舆情业务表**（见 §2），挂在同一 H2 库 `newsfeed` 中，用独立表名前缀 `op_` 区分。

**D. 舆情查询 API + 页面**：`/opinion/**`（Thymeleaf 页面 + `/api/opinion/**` JSON），仅 `authenticated()` 可访问（沿用现有 `SecurityConfig`）。

## 2. 数据库设计（H2，库 = `newsfeed`，表前缀 `op_`）

> 设计原则：原始层不可变（可举证）、快照层按时间序列（可回溯热榜变化）、聚合层可重算（可换算法）、预警层有状态机。

### 2.1 `op_source` — 监控源注册（与 `feed_source` 一对一）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `feed_source_id` | BIGINT NOT NULL UNIQUE | 关联 `feed_source.id`（复用其调度与 URL） |
| `platform` | VARCHAR(32) NOT NULL | `weibo`/`douyin`/`toutiao`/`baidu`/`bilibili`/`zhihu`/`tieba`/`wallstreetcn`/`rss` |
| `source_type` | VARCHAR(16) NOT NULL | `hotlist`（热榜快照）/ `article`（文章流）/ `rss` |
| `display_name` | VARCHAR(100) NOT NULL | 展示名 |
| `enabled` | BOOLEAN NOT NULL DEFAULT TRUE | |
| `weight` | INT NOT NULL DEFAULT 5 | 跨源热度加权（1-10），热榜权重高、RSS 低 |
| `created_at` / `updated_at` | TIMESTAMP NOT NULL | |

索引：`idx_op_source_platform(platform)`, `idx_op_source_enabled(enabled)`

### 2.2 `op_raw_item` — **原始快照层（唯一事实来源，不可变）**

每次抓取把**整条原始 JSON 原文**存下来，永不 UPDATE，只 INSERT。

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `source_id` | BIGINT NOT NULL | → `op_source.id` |
| `batch_id` | BIGINT NOT NULL | → `op_fetch_batch.id`，同一次抓取同一批 |
| `external_id` | VARCHAR(128) | 平台侧 id（weibo mid / toutiao ClusterId / bili bvid / zhihu target.id）；可为空 |
| `title` | VARCHAR(500) NOT NULL | 标题/热词 |
| `url` | VARCHAR(1000) | 可点击地址（无则用平台搜索页拼） |
| `author` | VARCHAR(200) | |
| `content_text` | TEXT | 正文/摘要（RSS 正文、热榜为空） |
| `rank` | INT | 榜单名次（热榜专有） |
| `hot_value` | BIGINT | 热度数值（各平台量纲不同，原样存） |
| `label` | VARCHAR(50) | 平台标签（沸/热/新/hot/置顶） |
| `extra_json` | TEXT | 该条目的原始 JSON 片段（**举证用，不裁剪**） |
| `published_at` | TIMESTAMP | 平台发布时间；热榜通常为空 |
| `fetched_at` | TIMESTAMP NOT NULL | 抓取时刻 |
| `content_hash` | VARCHAR(64) NOT NULL | `sha256(normalize(title))`，用于跨源同题归并 |
| `simhash` | BIGINT | 64bit SimHash（正文/标题混合），近似去重 |

索引：
- `uk_op_raw_dedup(source_id, external_id, fetched_at)` — 热榜幂等（同一源同一榜单条目同一次抓取只有一条）
- `idx_op_raw_hash(content_hash)`, `idx_op_raw_fetched(fetched_at)`, `idx_op_raw_source_time(source_id, fetched_at)`
- `idx_op_raw_simhash(simhash)`

保留策略：热榜快照保留 **90 天**（量大），文章流（RSS）保留 **永久**（举证）。

### 2.3 `op_fetch_batch` — 抓取批次（一次调度 = 一批，用于审计与断点）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `source_id` | BIGINT NOT NULL | |
| `started_at` | TIMESTAMP NOT NULL | |
| `finished_at` | TIMESTAMP | |
| `status` | VARCHAR(16) NOT NULL | `running`/`success`/`failed`/`partial` |
| `item_count` | INT NOT NULL DEFAULT 0 | 解析出条数 |
| `new_count` | INT NOT NULL DEFAULT 0 | 去重后新增条数 |
| `http_status` | INT | |
| `error_message` | VARCHAR(2000) | |
| `duration_ms` | BIGINT | |

索引：`idx_op_batch_source_time(source_id, started_at)`

> 与 news-feed 现有 `fetch_log` 的关系：`fetch_log` 是粗粒度（成功/失败+条数），`op_fetch_batch` 是舆情侧细粒度（含 http_status/duration/partial）。两者都写，不替换。

### 2.4 `op_keyword` — 监控关键词（预警的触发条件）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `word` | VARCHAR(100) NOT NULL | 关键词/短语 |
| `match_type` | VARCHAR(16) NOT NULL DEFAULT 'contains' | `contains`/`exact`/`regex` |
| `group_name` | VARCHAR(50) | 关键词组（如「品牌名」「竞品」「负面词」） |
| `is_negative` | BOOLEAN NOT NULL DEFAULT FALSE | 是否负面词（负面词命中直接升预警等级） |
| `enabled` | BOOLEAN NOT NULL DEFAULT TRUE | |
| `created_at` | TIMESTAMP NOT NULL | |

索引：`uk_op_keyword(word, group_name)`, `idx_op_keyword_enabled(enabled)`

### 2.5 `op_hit` — 关键词命中（原始层 → 关键词的联结，可重算）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `raw_item_id` | BIGINT NOT NULL | → `op_raw_item.id` |
| `keyword_id` | BIGINT NOT NULL | → `op_keyword.id` |
| `matched_text` | VARCHAR(500) | 命中的上下文片段 |
| `hit_at` | TIMESTAMP NOT NULL | |

索引：`uk_op_hit(raw_item_id, keyword_id)`, `idx_op_hit_keyword_time(keyword_id, hit_at)`

### 2.6 `op_topic` — 话题/事件（跨源归并后的聚合实体）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `title` | VARCHAR(500) NOT NULL | 代表标题 |
| `content_hash` | VARCHAR(64) NOT NULL | 归并键（同 `op_raw_item.content_hash` 归一后的代表值） |
| `first_seen_at` | TIMESTAMP NOT NULL | 首次出现 |
| `last_seen_at` | TIMESTAMP NOT NULL | 最近一次 |
| `source_count` | INT NOT NULL DEFAULT 0 | 涉及源数 |
| `item_count` | INT NOT NULL DEFAULT 0 | 涉及条目数 |
| `peak_hot_value` | BIGINT | 跨源峰值热度 |
| `sentiment` | VARCHAR(16) | `positive`/`neutral`/`negative`（可空，未分析） |
| `sentiment_score` | DECIMAL(4,3) | -1.000 ~ 1.000 |
| `summary` | TEXT | LLM 摘要（可空） |
| `status` | VARCHAR(16) NOT NULL DEFAULT 'active' | `active`/`cooled`/`archived` |
| `created_at` | TIMESTAMP NOT NULL | |

索引：`uk_op_topic_hash(content_hash)`, `idx_op_topic_last_seen(last_seen_at)`, `idx_op_topic_status(status)`

### 2.7 `op_topic_item` — 话题 ↔ 原始条目（多对多）

| 列 | 类型 | 说明 |
|---|---|---|
| `topic_id` | BIGINT NOT NULL | |
| `raw_item_id` | BIGINT NOT NULL | |
| `is_primary` | BOOLEAN NOT NULL DEFAULT FALSE | 代表条目 |

主键 `(topic_id, raw_item_id)`；索引 `idx_op_topic_item_raw(raw_item_id)`

### 2.8 `op_alert` — 预警（**第一优先级**）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `topic_id` | BIGINT | → `op_topic.id`（可空，单条命中也可预警） |
| `raw_item_id` | BIGINT | → `op_raw_item.id`（可空） |
| `keyword_id` | BIGINT | → `op_keyword.id`（可空） |
| `level` | VARCHAR(16) NOT NULL | `info`/`warning`/`critical` |
| `rule_code` | VARCHAR(64) NOT NULL | 触发规则标识，如 `keyword_negative`/`hot_rank_top3`/`hot_growth_2x`/`cross_source_3` |
| `title` | VARCHAR(500) NOT NULL | 预警标题 |
| `detail` | TEXT | 触发详情（含数字依据） |
| `status` | VARCHAR(16) NOT NULL DEFAULT 'open' | `open`/`acked`/`ignored`/`closed` |
| `acked_by` / `acked_at` | VARCHAR / TIMESTAMP | 认领人/时间 |
| `created_at` | TIMESTAMP NOT NULL | |
| `dedup_key` | VARCHAR(128) NOT NULL | 防重复预警：`rule_code + topic/content_hash + 时间窗` 的 sha256 |

索引：`uk_op_alert_dedup(dedup_key)`, `idx_op_alert_status_time(status, created_at)`, `idx_op_alert_level(level)`

### 2.9 `op_metric_snapshot` — 热度时间序列（趋势/增速判断的数据源）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `target_type` | VARCHAR(16) NOT NULL | `topic`/`raw_item`/`keyword` |
| `target_id` | BIGINT NOT NULL | |
| `metric` | VARCHAR(32) NOT NULL | `hot_value`/`rank`/`item_count`/`source_count`/`sentiment_score` |
| `value` | DECIMAL(18,3) NOT NULL | |
| `captured_at` | TIMESTAMP NOT NULL | |

索引：`idx_op_metric_target_time(target_type, target_id, metric, captured_at)`

> 这一张表让「热度翻倍」「排名窜升」类规则可算，且算法可重算（重算只插新数据不改历史）。

### 2.10 `op_analysis` — 分析结果（LLM/模型产出，可多版本）

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT PK AUTO | |
| `raw_item_id` / `topic_id` | BIGINT | 二选一 |
| `analysis_type` | VARCHAR(32) NOT NULL | `sentiment`/`category`/`entity`/`summary`/`relevance` |
| `model` | VARCHAR(64) | 产出模型标识（如 `structbert` / `llm:<model>`） |
| `result_json` | TEXT NOT NULL | 结构化结果（含分值、标签、实体列表） |
| `score` | DECIMAL(4,3) | 主分值（情感/相关度） |
| `created_at` | TIMESTAMP NOT NULL | |

索引：`idx_op_analysis_item(raw_item_id, analysis_type)`, `idx_op_analysis_topic(topic_id, analysis_type)`

### 2.11 `op_sync_cursor` — 增量游标（复用旧项目“断点续传”语义）

| 列 | 类型 | 说明 |
|---|---|---|
| `source_id` | BIGINT PK | → `op_source.id` |
| `last_external_id` | VARCHAR(128) | 上次最大平台 id |
| `last_fetched_at` | TIMESTAMP | 上次成功抓取 |
| `last_success_batch_id` | BIGINT | |
| `fail_count` | INT NOT NULL DEFAULT 0 | 连续失败计数（熔断用） |
| `circuit_open_until` | TIMESTAMP | 熔断恢复时间 |

### 2.12 表关系总览

```
feed_source (news-feed 既有，复用调度)
   └─1:1─ op_source ──1:N── op_fetch_batch
                 ├──1:N── op_raw_item ──N:M── op_topic (via op_topic_item)
                 │             ├──1:N── op_hit ──N:1── op_keyword
                 │             └──1:N── op_analysis
                 └──1:1── op_sync_cursor
op_topic ──1:N── op_alert
op_metric_snapshot (target_type/target_id 多态指向 topic/raw_item/keyword)
```

### 2.13 保留与清理

| 表 | 保留 | 方式 |
|---|---|---|
| `op_raw_item`（source_type=hotlist） | 90 天 | 每日 02:00 批量删（沿用 `ArticleRetentionService` 的 `@Scheduled(cron="0 0 2 * * *")` 模式，新加一个 service） |
| `op_raw_item`（article/rss） | 永久 | 不删 |
| `op_fetch_batch` | 180 天 | |
| `op_metric_snapshot` | 永久（可降采样） | 90 天后按小时降采样 |
| `op_alert` | 永久 | |

## 3. 无需权限数据源配置清单（2026-12-14 实测）

> 全部实测可访问，**无需 API Key / 无需登录**。`hot` 表示热度字段（用于热度排序与趋势）。

### 3.1 可用源（实测 200 + 解析成功）

| # | 源 | platform | source_type | URL | Referer | 条目数 |
|---|---|---|---|---|---|---|
| 1 | 微博热搜 | weibo | hotlist | `https://weibo.com/ajax/side/hotSearch` | `https://weibo.com` | 50 |
| 2 | 微博榜单 | weibo | hotlist | `https://weibo.com/ajax/statuses/hot_band` | `https://weibo.com` | 52 |
| 3 | 抖音热榜 | douyin | hotlist | `https://www.iesdouyin.com/web/api/v2/hotsearch/billboard/word/` | — | 50 |
| 4 | 百度热榜 | baidu | hotlist | `https://top.baidu.com/api/board?platform=wise&tab=realtime` | — | 51 |
| 5 | 头条热榜 | toutiao | hotlist | `https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc` | — | 50 |
| 6 | 知乎热榜 | zhihu | hotlist | `https://api.zhihu.com/topstory/hot-list?limit=50` | — | 30 |
| 7 | B站热门视频 | bilibili | hotlist | `https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all` | `https://www.bilibili.com/` | 100 |
| 8 | B站热搜 | bilibili | hotlist | `https://api.bilibili.com/x/web-interface/search/square?limit=20` | `https://www.bilibili.com/` | 20 |
| 9 | B站综合热门 | bilibili | hotlist | `https://api.bilibili.com/x/web-interface/popular?ps=20&pn=1` | `https://www.bilibili.com/` | 20 |
| 10 | 贴吧热议 | tieba | hotlist | `https://tieba.baidu.com/hottopic/browse/topicList` | — | 30 |
| 11 | 华尔街见闻快讯 | wallstreetcn | article | `https://api-one-wscn.awtmt.com/apiv1/content/lives?channel=global-channel&limit=30` | — | 30 |
| 12 | 中国新闻网滚动 | rss | article | `https://www.chinanews.com.cn/rss/scroll-news.xml` | — | 30 |
| 13 | 人民网时政 | rss | article | `http://www.people.com.cn/rss/politics.xml` | — | 100 |
| 14 | 爱范儿 | rss | article | `https://www.ifanr.com/feed` | — | 20 |
| 15 | 少数派 | rss | article | `https://sspai.com/feed` | — | 10 |
| 16 | Solidot | rss | article | `https://www.solidot.org/index.rss` | — | 20 |

### 3.2 实测不可用（首期排除，勿配）

| 源 | 状态 | 备注 |
|---|---|---|
| `https://api.zhihu.com/topstory/hot-list`（v3 路径变体） | 401 | 用 #6 那个可用的路径 |
| `https://m.weibo.cn/api/container/getIndex...` | 302 空 | 移动端需访客 Cookie |
| `https://api.bilibili.com/x/web-interface/ranking/v2`（无 Referer/无 Cookie） | -352 | **必须先访问 `https://www.bilibili.com/` 拿 `buvid3` Cookie + 带 Referer**；单带 Referer 有时仍 -352，需启用 CookieJar |
| `https://36kr.com/feed` | 返回 HTML | 非 RSS |
| `https://www.cnbeta.com.tw/backend.php` | 返回 HTML | 非 RSS |
| `https://www.jiqizhixin.com/rss` | 返回 HTML | 非 RSS |
| `https://wallstreetcn.com/rss.xml` | NoSuchKey | 用 #11 的 API |
| `https://rsshub.app/*`、`https://rsshub.rssforever.com/*` | 503/超时 | 公共实例不可用；**若要微博全文/知乎详情，需自建 RSSHub**（列为 P2） |
| 财联社电报 | 签名错误 10012 | 放弃 |
| 快手热榜、雪球热榜、网易热榜 | 400/404 | 放弃 |

### 3.3 `parser_config` 字段映射（**已逐条实测，可直接入库**）

> 语法：`listPath` 用简化 JSONPath（`$.a.b[*]`），字段用相对点号路径（`target.title`）。
> `urlTemplate` 支持 `{field}` 占位，`{externalId}` 等取自抽取结果。

```json
[
  {
    "platform": "weibo", "name": "微博热搜",
    "url": "https://weibo.com/ajax/side/hotSearch",
    "parserConfig": {
      "headers": {"Referer": "https://weibo.com"},
      "listPath": "$.data.realtime[*]",
      "externalId": "word_scheme", "title": "word", "hotValue": "num",
      "rank": "rank", "label": "label_name", "contentText": "note",
      "urlTemplate": "https://s.weibo.com/weibo?q={urlencodedTitle}"
    }
  },
  {
    "platform": "weibo", "name": "微博榜单",
    "url": "https://weibo.com/ajax/statuses/hot_band",
    "parserConfig": {
      "headers": {"Referer": "https://weibo.com"},
      "listPath": "$.data.band_list[*]",
      "title": "word", "hotValue": "num", "label": "label_name",
      "urlTemplate": "https://s.weibo.com/weibo?q={urlencodedTitle}"
    }
  },
  {
    "platform": "douyin", "name": "抖音热榜",
    "url": "https://www.iesdouyin.com/web/api/v2/hotsearch/billboard/word/",
    "parserConfig": {
      "listPath": "$.word_list[*]",
      "title": "word", "hotValue": "hot_value", "label": "label",
      "urlTemplate": "https://www.douyin.com/search/{urlencodedTitle}"
    }
  },
  {
    "platform": "baidu", "name": "百度热榜",
    "url": "https://top.baidu.com/api/board?platform=wise&tab=realtime",
    "parserConfig": {
      "listPath": "$.data.cards[0].content[0].content[*]",
      "title": "word", "rank": "index",
      "urlTemplate": "https://m.baidu.com/s?word={urlencodedTitle}"
    }
  },
  {
    "platform": "toutiao", "name": "头条热榜",
    "url": "https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc",
    "parserConfig": {
      "listPath": "$.data[*]",
      "externalId": "ClusterIdStr", "title": "Title", "hotValue": "HotValue",
      "label": "Label", "contentText": "LabelDesc", "url": "Url"
    }
  },
  {
    "platform": "zhihu", "name": "知乎热榜",
    "url": "https://api.zhihu.com/topstory/hot-list?limit=50",
    "parserConfig": {
      "listPath": "$.data[*]",
      "externalId": "target.id", "title": "target.title", "url": "target.url",
      "contentText": "target.excerpt", "hotValueText": "detail_text"
    }
  },
  {
    "platform": "bilibili", "name": "B站热门视频",
    "url": "https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all",
    "parserConfig": {
      "headers": {"Referer": "https://www.bilibili.com/"},
      "cookieWarmup": "https://www.bilibili.com/",
      "listPath": "$.data.list[*]",
      "externalId": "bvid", "title": "title", "hotValue": "stat.view",
      "url": "short_link_v2", "contentText": "desc", "author": "owner.name",
      "publishedAtUnix": "pubdate", "label": "tname"
    }
  },
  {
    "platform": "bilibili", "name": "B站热搜",
    "url": "https://api.bilibili.com/x/web-interface/search/square?limit=20",
    "parserConfig": {
      "headers": {"Referer": "https://www.bilibili.com/"},
      "cookieWarmup": "https://www.bilibili.com/",
      "listPath": "$.data.trending.list[*]",
      "externalId": "keyword", "title": "keyword", "hotValue": "heat_score",
      "urlTemplate": "https://search.bilibili.com/all?keyword={urlencodedTitle}"
    }
  },
  {
    "platform": "bilibili", "name": "B站综合热门",
    "url": "https://api.bilibili.com/x/web-interface/popular?ps=20&pn=1",
    "parserConfig": {
      "headers": {"Referer": "https://www.bilibili.com/"},
      "cookieWarmup": "https://www.bilibili.com/",
      "listPath": "$.data.list[*]",
      "externalId": "bvid", "title": "title", "hotValue": "stat.view",
      "url": "short_link_v2", "contentText": "desc", "author": "owner.name",
      "publishedAtUnix": "pubdate", "label": "tname"
    }
  },
  {
    "platform": "tieba", "name": "贴吧热议",
    "url": "https://tieba.baidu.com/hottopic/browse/topicList",
    "parserConfig": {
      "listPath": "$.data.bang_topic.topic_list[*]",
      "externalId": "topic_id", "title": "topic_name",
      "contentText": "topic_desc", "hotValue": "discuss_num", "rank": "idx_num",
      "urlTemplate": "https://tieba.baidu.com/hottopic/browse/hottopic?topic_id={externalId}"
    }
  },
  {
    "platform": "wallstreetcn", "name": "华尔街见闻快讯",
    "url": "https://api-one-wscn.awtmt.com/apiv1/content/lives?channel=global-channel&limit=30",
    "parserConfig": {
      "listPath": "$.data.items[*]",
      "externalId": "id", "title": "title", "url": "uri",
      "contentText": "content_text", "publishedAtUnix": "display_time",
      "hotValue": "score"
    }
  }
]
```

RSS 源（#12–#16）用现有 `protocol=RSS` 即可，**无需 parserConfig**，直接用 `RssFeedParser`。

### 3.4 已实测的字段取值样例（供 codex 写单测断言）

```
微博热搜 $.data.realtime[*].word            → "会宁5.8级地震已有62人遇难"
微博热搜 $.data.realtime[*].num             → 1085886
抖音     $.word_list[*].hot_value           → 12116953
百度     $.data.cards[0].content[0].content[*].word → "习近平对甘肃会宁地震作出重要指示"
百度     ...content[*].index                → 1
头条     $.data[*].Title                    → "南京4人被查"
头条     $.data[*].HotValue                 → "56560429"（字符串！需转 long）
知乎     $.data[*].target.title             → 长标题
知乎     $.data[*].detail_text              → "1969 万热度"（文本！需解析出数字）
B站      $.data.list[*].stat.view           → 1202249
B站      $.data.list[*].short_link_v2       → "https://b23.tv/BV1pTyAz3EHY"
B站      $.data.list[*].pubdate             → 1797091200（秒级 Unix）
贴吧     $.data.bang_topic.topic_list[*].topic_name → "甘肃会宁地震已致62人遇难"
贴吧     $.data.bang_topic.topic_list[*].discuss_num → 1692630
华尔见闻  $.data.items[*].uri               → "https://wallstreetcn.com/livenews/3214923"
华尔见闻  $.data.items[*].display_time      → 1797248554（10 位秒级！按位数自适应）
华尔见闻  $.data.items[*].content_text       → 非空，可作 title 降级来源
知乎     $.data[*].detail_text              → "1990 万热度"（文本！需解析出数字）
百度     $.data.cards[0].content[0].content[0] → 置顶条目，无 index 字段
```

**必须处理的脏数据**（均为 2026-12-14 实测确认）：
- `HotValue` 是字符串 → `Long.parseLong` 需 try-catch
- 知乎 `detail_text` 是 `"1990 万热度"` 文本 → 正则提数字 + 万/亿换算 → `hot_value`
- 华尔见闻 `display_time` 是 **10 位秒级** Unix（实测 `1797248554` → 2026-12-14 19:42）→ **按位数自适应**（13 位按 ms，10 位按 s），切勿写死毫秒
- 华尔见闻 **11/30 条 `title` 为空**（纯图片快讯）→ `title` 空时降级取 `content_text` 前 100 字；两者都空则丢弃该条
- 百度热榜 **置顶条目无 `index`**（50/51 有，首条没有）→ `rank` 必须可空，不要 default 0
- 微博 `rank` 首条为 `0`（0 表示置顶）→ 保留原值，不做 +1 偏移
- `label` 在抖音是数字（0/1/2/3），在微博是中文（沸/热/新）→ 统一转字符串存，不做语义映射
- 知乎 `target.id` 是 **数字**（`2115708293750583412`）→ `external_id` 转字符串，防精度丢失

### 3.5 实测结果汇总（2026-12-14，逐源验证）

| 源 | 结果 | 实测条数 | 有效标题 |
|---|---|---|---|
| 微博热搜 | PASS | 52 | 52 |
| 微博榜单 | PASS | 51 | 51 |
| 抖音热榜 | PASS | 50 | 50 |
| 百度热榜 | PASS（rank 需可空） | 51 | 51 |
| 头条热榜 | PASS | 50 | 50 |
| 知乎热榜 | PASS | 30 | 30 |
| B站热门视频 | PASS | 100 | 100 |
| B站热搜 | PASS | 20 | 20 |
| B站综合热门 | PASS | 20 | 20 |
| 贴吧热议 | PASS | 30 | 30 |
| 华尔街见闻快讯 | PASS（需 title 降级） | 30 | 19 |
| 中国新闻网 / 人民网 / 爱范儿 / 少数派 / Solidot | PASS | 30 / 100 / 20 / 10 / 20 | 全部非空 |

## 4. 采集与处理流程（Pipeline）

```
@Scheduled(60s) FeedFetchService.fetchDueFeeds()
   └─ 按 interval 判到期（复用现成逻辑）
      └─ FeedFetchWorker.processSource()
         ├─ getParser(protocol) → JsonFeedParser / RssFeedParser
         ├─ 写 op_fetch_batch(running)
         ├─ JsonFeedParser.parse():
         │    ① SafeHttpFetcher.fetch(url, headers, cookieWarmup)  ← SSRF 防护
         │    ② 按 parserConfig.listPath 抽列表
         │    ③ 逐条按字段映射构造 RawItem（含 extra_json 原始片段）
         │    ④ 计算 content_hash / simhash
         ├─ 落 op_raw_item（幂等：uk(source_id, external_id, fetched_at)）
         ├─ 关键词匹配 → op_hit
         ├─ 归并到 op_topic（content_hash 相同 + simhash 近邻）
         ├─ 写 op_metric_snapshot（每次抓取记 hot_value/rank）
         ├─ 评估预警规则 → op_alert
         └─ 更新 op_fetch_batch(success, new_count, duration_ms) + op_sync_cursor
```

**关键：这条链必须挂在 `FeedFetchWorker.processSource()` 之内**（复用它的 `@Async` 线程池、并发标记、失败日志），不要另起调度。

### 4.1 预警规则（v1 只做 4 条，全部纯计算、无 LLM）

| rule_code | 触发条件 | level |
|---|---|---|
| `keyword_negative` | `op_keyword.is_negative=true` 的词命中 | `critical` |
| `hot_rank_top3` | 热榜 `rank <= 3` 且命中任一关键词 | `warning` |
| `hot_growth_2x` | 同一 topic 的 `hot_value` 相比 1 小时前 ≥ 2 倍（查 `op_metric_snapshot`） | `warning` |
| `cross_source_3` | 同一 topic 在 ≤ 1 小时内出现在 ≥ 3 个不同 platform | `warning` |

`dedup_key = sha256(rule_code + topic_id + floor(now/1h))`，同规则同话题 1 小时内只报一次。

## 5. REST / 页面契约

### 5.1 页面（Thymeleaf，深色 Bootstrap 5，沿用 news-feed 风格）

| 路径 | 功能 |
|---|---|
| `/opinion` | 总览：今日新增、活跃话题 TOP10、未处理预警数、各源抓取健康度 |
| `/opinion/topics` | 话题列表（分页 + 按热度/时间/源数排序 + 关键词搜索） |
| `/opinion/topics/{id}` | 话题详情：跨源条目时间线、热度曲线（`op_metric_snapshot`）、情感、预警记录 |
| `/opinion/alerts` | 预警列表（状态筛选 + 级别筛选 + 认领/忽略/关闭操作） |
| `/opinion/sources` | 源管理（列表 + 启用/停用 + 立即抓取 + 最近批次状态） |
| `/opinion/keywords` | 关键词管理（CRUD + 分组 + 负面词标记） |

### 5.2 JSON API（`/api/opinion/**`，全部 `authenticated()`）

```
GET  /api/opinion/overview                      → {todayNew, activeTopics, openAlerts, sources:[{name,status,lastFetch,itemCount}]}
GET  /api/opinion/topics?page=&size=&sort=&q=    → Page<{id,title,sentiment,sourceCount,itemCount,peakHot,lastSeenAt}>
GET  /api/opinion/topics/{id}                    → {topic, items:[...], metrics:[...], alerts:[...]}
GET  /api/opinion/alerts?status=&level=&page=    → Page<Alert>
POST /api/opinion/alerts/{id}/ack                → {status:"acked"}
POST /api/opinion/alerts/{id}/ignore             → {status:"ignored"}
GET  /api/opinion/sources                        → [{id,platform,displayName,sourceType,enabled,weight,lastBatch:{status,itemCount,newCount,durationMs,errorMessage}}]
POST /api/opinion/sources/{id}/toggle            → {enabled:bool}
POST /api/opinion/sources/{id}/fetch             → 立即触发（复用 FeedFetchWorker）
GET  /api/opinion/keywords                       → [Keyword]
POST /api/opinion/keywords                       → 新建
PUT  /api/opinion/keywords/{id}                  → 更新
DELETE /api/opinion/keywords/{id}                → 删除
```

**响应包装**：沿用 news-feed 现状（`ResponseEntity.ok(entity)` / Spring `Page` 直接序列化），**不要自创 `{code,message,data}` 壳**。

## 6. 代码结构（在 news-feed 项目内扩展，不新建项目）

```
src/main/java/com/newsfeed/
├── opinion/                          # 新增：舆情模块
│   ├── controller/
│   │   ├── OpinionPageController.java      # Thymeleaf 页面
│   │   └── OpinionApiController.java       # /api/opinion/**
│   ├── model/
│   │   ├── OpSource.java / OpRawItem.java / OpFetchBatch.java
│   │   ├── OpKeyword.java / OpHit.java / OpTopic.java / OpTopicItem.java
│   │   ├── OpAlert.java / OpMetricSnapshot.java / OpAnalysis.java / OpSyncCursor.java
│   ├── repository/                   # 11 个 JpaRepository
│   ├── service/
│   │   ├── OpinionIngestService.java       # 核心：raw→hit→topic→metric→alert 编排
│   │   ├── KeywordMatcher.java             # contains/exact/regex 匹配
│   │   ├── TopicMerger.java                # content_hash + simhash 归并
│   │   ├── AlertRuleEngine.java            # 4 条规则
│   │   ├── OpinionQueryService.java        # 看板/列表/详情查询
│   │   └── OpinionRetentionService.java    # 热榜 90 天清理（@Scheduled 02:00）
│   └── dto/                          # 视图 DTO
├── service/
│   ├── SafeHttpFetcher.java          # 新增：从 RssFeedParser 抽出的 SSRF 安全抓取
│   └── json/
│       └── JsonFeedParser.java       # 新增：protocol="JSON" 的解析器
└── resources/templates/opinion/      # 6 个页面
```

**改动既有文件（仅 2 处，最小侵入）**：
1. `model/FeedSource.java` — 加 `parserConfig`（TEXT）、`category`（String）两列
2. `service/rss/RssFeedParser.java` — 内部 `fetchWithValidatedRedirects`/`validatePublicHttpUri`/`SizeLimitedInputStream` 抽到 `SafeHttpFetcher`，改为调用（行为不变，防 SSRF 能力保留）

**不要改**：`FeedFetchService`、`FeedFetchWorker`、`ArticleService`、`SecurityConfig`（只在 `SecurityConfig` 的 `requestMatchers` 里加 `/opinion/**`、`/api/opinion/**` 到 authenticated 组）。

## 7. 验收标准

### 7.1 编译/测试
- `mvn -DskipTests package` 成功
- `mvn test` 全绿，且必须包含以下新测试：
  - `JsonFeedParserTest`：用 §3.3 的 8 个源真实响应 fixture，断言每源抽取条数 > 0、`title` 非空、`hotValue` 正确解析（含头条字符串、知乎"万"文本、华尔见闻毫秒时间戳三个脏数据用例）
  - `KeywordMatcherTest`：contains / exact / regex + 中文 + 大小写
  - `TopicMergerTest`：同 content_hash 归并、simhash 近邻归并、不同话题不归并
  - `AlertRuleEngineTest`：4 条规则各 1 触发 + 1 不触发用例；dedup_key 同窗口去重
  - `OpinionIngestServiceTest`：mock 一批 raw item → 断言 hit/topic/metric/alert 各表落库条数正确
- `SafeHttpFetcherTest`：内网地址/回环/`file://` 全部拒绝（防止重构丢 SSRF 防护）

### 7.2 真实源冒烟（必须实测，不能只跑 mock）
用 §3.1 的 11 个 JSON 源 + 5 个 RSS 源逐个 `POST /api/opinion/sources/{id}/fetch`，断言：
- `op_fetch_batch.status = success`
- `op_raw_item` 新增条数 > 0 且 `title` 无空值
- 微博/B站（带 Referer + cookieWarmup）必须成功；若 B站返回 `-352` 说明 Cookie 预热没做对
- 同一源连续抓 2 次，第 2 次 `new_count` 应显著小于 `item_count`（幂等生效）

### 7.3 页面
- 6 个页面全部 200 且未登录跳登录页（`/opinion` 必须 authenticated）
- 话题详情页热度曲线有数据点（至少 2 个，需抓 2 次以上）

### 7.4 数据正确性
- `SELECT COUNT(*) FROM op_raw_item` > 500（16 源 × 平均 30 条）
- `op_alert` 至少有 1 条 `open` 状态（先配 1 个必然命中的关键词，如「地震」）
- `op_metric_snapshot` 每个 hotlist topic 至少 1 条

## 8. 首期明确不做（P1/P2 留口）

- ❌ 微博全文抓取（需登录 Cookie 或商业 API）
- ❌ 知乎详情页抓取（API 只有摘要）
- ❌ 公众号/小红书（需登录，合规风险高）
- ❌ 情感分析接模型（v1 留 `op_analysis` 表 + `sentiment` 字段，先不跑模型）
- ❌ LLM 摘要（同上）
- ❌ 推送通知（飞书/TG/Bark）—— 但 `op_alert` 表结构已预留，P1 接 `WebhookNotifier`
- ❌ 自建 RSSHub

## 9. 部署

- 沿用 `~/workspace/news-feed/deploy.sh`（`mvn clean package` → scp jar → 重启 8891）
- **H2 schema 注意**：`application.yml` 是 `ddl-auto: update`（news-feed 现状，会自动建新表），但 `FeedSource` 加列后需确认生产 H2 自动加列成功；部署后必须验证 `op_raw_item` 等表已创建
- 部署后立即 `POST /api/opinion/sources/{id}/fetch` 冒烟，不能只看进程起来

## 10. 给 codex 的明确禁止项

- ❌ 不要新建独立项目/独立端口，**在 `news-feed` 项目内扩展**
- ❌ 不要重写抓取调度（`FeedFetchService`/`FeedFetchWorker` 原样复用）
- ❌ 不要在 parser 里硬编码任何站点的字段名（全部走 `parserConfig`）
- ❌ 不要删 RssFeedParser 的 SSRF 防护，重构时能力必须等价保留
- ❌ 不要把原始 JSON 裁剪后再入库（`extra_json` 必须存原文）
- ❌ 不要用 `{code,message,data}` 响应包装（沿用 Spring 原生）
- ❌ 不要用 filler 注释凑行数（每个方法必须有真实逻辑）
- ❌ 不要实现 §8 列出的 P1/P2 内容
