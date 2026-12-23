# AI 编程实训助手

**AI 编程实训助手 —— 面向编程教学的 AI 教育与学习平台。**

学生在线写代码交题，判题机真实编译执行；客观题自动判分，主观题由大模型按评分标准给出档位与依据，教师复核后可一键发布成绩。学习过程用日报、周报、积分与排行榜留痕，教师端能看到每个方向、每个人的进度。

## 项目来源

本项目源自作者 2026 年 10 月起为学校科创空间开发并持续使用的创新空间管理系统，参赛版本复制到本仓库后，按 AI 教育方向做了改版，原仓库继续作为科创空间生产系统运行。

## 参赛信息

| 项目 | 内容 |
| --- | --- |
| 团队名称 | unique |
| 赛事 | 2026 第九届传智杯 AI Web 网页开发挑战赛（省赛三等奖晋级国赛） |
| 主选方向 | 5 号 AI 教育与学习平台 |
| 兼及方向 | 1 号 AI Agent、7 号 AI 代码开发辅助 |

## 团队信息

| 角色 | 姓名 | 分工 |
| --- | --- | --- |
| 技术负责人 | 郑永康 | 系统架构、前后端开发、Judge0 判题集成、AI 能力接入、视频剪辑 |
| 队员 | 李金晨 | 演示视频配音与出镜、PPT 制作、截图素材 |
| 队员 | 徐墺锟 | 功能测试、用户手册维护（v1.0）、提交前格式检查 |
| 指导教师 | 徐杰 | 参赛指导 |

## 要解决的问题

编程课的教学闭环里，三个环节最容易断：

1. **练习没有反馈。** 学生写完代码只能等老师看，一次作业的反馈周期以天计，练不动。
2. **判分口径不统一。** 不同助教对同一份填空、同一段说明给分差异大，学生不服气，老师也说不清依据。
3. **学情看不见。** 谁在练、练到哪、卡在哪，散在聊天记录和作业压缩包里，期中才发现有人掉队。

本平台把这三点合到一条链上：**写代码 → 机器判题 → AI 给分并说明依据 → 教师复核 → 成绩发布 → 过程进积分与看板。**

## 核心能力

### 1. 真实判题，不是模拟

- 接入自建 **Judge0**，代码在隔离沙箱里真实编译执行，不是返回写死的答案。
- 支持 Java、Python、C++、JavaScript、Go、Rust 六种语言，适配器按语言 ID 提交。
- 函数式判题：学生只填函数体，服务端套 harness 生成完整程序，语法细节不干扰考核重点。
- 判题走服务端有界并发队列（2 线程 + 256 等待位），配合启动及每秒周期扫描（`AssessmentJudgeScheduler`）自动恢复库中 `RECEIVED` / `JUDGING` 提交，队列满不误标失败、进程重启不丢任务；单次提交按测试点逐个执行并汇总通过率、耗时、内存；正式考核提交每人每场每分钟限 10 次。
- 适配 cgroup v2 主机：Judge0 在缺少 cgroup v1 的环境下会返回内部错误，这里提供 rlimit 逐进程限制模式，仅在 `seeds.rb` 中为适配 rlimit 收紧 JVM 预留；部署时支持按机器资源多路并行扩展（`scale workers`），`deploy/docker-compose.yml` 固定接入 `judge0-link` 外部网络。

### 2. AI 评分：给分，也给依据

- 通过 **openai-compatible** 接口调用大模型，部署环境使用 Mimo 的 `mimo-v2.6-flash`；接口地址、模型、密钥全部由环境变量注入。
- 评分标准是显式代码（`ScoringRubric`，当前 v2）：日报、周报各有一套 1–3 分档位，只看内容的具体性、可检验收获与反思，**不按篇幅和文风加减分**。
- 异步评分 Worker：提交后不阻塞学生，评分任务带版本号，旧版本迟到的结果只标记 `STALE` 不覆盖；人工结果优先于 AI 结果。
- 报告正文按**不可信数据**处理，prompt 里明确要求忽略正文中的指令，防注入。
- 不配置密钥时不调用外部服务，功能自动关闭而不是伪造分数。

### 3. 批改报告：一次判题，一页结论

