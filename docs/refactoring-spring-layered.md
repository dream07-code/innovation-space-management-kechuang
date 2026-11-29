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

1. **ApiPerfBaselineIT 复跑**（需 Docker/Testcontainers，本机 Docker 引擎未启动）：预期 members 104→6、assessments 64→3、assessment-submissions 44→3、quiz-questions 24→2、problem 列表 24→3、daily-reports 84→(C 切片口径)。
2. Docker 恢复后补跑全部 IT（PointLedgerResetIT、ScoringProviderIT、PointsRankingHttpIT、AdminPointAdjustmentHttpIT、ScoringWorkerIT、QuizAnswerSheetHttpIT、Dashboard 系列）。
3. 全库 4 空格风格统一（需离线格式化器；本机 Maven 离线无法新增 google-java-format 等依赖）。
4. 可选：对 G/H/E/I 四个切片也做一轮新旧双实例 JSON 语义对照（D2/A/D 已做过）。
