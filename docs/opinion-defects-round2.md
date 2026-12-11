# 舆情监控 — 缺陷清单与验收标准（第二轮）

> 本文件由实测得出（2026-12-10 在 VM 上真实启动应用、真实抓取、真实查库）。
> 每条缺陷都有真实证据，不是推测。实现方按此清单逐条修复，并逐条给出验证输出。

## 环境事实（不要改）

- 应用：`~/workspace/news-feed`，Spring Boot 3.4.4，Java 17
- 启动：`java -jar target/news-feed.jar --server.port=18899 --spring.datasource.url="jdbc:h2:file:/tmp/opv/db;AUTO_SERVER=TRUE" --app.security.username=admin --app.security.password=test123`
- 登录：Spring Security 表单登录，CSRF 用 `CookieCsrfTokenRepository.withHttpOnlyFalse()`。
  - GET `/login` 取 `name="_csrf"` 的 token，POST 表单带 `username/password/_csrf`，**必须跟随 302**，否则 `JSESSIONID` 不落 jar。
  - 后续写接口（POST/PUT/DELETE）要带 `X-XSRF-TOKEN` 头，值取 `XSRF-TOKEN` cookie 的**解码值**（cookie 里是 URL 编码的）。
- VM 出网必须设代理：`export https_proxy=http://127.0.0.1:1081 http_proxy=http://127.0.0.1:1081`
- 本机 Python 请求本地端口要 `NO_PROXY=127.0.0.1,localhost`
- 数据库查证用 H2 工具：
  `H2=$(find ~/.m2 -name "h2-*.jar" | head -1); $HOME/jdk/current/bin/java -cp $H2 org.h2.tools.RunScript -url "jdbc:h2:file:/tmp/opv/db;AUTO_SERVER=TRUE" -user sa -password "" -script /tmp/q.sql -showResults`

## 实测基线（修复前）

首次真实抓取后库内数据：

```
op_raw_item 207  op_topic 192  op_alert 4  op_hit 10
op_metric_snapshot 203  op_fetch_batch 12  op_source 16  op_keyword 3
```

逐源批次结果：

| 源 | 状态 | item | new |
|---|---|---|---|
| 头条热榜 | success | 50 | 50 |
| B站热门视频 | success | 100 | 100 |
| 知乎热榜 | success | 30 | 30 |
| B站综合热门 | success | 20 | 20 |
| 抖音热榜 | success | 50 | 1 |
| 贴吧热议 | success | 30 | 1 |
| 中国新闻网滚动 | running（僵尸） | 30 | 0 |
| 人民网时政 | running（僵尸） | 100 | 0 |
| 爱范儿 | running（僵尸） | 20 | 0 |
| 少数派 | running（僵尸） | 10 | 0 |
| Solidot | running（僵尸） | 20 | 0 |
| 微博热搜/微博榜单/百度热榜/华尔街见闻 | 无批次 | — | — |

## 缺陷清单（按严重性排序）

### D1 致命：TopicMerger 空指针，RSS 源全灭

**证据**：`app.log` 连续 5 条
`ERROR FeedFetchWorker: Error processing feed '爱范儿': Cannot invoke "java.lang.Long.longValue()" because "right" is null`
栈顶在 `TopicMerger.max(TopicMerger.java:43)` ← `TopicMerger.merge(:38)` ← `OpinionIngestService.ingest(:49)`

**根因**：
1. `private Long max(Long left, Long right) { return left == null ? right : right == null ? left : Math.max(left, right); }`
   三元运算符自动拆箱，`right == null ? left : Math.max(left, right)` 这个分支返回 `long`，**先拆箱再装箱**，`right` 为 null 就 NPE。三元表达式混合 `Long` 和 `long` 会提升为 `long`。
2. RSS 文章的 `hotValue` 恒为 null（`ingestArticles` 传 null），所以 RSS 源 100% 触发。

**要求**：改成显式 if 分支，不用三元拆箱。同样检查 `itemCount`、`sourceCount` 等所有 `Integer/Long` 运算。

