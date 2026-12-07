# 悦选商城 AI 智能客服 Agent 平台

> Java 17 · Spring Boot 3.4 · Spring AI 1.0.0-M6 · PostgreSQL(pgvector) · Redis
> 面向 B2C 电商的智能客服与售后 Agent：知识库问答、订单/物流/退款工具调用、高风险退款人工审核闭环。

## 一、项目简介

悦选商城是 B2C 综合电商平台。本项目是它的智能客服与售后 Agent 平台，服务两类使用者：

- **C 端消费者**：在客服对话里咨询售后政策、查询订单物流、发起退货退款。
- **平台客服坐席**：在坐席工作台处理被规则挂起的高风险退款。

核心设计原则是**把"说话"交给模型，把钱交给代码**：

- 模型负责理解意图、组织语言、决定调用哪个工具；
- 退货资格、退款金额分级、是否转人工，全部由 Java 规则引擎判定，可审计、可回放；
- 模型无法伪造用户身份——`userId` 从服务端上下文注入，不从请求参数读取。

## 二、核心能力与代码位置

| 能力 | 实现位置 |
|---|---|
| 三段式编排：意图识别 → 分支执行 → 统一生成 | `core/AgentOrchestrator.java` |
| 大模型意图识别，输出结构化 JSON + 置信度，低于 0.7 走规则兜底 | `core/IntentRouter.java`、`core/PromptTemplates.java` |
| 订单、物流、退款工具用 `@Tool` 封装，由模型自主选择 | `tool/OrderTools.java`、`tool/RefundTools.java` |
| `userId` 由服务端注入 `ToolContext`，请求参数不可伪造 | `tool/OrderTools#currentUserId`、`AgentOrchestrator#chatStream` |
| 知识库 ETL：解析 → 切片 500/100 → 打标签 → 写入 pgvector | `rag/KnowledgeIngestService.java` |
| 检索：向量 Top20 + 关键词 Top20，RRF 融合取 Top8 | `rag/PolicyQaService#rrfFuse` |
| 相似度低于阈值直接拒答，不调用模型 | `rag/PolicyQaService#retrieve`（`minSimilarity`） |
| 回答附带引用编号 `[1][2]`，可回溯到政策原文 | `rag/PolicyQaService#retrieve` |
| 退货资格为纯 Java 规则：订单状态 / 7 天时效 / 类目 | `refund/RefundRuleEngine.java` |
| 退款提交幂等：Redis SETNX + 数据库唯一索引 | `refund/RefundService#submit` |
| 按金额分级，高风险挂起转人工 | `refund/RefundService#evaluateRisk` |
| 坐席待审队列 + 一键审批（操作留痕） | `refund/AuditService.java`、`api/AdminController.java` |
| 会话记忆存 Redis，窗口 20 条 | `core/RedisChatMemory.java` |
| `sessionId` 归属校验，越权访问返回 403 | `core/SessionService#assertOwner` |
| SSE 流式输出 | `api/ChatController#stream` |
| 演示控制台（对话 / 检索调试 / 坐席审批） | `src/main/resources/static/index.html` |

## 三、技术栈

- **语言与框架**：Java 17、Spring Boot 3.4.5、Spring AI 1.0.0-M6
- **存储**：PostgreSQL 17（业务库 + pgvector 向量库）、Redis（会话记忆、幂等锁）
- **ORM**：MyBatis-Plus
- **模型**：通义千问 `qwen-plus`（对话）、`text-embedding-v4`（1024 维向量），OpenAI 兼容协议
- **前端**：原生 HTML + Fetch Streaming（无构建步骤）

## 四、目录结构

```
yuexuan-agent
├── pom.xml
├── docker-compose.yml                    # MySQL 13306 / pgvector 15432 / Redis 16379
├── scripts/demo-start.sh                 # 本地一键启动（PostgreSQL + Redis + 应用）
├── sql/schema.sql                        # MySQL 建表 + 测试数据
├── sql/schema-pg.sql                     # PostgreSQL 版本（本地直跑用）
└── src/main
    ├── java/com/yuexuan/agent
    │   ├── YuexuanAgentApplication.java
    │   ├── common/                       # R 统一返回、BizException、全局异常处理
    │   ├── config/                       # AiConfig（两个 ChatClient）、VectorStoreConfig
    │   ├── api/                          # ChatController / AdminController / KnowledgeController
    │   ├── core/                         # 编排、意图路由、Prompt、会话记忆、归属校验
    │   ├── tool/                         # @Tool：订单、退款
    │   ├── rag/                          # ETL、关键词召回、双路召回 + RRF + 拒答
    │   ├── refund/                       # 规则引擎、退款服务、人工审核
    │   ├── domain/                       # Order / RefundApply / AuditTask / ChatSession
    │   └── mapper/                       # MyBatis-Plus BaseMapper
    └── resources
        ├── application.yml               # 默认：MySQL + Docker 端口
        ├── static/index.html             # 演示控制台
        └── data/policy/                  # 3 份售后政策文档（示例知识库）
```

