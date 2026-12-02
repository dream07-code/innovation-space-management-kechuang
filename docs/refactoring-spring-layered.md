# Spring 分层重构说明（refactor/spring-layered）

> 2026-11-26 ~ 2026-11-30 完成。本文记录重构的目标、切片清单、分层约定、有意保留的口径偏离，以及收尾待办。

## 1. 目标

把单体 `JdbcTemplate` 风格的后端改写为标准 Spring 分层：

- **Controller 薄控制器**：只做参数绑定与响应包装，统一 `@CurrentUser SessionPrincipal` 取当前用户，幂等命令返回 `IdempotentResponse<T>`，不再引用 `MemberController.actor()` 静态转发。
- **Service 接口类型化**：分页统一返回 `PageResult<T>`；文档型 JSON 响应（报告内容、答卷明细、试卷等）保持 `Map` 返回——这是有意偏离，强做 record 会产生 20+ nullable 字段，接口 Javadoc 已逐个说明。
- **Mapper 层**：单表 CRUD 走 MyBatis-Plus `BaseMapper`（行锁 `wrapper.last("FOR UPDATE")`），跨表视图与聚合口径全部下沉 `mapper/*.xml`，SQL 与旧实现逐字一致。
- **业务层零 JdbcTemplate**：仅安全基础设施（`IdempotencyService`、`SessionService`）与两个一次性 CLI 命令（bootstrap、镜像迁移）有意保留。

## 2. 切片清单（11/11 完成）

| 切片 | 内容 | 提交 |
| --- | --- | --- |
| 地基 | 34 表实体+Mapper、领域包归位、公共层（PageResult/Ids/Jsons/@CurrentUser/IdempotentResponse）、幂等修复 | ead7642 / bd9bc6a / 20756d2 / 3300a86+acacf5f |
| B | 公告 / 成员移出 | 50d69f1 |
| A | 认证 / 人员 / 方向 / 负责人 / 审计（members 列表 N+1 修复：104→6 SQL） | 41ddb36 |
| D | 积分流水 / 排行榜 | 056c459 |
| D2 | 三角色看板 | 0cb5df3 |
| F | 题库 / AI 出题（problem 列表 N+1 修复：24→3） | 60845c5 |
| C | 日报周报 / 图片 / ScoringWorker 入队 | 6349d53 |
| G | 答卷 / 阅卷 / 人工评阅 | 73512bb |
| H | 提交 / 判题 / 成绩 / 错题本 / 判题 worker（submissions 列表 N+1 修复：44→3） | 75b8de2 |
| E | 考核 / 客观题库（assessments 64→3、quiz-questions 24→2） | 9a5b72c |
| I | 助教套件（会话 / 画像 / 批改报告 / 按提交追问；JdbcTutorRepository → MapperTutorRepository） | d0aac83 |
| 收尾 | ScoringWorker 消费侧 mapper 化（业务层最后一个 JdbcTemplate 残留清除） | 56e8fdd |

## 3. 分层约定

1. **幂等命令**：`IdempotencyService.execute(actor, method, path, key, request, Supplier<IdempotentResponse<T>>)`——事务内执行并落幂等记录；`request` 参数用于计算摘要，必须与旧实现的序列化结果一致（例：旧代码传字面量 `"{}"` 时新代码要传 `Map.of()`）。
2. **乐观锁**：`version = version + 1` 用 `UpdateWrapper.setSql`，与状态 CAS 条件（`eq(status, 旧值)`）同语句提交。
3. **审计**：考核域写 `assessment_audit`（`AssessmentAuditMapper.insert`，worker 场景 actor 留 NULL）；平台级审计走 `AuditService`（写 `audit_log`）——两张表不要混。
4. **upsert**：凡旧实现依赖 `ON DUPLICATE KEY UPDATE` 的写入（assessment_review、oj_judge_result、assessment_result、tutor_learning_profile）必须保留 XML upsert 语句，`BaseMapper.insert` 会把冲突变成异常路径；语义不同的两条 upsert（如 scoring task 的 PENDING 写入与租约回收）不能合并成一条。
5. **时间口径**：实体 `LocalDateTime` 一律按 UTC 墙钟存取，输出统一 `toInstant(UTC).atZone(Asia/Shanghai).toOffsetDateTime().toString()`；客观题 createdAt/updatedAt 是历史特例（`String.valueOf(Timestamp)` 空格分隔格式），已逐字保留。
6. **复合主键**（assessment_item、assessment_answer_sheet_item、oj_test_case_result）：定位用 wrapper 条件，不能用 `selectById`（只映射了首列）。
7. **MP Page 计数**：含 GROUP BY 的窗口查询（member-scores）显式传 LIMIT/OFFSET 并单独 count，避免 Page 对聚合查询的 count 优化出错。