### D2 致命：批次生命周期漏了 HTTP 阶段，失败留僵尸 running

**证据**：5 条 `status='running'`、`finishedAt=null`、`errorMessage=null` 的批次。

**根因**：先 `parseItems`/`parse`（含 HTTP），拿结果才 `ingest()` 建批次。抛异常时批次根本没建，或建了没关闭。

**要求**：
- 拆成三步：`begin(feed, expected)` 先落 running 行 → `ingestItems/ingestArticles` → `finish(batch, newCount)`。
- `FeedFetchWorker.processSource` 的 catch 里必须 `fail(batch, e)`，写 `status='failed'` + `finishedAt` + `errorMessage`。
- 重跑后不允许出现任何 `status='running' AND finished_at IS NULL`。

### D3 致命：RSS 源连接超时（代理未生效）

**证据**：`java.net.http.HttpConnectTimeoutException: HTTP connect timed out`，5 个 RSS 源全部超时。

**根因**：`SafeHttpFetcher` 用 `java.net.http.HttpClient`，**它不读 `http_proxy` 环境变量**，只有 `-Dhttp.proxyHost` 系统属性才生效。

**要求**：给 `SafeHttpFetcher` 加可配置代理（`newsfeed.http.proxy-host` / `proxy-port`），有值就 `builder.proxy(ProxySelector.of(InetSocketAddress))`。同时在 `application.yml` 里暴露该配置，允许通过环境变量注入。
另外把 User-Agent 改成浏览器 UA（当前 `NewsFeed/1.0` 会被多站拒绝）。

### D4 致命：`ingestArticles` 自调用导致 `@Transactional` 失效

**根因**：`ingestArticles` 内部 `return ingest(feed, items)` 是 this 自调用，绕过 Spring 代理，事务不生效。任何一条数据写失败不会回滚。

**要求**：把 `ingestArticles` 改成只做 `Article → JsonFeedItem` 转换，然后由 `FeedFetchWorker` 调用 `ingestItems`（跨 bean 调用）；或者 `ingestArticles` 保持 `@Transactional` 但直接内联写库逻辑，不做 this 自调用。

### D5 严重：SimHash 是假的

**证据**：`raw.simhash = (long) item.title().hashCode()` —— 这只是 32 位 Java hashCode，汉明距离无意义。
`TopicMerger.hamming` 用 `Integer.bitCount((int)(value ^ topic.contentHash.hashCode()))`，拿 **simhash** 和 **contentHash 字符串的 hashCode** 异或，两边完全不同源，结果随机。

**要求**：
- 实现真正的 64 位 SimHash（中文 2-gram 切分 + FNV-1a 加权投票）。
- `op_topic` 加 `simhash BIGINT` 列并持久化。
- 近似匹配时比对 `topic.simhash` vs `item.simhash`，`Long.bitCount(a ^ b) <= 3`。
- 候选集限制（按 `lastSeenAt desc` 取前 2000 条），不要 `findAll()` 全表扫。

### D6 严重：6 个页面是空壳 + 控制器不传数据

**证据**：页面字节数 `alerts 297 / keywords 297 / overview 696 / sources 291 / topic-detail 297 / topics 332`，内容只有 `<h1>`。
`OpinionPageController` 6 个方法全部无参、无 model、直接返回视图名，模板里没有任何数据。

**要求**：每个页面必须有真实数据渲染（见下方页面规格）。控制器注入 `OpinionQueryService`，往 `Model` 塞数据。

### D7 严重：`OpinionQueryService` 返回硬编码空值

**证据**：
```java
public Map<String,Object> overview() { return Map.of("todayNew", 0, ...); }        // todayNew 永远 0
public Map<String,Object> detail(Long id) { return Map.of("items", List.of(), "metrics", List.of(), "alerts", List.of()); }  // 永远是空列表
```

**要求**：全部换成真实查询。