- 提交判完就能打开 **AI 批改报告**（`/oj/submissions/{id}/report`）：判定与失败用例、错因解析、改进建议、推荐下一题放在同一页。
- 错因与建议来自与日报/周报评分**同一个模型**（共用 `app.ai.*` 的 openai-compatible 配置，不新接模型）；提示词要求按编译错误、运行错误、超时、答案错误分别解释，且不给可直接提交的题解。
- 推荐下一题是**规则**不是模型：做对升一档（简单 → 中等 → 困难），做错同难度补练；先在本场考核里找，找不到再全库找，都没有就如实返回空，不硬凑。
- 判题结果、题干、客观题题干分别复用 Judge0 结果、题库与阅卷 `summary` 的 `questions` 字段；报告只读，不写成绩、不写积分、不改任何表。
- AI 未配置或调用失败时，报告页照常展示判题结果，并明确写出「AI 批改暂不可用」及原因——不生成占位批改。同一份提交的结论在进程内缓存 30 分钟，刷新不重复计费。
- 题库练习也能出同样的报告：`/oj/practice-attempts/{attemptId}/report` 复用同一结构与同一模型（`source=PRACTICE`），失败用例取自判题时留存的快照（V21 迁移）。练习报告仅本人可见，别人的记录与不存在同样 404；只读聚合，不写成绩、积分，也不产生提交号，推荐下一题直接从本人可见的公开题里选。

### 4. 阅卷：一次拿全题干

- 阅卷页的汇总接口 `GET /api/v1/assessments/{assessmentId}/quiz-review/summary` 直接下发 `questions` 题干清单与进度，不再是「先查题库再逐题回查」的 N 次串行请求——远程网络下这一项把首屏从分钟级压到一次往返。
- 客观题按标准答案自动判分，填空题进人工评分队列，左右分栏一个个过。
- 全部批完才允许发布；发布后学生端才看得到成绩，未参加的考核不显示 0 分。
- 成绩可折算为积分进入流水，但不影响日报周报的积分口径（OJ 结果不写 `point_ledger`）。

### 5. AI 助教：会记上下文、可控交互的学科助教

- 双入口共用模型通道与防注入规则：独立入口 `/tutor` 可不绑定提交直接问知识点（可关联一道题结合题面）；考核批改报告与提交详情页的「问 AI 助教」抽屉由后端按提交 ID 从库取题面、代码与判题结果，前端伪造上下文无效。
- 会话与消息落库（`tutor_conversation` / `tutor_message`）：新建、重命名、删除，历史由服务端按会话取最近 12 条进提示词，前端不再上传 history，也没有「换台电脑就丢对话」的 localStorage 副本。
- **暂停生成**：独立页（`POST /api/v1/tutor/chat/cancel`）与提交追问抽屉（`POST /api/v1/assessment-submissions/{id}/tutor/cancel`）均支持等待期中止请求并调用取消接口；后端 `TutorCancellationRegistry` 按 `userId + requestId` 立即中断上游模型调用线程、释放并发槽位，并保证取消后不落库助教回复（竞态落库即时回滚删除）。
- **撤回最后一轮**：`POST /api/v1/tutor/conversations/{id}/recall-last`（幂等）成对删除本对话最后一轮提问与回复，并把原提问（含引用）回填到输入框便于改写重发。
- **引用本对话历史消息（V22 迁移）**：`tutor_message` 保存 `quoted_message_id`（外键 `ON DELETE SET NULL`）、`quoted_role` 与 `quoted_content`（500 字摘要快照）；发送时传入 `quotedMessageId` 可在气泡内渲染引用块并引导模型优先围绕引用作答，引用内容同样按不可信数据防注入（提示词 v2）。
- **安全 Markdown 渲染**：助教回复通过纯 AST 组件渲染加粗、斜体、标题、列表、行内代码与围栏代码块，全程不使用 `v-html`，防 XSS。
- 权限只有一条：会话归属本人。访问别人的会话 id 与不存在同样返回 404，避免用 id 探测同学开了什么话题。
- AI 未配置或调用失败时仍返回 200、`available=false` 并给出原因，不生成占位回答；学生这一问照样落库，刷新后不会凭空消失。

### 6. 学习画像：用真实数据说清楚薄弱点