## 4. 有意保留的口径偏离

- `sheets` 学生分支的 `memberId != actor.memberId()` 是 boxed 引用比较（成员 id > 127 时会误 404），按语义一致原则保留并加注释，修复需先与前端对齐。
- 客观题接口的 `createdAt/updatedAt` 保留旧的时间字符串格式。
- `AssessmentScoringTest` 等既有单测语义不变；`QuizAnswerSheetSchedulerTest`、`TutorConversationServiceImplTest`、`SubmissionReportServiceImplTest`、`SubmissionTutorServiceImplTest`、`ScoringWorkerIT` 已适配新签名。

## 5. 验证

- 全量单测基线：**253 run / 0 fail / 2 error / 2 skipped**（2 个 error 是 Windows 缺 `which` 命令的既有环境问题），每个切片合并前后都复测一致。
- 真库冒烟（本地 3307 MySQL + 8081 新 jar）：每个切片对真实演示库跑通读路径与关键写路径，G/H/E/I 的脚本在 `.refactor/g-smoke.ps1`、`g-roundtrip.ps1`、`h-smoke.ps1`、`e-smoke.ps1`、`i-smoke.ps1` 可复用。
- 双实例对照模板（`.refactor/compare-points2.ps1`、`compare-dash-final.ps1` + `.refactor/old-original.jar`）在 D2/A/D 切片做过语义级逐字节对照。

## 6. 收尾待办

1. ~~**ApiPerfBaselineIT 复跑**~~（已完成，见 §7.5 终值表）。
2. ~~Docker 恢复后补跑全部 IT~~（已完成：53 个 IT 类 / **162 用例全绿**，分型与修复见 §7.6）。
3. ~~全库 4 空格风格统一~~（已完成，`daca7d0`：206 个 2 空格文件转 4 空格，脚本 `.refactor/reindent.py`）。
4. 可选：对 G/H/E/I 四个切片也做一轮新旧双实例 JSON 语义对照（D2/A/D 已做过）。

## 7. 收尾记录（2026-12-02）

1. **mapper XML null 守卫 4 处**：`AssessmentProblemMapper` 的 `<if test="terms.size() > 0">` 无 null 守卫，OGNL 对 null 调 `.size()` 抛 NPE，导致管理员**不带关键词**列题库必 500。同时排查出同型写法（`ReportMapper` / `LeaderDashboardMapper` / `MemberMapper` 的 `scopes.size() > 0`）一并加 `!= null and`。调用侧已核对：scopes 仅 leader 分支求值且来源非 null，属纯防御。
2. **报告列表 N+1（C 切片）**：`ReportServiceImpl.list()` 原逐行 `response(id)`（每行 3 查：成员回查 + 积分 SUM + 版本 content 回查），一页 84 条 SQL。改为分页联查行直取 memberName/memberStudentNo，新增 `ReportMapper.selectDeltaSums`（IN 批量积分）与 `selectContents`（`(report_id, version)` 元组 IN 批量取 content_json），装配进 `listResponse()`，与详情 `buildResponse` 同键序同口径。
3. **`ReportServiceImpl.create` NPE（回归）**：`reports.selectCount(...).eq(type == DAILY, Report::getReportDate, LocalDate.parse(reportDate)).eq(type == WEEKLY, ..., LocalDate.parse(weekStart))` —— MyBatis-Plus `eq(condition, ...)` 的 boolean **只控制是否拼接 SQL，参数本身是无条件求值**，日报时 `weekStart` 为 null、周报时 `reportDate` 为 null，直接 NPE → POST 建草稿必 500。改为复用已算好的 `day` / `week.start()` 局部变量（记录行 setter 同样去掉了多余的 `LocalDate.parse`）。
   - 契约核对：`weekly-reports` 不带 `weekStart` 必须 400（`ReportHttpIT:94` 即此断言），故 `week.start().toString().equals(request.get("weekStart"))` 的三元判断保持原样，不是 bug。
   - 未改动幂等/事务结构（`IdempotencyService.execute` 序列化口径不变）。