### D8 中等：`OpinionRetentionService.purge()` 空方法

**证据**：`@Scheduled(cron="0 0 2 * * *") public void purge() { }`

**要求**：真正删除 90 天前的 `op_raw_item`、180 天前的 `op_fetch_batch`，返回删除行数并打日志。

### D9 中等：`POST /api/opinion/sources/{id}/fetch` 被 CSRF 拦（403）

**证据**：16 个源 POST 全部返回 `403 Forbidden`（GET 全 200）。

**要求**：这是调用方需要带 token 的问题，不是后端的缺陷。但请让该端点在响应里给出可诊断信息，并在文档里写明调用方式。若实现为同步抓取，请返回真实的 `{sourceId, status, itemCount, newCount}` 而不是恒定的 `{"status":"triggered"}`。

### D10 轻微：`FeedSource` 判 `category != null` 决定走舆情管线

**风险**：任何被塞了 category 的老新闻源会意外走舆情管线并且不再写 `article` 表。
**要求**：改成一个显式标记（例如 `category` 值限定为 `hotlist` / `article` 白名单，或加 `opinionEnabled` 布尔列），不要用「非 null」当开关。

### D11 轻微：Seeder 的 parserConfig 被缩写，与规格不符

**证据**：`OpinionSourceSeeder` 里用一行 `switch` 拼 JSON 字符串，缺 `urlTemplate`、`headers`、`hotValueText`、`label`、`publishedAtUnix` 等键；且「微博榜单」的 `listPath` 写的是 `$.data.realtime[*]`（那是微博热搜的路径，抄错了）。

**要求**：parserConfig 必须是完整 JSON（字段映射见 `docs/opinion-monitor-design.md` §3.3，逐条照抄，不许简写），并以 `op_source` 行能真实抓到数据为准。

### D12 轻微：`OpTopicItem.Id` 未实现 equals/hashCode

**证据**：Hibernate 启动警告 `HHH000038 Composite-id class does not override equals()` / `HHH000039 ... hashCode()`

**要求**：补上 `equals`/`hashCode`。

## 页面规格（6 个，全部中文、深色 Bootstrap 5、复用 `feeds.html` 的导航风格）

1. **`/opinion` 总览**
   - 4 个统计卡：今日新增条目 / 今日关键词命中 / 未处理预警 / 监控源数
   - 「热门话题 TOP10」表：标题（链到详情）、来源数、条目数、峰值热度、最后出现时间
   - 「最近预警」表：级别（critical 红 / warning 黄）、标题、规则名、时间
   - 「最近采集」表：源名、状态（成功绿/失败红/采集中黄）、条数、新增、耗时

2. **`/opinion/topics` 话题列表**
   - 分页表格，每页 20：标题、来源数、条目数、峰值热度、首次/最后出现、状态
   - 顶部显示 `共 N 条 / 第 X 页`

3. **`/opinion/topics/{id}` 话题详情**
   - 话题头：标题、首次出现、最后出现、来源数、条目数、峰值热度
   - 原文列表：平台、标题（链到原 URL）、热度、排名、采集时间
   - 指标快照：metric 名 + 值 + 时间（按时间倒序，最多 50 条）
   - 相关预警列表

4. **`/opinion/alerts` 预警**
   - 状态筛选（未处理 open / 已确认 acked / 已忽略 ignored / 全部 all），默认 open
   - 表格：级别、标题、规则、来源关键词、时间、操作按钮（确认 / 忽略）

5. **`/opinion/sources` 源管理**
   - 表格：源名、平台、类型、状态（未采集/正常/采集中/失败）、最近条数、最近新增、最近采集时间、错误信息（截断 60 字）
   - 每行一个「立即抓取」按钮（POST `/api/opinion/sources/{id}/fetch`，带 CSRF 头）

6. **`/opinion/keywords` 关键词**
   - 新增表单：词、匹配方式（contains/exact/regex 下拉）、分组、是否负面词（checkbox）
   - 列表：词、匹配方式、分组、负面、启用、创建时间、删除按钮