## 五、本地运行

### 1. 准备依赖

PostgreSQL 17（含 `vector` 扩展）、Redis、JDK 17、Maven。

```bash
# 建库
psql -h localhost -U <user> -d postgres -c "CREATE DATABASE yuexuan_mall"
psql -h localhost -U <user> -d postgres -c "CREATE DATABASE yuexuan_vector"
psql -h localhost -U <user> -d yuexuan_vector -c "CREATE EXTENSION IF NOT EXISTS vector"
psql -h localhost -U <user> -d yuexuan_mall -f sql/schema-pg.sql
```

### 2. 配置

在 `src/main/resources/application-local.yml` 中填写本机数据库账号密码与 `DASHSCOPE_API_KEY`（该文件已在 `.gitignore` 中，不会入库；可参考 `application-local.yml.example`）。

### 3. 启动

```bash
# 方式一：本机依赖已就绪，一条命令拉起 Redis / PostgreSQL 与应用
bash scripts/demo-start.sh

# 方式二：手动
mvn -DskipTests package
DASHSCOPE_API_KEY=xxx java -Djava.net.preferIPv4Stack=true \
    -jar target/yuexuan-agent-1.0.0.jar --spring.profiles.active=local

# 方式三：Docker 依赖
docker compose up -d && java -jar target/yuexuan-agent-1.0.0.jar
```

> `-Djava.net.preferIPv4Stack=true`：部分 macOS 环境下 JVM 优先走 IPv6，连接模型服务会超时，显式指定 IPv4 更稳。

### 4. 验收入口

```bash
curl -X POST http://localhost:8081/api/knowledge/ingest          # 导入知识库，返回 {"chunks":6}
curl "http://localhost:8081/api/knowledge/search?q=退货运费谁出"   # 检索：召回 + 融合排序
curl -X POST http://localhost:8081/api/session -H "X-User-Id: 1001"  # 建会话
curl http://localhost:8081/api/admin/audit/pending                # 坐席待审队列
```

### 5. 演示控制台

打开 `http://localhost:8081`：

| 标签页 | 内容 |
|---|---|
| 客服对话 | 政策问答（RAG + 引用编号）、订单查询（工具调用）、大额退款（规则校验 → 转人工） |
| 知识库检索 | 召回片段、相似度分数与拒答阈值 |
| 坐席审批 | 高风险退款待审队列、一键通过/驳回 |

![客服对话](演示截图/01-客服对话-RAG问答.png)
![知识库检索](演示截图/02-知识库检索-召回与相似度.png)
![坐席审批](演示截图/03-坐席审批-高风险转人工.png)

## 六、接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/session` | 建会话（Header `X-User-Id`） |
| POST | `/api/chat/stream` | SSE 流式对话 |
| POST | `/api/chat` | 同步对话（便于调试） |
| POST | `/api/knowledge/ingest` | 导入 `classpath:data/policy` 下的政策文档 |
| GET | `/api/knowledge/search?q=` | 检索调试：召回结果 + 融合排序 |
| GET | `/api/admin/audit/pending` | 坐席待审队列 |
| POST | `/api/admin/audit/{taskId}/decide` | 审批（`approve=true/false`） |

## 七、关键设计说明

**1. 两个 `ChatClient` 的分工**
意图识别用的不带会话记忆——分类任务带上历史会被上一轮话题带偏；生成回复用的带记忆。

**2. 规则引擎与工具分离**
模型能决定"调不调工具"，但决定不了"能不能退"。资损流程的判定权必须在代码里。

**3. 用 RRF 而不是加权求和**
向量分是 0~1 余弦相似度，关键词分是命中次数，量纲不同；归一化方式一变排序就变。RRF 只看排名，鲁棒性更好。

**4. 低分拒答**
召回相似度低于 0.45 不调用模型，直接回复"需要转人工确认"。宁可少答，不能编政策。

**5. `sessionId` 归属校验**
服务端若直接信任前端传来的 `sessionId`，会出现越权读到他人订单的问题；`SessionService#assertOwner` 在进入编排前做一次归属校验。

## 八、已知限制与后续优化

| 位置 | 当前做法 | 可优化方向 |
|---|---|---|
| `KeywordSearcher` | PostgreSQL ILIKE + 2 字滑窗打分 | ES BM25，或 pg_jieba + tsvector |
| `VectorStoreConfig` | `DriverManagerDataSource` 直连 | 连接池 + 超时重试 |
| 鉴权 | `X-User-Id` 请求头 | JWT 解析 + 网关校验 |
| 精排 | 未实现 | 引入 BGE-Reranker 对 Top8 精排 |
| 打款通知 | 仅状态流转 | 事务消息 + 重试表 |
| 多轮工具调用 | 单轮 | 限制 `maxToolCalls` 防死循环 |
| 流式 + 工具调用 | 部分场景会丢 tool-call 分片（Spring AI 1.0.0-M6） | 升级稳定版，或高风险流程走同步接口 |