4. **`submit` 不存在的报告返回 404**（create 修好后 `ReportHttpIT` 才暴露）：`reportPath(id)` 里 `reports.selectById(id).getReportType()` 链式调用对不存在的 id NPE → 500，改为先判空抛 `notFound()`。
5. **性能基线终值**（ApiPerfBaselineIT，重构前 → 现在）：

   | 端点 | SQL | 耗时 |
   |---|---|---|
   | assessments | 64→**5** | 21ms |
   | assessment-problems | 24→**4** | 13ms |
   | assessment-submissions | 44→**5** | 15ms |
   | quiz-questions | 24→**4** | 12ms |
   | daily-reports | 84→**6** | 16ms |
   | members | 104→**6** | 21ms |

   六个端点一次性全部达标，C 切片的报告列表批量装配确认生效（84→6）。

6. **全量 IT 首跑 28 个失败的分型与处置**（162 用例 / 53 类）。分三类，全部「代码对不上契约」而非环境：

   **A. 生产回归（改代码）**
   - `DashboardStudentServiceImpl.overview` NPE → 学生看板 500：`selectLastReportTimes` 是聚合查询，从未提交过报告时整行全 NULL，而 **MyBatis 对「所有映射列都为 null」的记录返回 null**（`returnInstanceForEmptyRow` 默认 false），旧实现用 `queryForMap` 拿到的是一行 null 值而非 null 对象。改为按「没有上次提交」处理。
   - `ProblemCreateRequest` 给 `examples`/`tags` 加了 `@NotEmpty`，旧契约只要求「是数组、≤20 条」，空数组合法（导入题常见 `examples: []`）→ 建题 400，连带 assessment 系列 9 个用例。放宽回 `@NotNull`。
   - `MemberPointsRequest.points` 用 `Integer` 接收，Jackson 默认 `ACCEPT_FLOAT_AS_INT` 把 `1.5` 静默截断成 `1`，`@Min(1)` 放行 → 加分接口接受小数。改 `BigDecimal` + `@Digits(fraction = 0)` + `intValueExact()`。
   - `AssessmentMapper.selectAssessmentPage` 的学生分支漏了 DRAFT 守卫：`status='PUBLISHED' OR EXISTS(提交)` 会让**参加过考核的学生看到 DRAFT 考核**（提前泄露未发布内容）。补 `AND a.status <> 'DRAFT'`（该断言与 SQL 是同一次提交 `9180055` 加的，属当时就存在的缺陷）。

   **B. 测试自身缺陷（改测试）**——都是「IT 从未跑过」才一直没暴露：
   - `QuizManualGradingHttpIT` 四处：① `.formatted()` 只作用于最后一个字符串片段（`+` 优先级），前面 `%s` 原样留在 body 里、`refId` 被塞进时间戳；② `send()` 只对 GET 特判，其余一律当 POST 发，PUT 全变 405；③ 整场只挂 1 道题却按 `position=3` 批阅与撤销；④ `seedMember` 插 `app_user` 不带显式 id 靠自增，而后续 `leader_direction_scope(user_id=11)` 假定两者相等 → FK 失败。
   - `StudentDashboardHttpIT`：fixture 里 `start_at = end_at = UTC_TIMESTAMP(6)` 触发 `ck_assessment_window`。
   - `AssessmentResultHttpIT`：明细按提交时间倒序，`items[0]` 不定是「全过那条」，改为按 memberId 精确定位。
   - `AssessmentScoringHttpIT` / `AssessmentReviewHttpIT`：用学生令牌读未发布成绩却断言分数（`9180055` 起的口径是未发布不下发分数，`AssessmentResultHttpIT:103` 已明确断言 null），改用负责人令牌。

   **C. 过期快照（改常量）**：`FlywayMigrationIT` 迁移数 18→20、`ReportPointsMigrationIT` 最新版本 15→20、`PracticeAttemptSchemaIT` 列集合补 V20 的 `code`；`backend/src/main/resources/api-contract.yaml` 落后于 `docs/api/openapi.yaml`（缺错题本接口与 `practiceCount`），已按 docs 同步为逐字节一致。

7. 终态：全量单测 **253 run / 0 fail / 0 error / 4 skipped**（judge 的 `FunctionHarnessTest`、`LocalOjAdapterTest` 各 skip 2，缺 `which`/gcc 的环境差异）；集成测试 **162 run / 0 fail / 0 error / 0 skipped**；`mvn -o verify` BUILD SUCCESS。