## API 规格（`/api/opinion`，直接返回实体/集合，不要 `{code,message,data}` 包装）

```
GET  /overview                      → {todayNew,todayHits,hotTopics,openAlerts,sourceCount,keywordCount,recentAlerts,lastBatches}
GET  /topics?page=0&size=20         → Spring Page
GET  /topics/{id}                   → {topic,items,metrics,alerts}
GET  /alerts?status=open|acked|ignored|all
POST /alerts/{id}/ack|ignore|close  → 更新状态
GET  /sources                       → [{source,lastBatch}]
POST /sources/{id}/fetch            → {sourceId,status,itemCount,newCount}
GET  /keywords
POST /keywords                      → 新建
PUT  /keywords/{id}                 → 更新
DELETE /keywords/{id}               → 204
```

## 测试要求（当前 0 个 opinion 测试，全部要写）

`src/test/java/com/newsfeed/opinion/` 下：

1. `SimHashServiceTest` — 相似标题（「北京暴雨致 3 人遇难」vs「北京暴雨已致 3 人遇难」）汉明距离 <= 3；无关标题距离 > 20
2. `TopicMergerTest` — 纯 RSS 条目（hotValue=null、rank=null）不抛 NPE；content_hash 相同归并；simhash 近似归并
3. `KeywordMatcherTest` — contains / exact / regex 三种；中文大小写不敏感；未启用词不匹配
4. `AlertRuleEngineTest` — 4 条规则边界：rank=3 触发、rank=4 不触发；热度恰好 2 倍触发、1.9 倍不触发；来源数 3 触发、2 不触发；dedupKey 同小时相同、跨小时不同
5. `JsonFeedParserTest` — 用本地 JSON fixture 覆盖：头条 `HotValue` 为**字符串**、知乎 `detail_text` 是「1969 万热度」文本、华尔街见闻 `display_time` 是 **10 位秒级**、百度 `index` 首条缺失、B站 `-352` 错误码
6. `OpinionIngestServiceTest` — `@SpringBootTest` + H2，跑 `begin/ingestItems/finish`，断言批次收尾、失败走 `fail` 留 failed 不留 running

## 验收标准（必须逐条贴真实输出，不许说「应该」）

1. `mvn -DskipTests package` 成功，`target/news-feed.jar` 存在
2. `mvn test` 输出真实 `Tests run: X, Failures: 0, Errors: 0, Skipped: 0`，X >= 6
3. 启动 18899，等 60 秒让定时任务跑完，然后查库：
   - `SELECT COUNT(*) FROM op_fetch_batch WHERE status='running' AND finished_at IS NULL` → **必须为 0**
   - `SELECT COUNT(*) FROM op_raw_item` → **>= 200**
   - `SELECT COUNT(*) FROM op_topic` → **>= 100**
   - `SELECT COUNT(*) FROM op_fetch_batch WHERE status='success'` → **>= 10**
4. 5 个 RSS 源必须至少 3 个 `status='success' AND item_count>0`（证明 D3 修好）
5. 逐源批次表（source_id, name, status, item_count, new_count, error_message）完整贴出
6. 同一源连续抓 2 次，第 2 次 `new_count` 明显小于 `item_count`
7. 6 个页面登录后 curl 全部 200，且**页面 HTML 里能搜到真实数据**（例：`/opinion/topics` 里出现具体话题标题，`/opinion/sources` 里出现源名）——空壳不算通过
8. `curl -X POST /api/opinion/sources/1/fetch` 带正确 CSRF 头返回 200 且 body 含真实 `itemCount`
9. 清理 `/tmp/opv`，杀掉进程

## Git

分逻辑提交（fix / feat / test 分开），只 commit 不 push，不许 amend 已有提交。

## 交付物

最终报告必须包含：每个缺陷 D1–D12 的修复说明、上面 9 条验收的真实输出、`git log --oneline -14`、以及仍未解决项的清单。