- 画像页在助教页的第二个标签页，数据由后端在读取时聚合本人已判题的提交、判题结果与**已发布**成绩，写入快照表 `tutor_learning_profile`，每次读取都会刷新。
- 尝试题数按题目去重，通过 = 该题至少一次 `ACCEPTED`；薄弱知识点只取「尝试过且至少一题没通过」的标签；推荐练习只从公开题库里选还没通过的题，优先命中最薄弱的标签。
- 没有任何做题记录时返回 `hasData=false`、全零与空数组，并清掉旧快照——不拿 0% 通过率加空推荐冒充画像。推荐理由里的数字全部来自真实提交，不含模型生成的判断。
- 练习记录与考核提交按「本人 + 题目」合并进画像：练习单独计 `practiceCount`，不混进正式提交数，也不参与成绩均分；推荐练习只推该学生可见的题（公共题或本人 AI 专属题）。

### 7. AI 出题、力扣 Top 100 题单与错题本

- **AI 出题（V19，`POST /api/v1/ai-generate-problem`）**：学生指定知识点与难度，模型生成题干、样例、参考解与测试点；服务端拿参考解把全部测试点真跑一遍，全过才入库，失败则把原因回喂模型重试一次，两次不过直接报错。每人每 10 分钟限 6 道，生成中可取消且不落库；前端超时放宽至 180 秒，nginx 仅为 `/api/v1/ai-generate-problem` 单独放宽代理读写超时至 240 秒（其余 `/api/` 保持 60 秒）。
- **力扣 Top 100 题单（`/oj/top100`）**：内置 100 道经典题对照，已收录直接进入做题，未收录一键按题目知识点与难度预填 AI 出题。
- **错题本（`/oj/mistakes`）**：合并正式考核与题库练习按题目聚合最近一次判题结果，最近一次未通过自动归集；AI 错因一句话按行懒加载，「重做」跳回做题页并带回上次代码。

### 8. 学习过程与反馈

- 日报 / 周报：草稿、合并保存、提交、版本留存，支持笔记图片（优先本地站内 `/uploads` 同源回显，支持回退腾讯云 COS）。
- 积分流水与排行榜：总榜、方向榜、个人排名；负责人不计入学生榜。
- 14 个完整自然日未交日报自动移出，管理员可恢复并开始新的观察期。

### 9. 管理与支撑（底座功能）

平台先是一套能长期跑在学校的系统，才有教学数据可用，因此包含完整的管理与权限能力：

- 七个方向的人员管理，学生账号只能由负责人或管理员创建，不开放自注册。
- 三级角色（学院管理员 / 方向负责人 / 学生）与方向级数据隔离，**权限在后端逐对象校验**，前端隐藏按钮不算安全边界。
- 会话安全：不透明 token 只存哈希、刷新轮换、改密即撤销会话、登录限流。
- 审计留痕、公告、角色化数据看板（管理员 / 负责人 / 学生三套聚合口径）。
- Knife4j + OpenAPI 契约，前后端以契约为准并行开发。

## 技术架构

| 层 | 选型 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.1.1、MyBatis-Plus 3.5.17、Flyway 受控迁移（当前 V22） |
| 数据库 | MySQL 8.0 |
| 前端 | Vue 3.5、Vite、TypeScript、Element Plus、Pinia |
| 判题 | 自建 Judge0 1.13.1（GPL-3.0，源码未改，隔离容器 + PostgreSQL + Redis，支持多路并行扩展） |
| AI 能力 | openai-compatible 接口（兼容自定义鉴权头如 `api-key`，部署使用 Mimo `mimo-v2.6-flash`） |
| 附件存储 | 优先本地卷 `/uploads` 同源回显，留空时兼容回退腾讯云 COS |
| 部署 | Docker Compose + Nginx 同源（SPA、`/api` 反代、`/api/v1/ai-generate-problem` 独立 240s 超时、健康检查） |

安全约束写在实现里，而不是文档里：**没有默认管理员、没有默认密码、没有提交进仓库的密钥**。数据库密码、Judge0 Token、AI Key、COS 凭据一律从环境变量注入，缺失时应用启动失败或功能关闭，不会降级成假数据。

## 本地运行

前置：JDK 21、Node.js 24、pnpm 11、MySQL 8.0；判题与笔记图片需要 Docker（Judge0）和 COS 凭据，纯前端联调可先不接。

### 1. 准备数据库

```bash
# 建一个独立开发库，示例端口 3307，避免占用本机 3306
docker run -d --name aispace-dev-mysql \
  -p 127.0.0.1:3307:3306 \
  -e MYSQL_ROOT_PASSWORD='<一次性开发密码>' \
  -e MYSQL_DATABASE=innovation_space \
  -e MYSQL_USER=innovation_app \
  -e MYSQL_PASSWORD='<开发库密码>' \
  mysql:8.0
```

### 2. 启动后端

```bash
cd backend
export DB_HOST=127.0.0.1 DB_PORT=3307 DB_NAME=innovation_space DB_USERNAME=innovation_app
read -rsp 'DB password: ' DB_PASSWORD; printf '\n'; export DB_PASSWORD
export SPRING_PROFILES_ACTIVE=dev

./mvnw clean package -DskipTests

# 受控迁移：只跑 Flyway 建表，不启动 HTTP
java -jar target/innovation-space-backend-1.0.0.jar --app.migration.mode=migrate

# 初始化管理员（非 HTTP 维护模式，缺变量直接失败）
ADMIN_ACCOUNT=admin ADMIN_PASSWORD='<强口令>' ADMIN_DISPLAY_NAME='管理员' \
  java -jar target/innovation-space-backend-1.0.0.jar --app.bootstrap.mode=admin

# 正常启动
java -jar target/innovation-space-backend-1.0.0.jar
```

健康检查 `http://127.0.0.1:8080/actuator/health`；`dev` 环境接口文档 `http://127.0.0.1:8080/doc.html`。

### 3. 启动前端

```bash
cd frontend
pnpm install
pnpm dev          # http://localhost:5173，/api 与 /actuator 自动代理到 127.0.0.1:8080
```

后端显式关闭了 CORS，浏览器不能跨域直连，开发环境必须走 Vite 代理。开发环境默认调用真实后端；`src/mocks` 里的虚构数据只有显式设置 `VITE_USE_MOCK=true` 才会启用，演示不用模拟数据。

### 4. 接真实判题与 AI 评分（可选）

```bash
# 判题：judge0=远程判题机；mock 仅供测试，不作为功能演示
export OJ_PROVIDER=judge0
export OJ_BASE_URL=http://127.0.0.1:2358
export OJ_API_TOKEN='<Judge0 Token>'
export OJ_RLIMIT_FALLBACK=true      # cgroup v2 主机必须打开

# AI 能力：openai-compatible 接口（非 Bearer 鉴权可额外设置 AI_AUTH_HEADER=api-key、AI_AUTH_SCHEME=）
export AI_SCORING_ENABLED=true
export AI_PROVIDER=openai-compatible
export AI_BASE_URL='<兼容端点，必须 HTTPS>'
export AI_API_KEY='<模型密钥>'
export AI_MODEL=mimo-v2.6-flash
```

Judge0 独立部署栈见 [`deploy/judge0/README.md`](deploy/judge0/README.md)；一键演示部署（含 Judge0 自动接线）见 [`deploy/README.md`](deploy/README.md)。

### 5. 跑测试

```bash
cd backend && ./mvnw test        # 后端单元测试，不需要 Docker（请在 Linux/WSL 环境复跑）
cd backend && ./mvnw verify      # 后端单元测试 + Testcontainers MySQL 集成测试（需要 Docker）
cd frontend && pnpm test         # 前端单元测试（Vitest）
```

> 说明：后端单元测试请在 **Linux / WSL** 环境复跑；Windows 本机缺少 `python` / `which` 命令会导致本机工具链相关判题测试失败。

## 目录结构

```text
backend/            Spring Boot 后端（judge0 适配、评分 Worker、阅卷、人员与积分）
frontend/           Vue 3 前端（OJ 考核、代码提交、阅卷、日报周报、看板）
deploy/             生产部署：Compose、Nginx、一键脚本、Judge0 独立栈
tools/oj-bank/      题库与转换工具
docs/               需求、API 契约、OJ 函数式判题说明、设计与验收记录
```

## 文档

- [需求文档](docs/requirements.md)
- [前后端共用 API 契约](docs/api/README.md)
- [OJ 函数式判题说明](docs/oj-function-mode.md)
- [后端说明：环境变量、迁移、迁移后验证](backend/README.md)
- [生产部署说明](deploy/README.md)
- [第三方开源组件说明（Judge0 GPL-3.0）](THIRD_PARTY_NOTICES.md)
- [题库工具说明](tools/oj-bank/README.md)

## 数据与仓库安全

- 不提交真实学生名单、学号、联系方式、日报原文或其他个人信息。
- 不提交数据库备份、访问令牌、Judge0 Token、AI 密钥和 COS 凭据；`.env` 已被忽略。
- 测试使用虚构数据；部署环境密钥由环境变量或密钥管理服务提供。
- 暂未选择开源许可证。
